#!/usr/bin/env python3
"""Bounded Instruments/leaks observation of an exact owned UIKit test app/PID.

No profiles, addresses, heap contents, process paths, logs or binaries are exported.
Unsupported/missing allocation rows stay explicit; native test success is NOT a
profile success. The app's unique ack witnesses attempt completion only.
"""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import plistlib
import re
import shutil
import stat
import subprocess
import time
import uuid
import xml.etree.ElementTree as ET

import apple_memory_discovery as discovery
import library_tests as lt
import runtime_context as runtime

NATIVE_SYMBOLS = ("io.github.apdelrahman1911.nativecmpkit.ui.utils", "UIImageMemoryDiagnosticsTest", "ImageUtils.kt")
# A basename or unqualified test class cannot own an allocation frame. Require
# the complete namespace in the same frame field; optional labels are whole symbols.
NATIVE_FRAME_SYMBOL_PATTERNS = (
    re.compile(r"(?<![\w.$])" + re.escape(NATIVE_SYMBOLS[0]) + r"(?=$|[.#(:\s])"),
    re.compile(r"(?<![\w$])" + re.escape(NATIVE_SYMBOLS[1]) + r"(?![\w$])"),
    re.compile(r"(?<![\w.$])" + re.escape(NATIVE_SYMBOLS[2]) + r"(?![\w.$])"),
)
DARWIN_REQUESTS = {"MallocScribble": "1", "MallocGuardEdges": "1", "MallocErrorAbort": "1",
                   "MallocStackLogging": "1"}
ATTEMPT_SECONDS = 180
XCTRACE_LIST_DEVICES_TIMEOUT_SECONDS = 120
CONTROL_TIMEOUT_SECONDS = 60
MAX_TOOL_DIAGNOSTIC_BYTES = 65536
TOOL_ERROR_CATEGORIES = {
    "process-not-found": rb"\bcannot find process for provided pid\b|\bno (?:running )?process(?:es)? found\b",
    "authorization-refused": rb"\bauthorization failed\b|\bnot authorized\b|\bpermission denied\b|\boperation not permitted\b",
    "attach-refused": rb"\bfailed to attach\b|\bcould not attach\b|\bunable to attach\b",
    "debug-entitlement-refused": rb"\bget-task-allow\b[^\r\n]{0,128}\b(?:missing|not enabled|false)\b",
    "unknown-option": rb"\bunknown option\b|\bunrecognized option\b|\binvalid option\b",
}
PREFLIGHT_FAILURE_REASONS = {
    "Installed profile application ownership changed": "installed-app-identity-mismatch",
    "Actual selected native process is unavailable": "selected-process-unavailable",
    "Native PID does not execute the exact installed owned binary": "selected-process-executable-mismatch",
    discovery.NO_ALLOCATION_SCHEMA: "no-recognized-allocation-schemas",
}


def tool_failure_summary(path: Path) -> dict:
    """Keep fixed observations before cleanup, never an error transcript or inferred cause."""
    before = path.lstat()
    if (not stat.S_ISREG(before.st_mode) or before.st_nlink != 1 or before.st_uid != os.getuid() or
            not 0 <= before.st_size <= MAX_TOOL_DIAGNOSTIC_BYTES):
        raise ValueError("Expected bounded private regular tool diagnostic")
    identity = lambda value: (value.st_dev, value.st_ino, value.st_size, value.st_mtime_ns,
                              value.st_ctime_ns, value.st_uid, value.st_nlink)
    descriptor = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    try:
        opened = os.fstat(descriptor)
        if identity(opened) != identity(before):
            raise ValueError("Private tool diagnostic changed before inspection")
        body = os.read(descriptor, MAX_TOOL_DIAGNOSTIC_BYTES + 1)
        # Same-sized rewrites can share filesystem timestamp granularity. Do not
        # accept metadata equality alone as a stable diagnostic payload.
        os.lseek(descriptor, 0, os.SEEK_SET)
        if os.read(descriptor, MAX_TOOL_DIAGNOSTIC_BYTES + 1) != body:
            raise ValueError("Private tool diagnostic payload changed during inspection")
        if identity(os.fstat(descriptor)) != identity(opened):
            raise ValueError("Private tool diagnostic changed during inspection")
    finally:
        os.close(descriptor)
    after = path.lstat()
    if identity(after) != identity(before) or path.is_symlink() or len(body) != before.st_size:
        raise ValueError("Private tool diagnostic changed during inspection")
    return {"bytes": len(body), "sha256": hashlib.sha256(body).hexdigest(),
            "matched_fixed_categories": sorted(name for name, pattern in TOOL_ERROR_CATEGORIES.items()
                                                if re.search(pattern, body, re.I)),
            "raw_output_uploaded": False, "root_cause_proven": False}


def selected_simulator_observation(result: subprocess.CompletedProcess, device: str) -> dict:
    if (not runtime.UUID.fullmatch(device) or type(result.returncode) is not int or result.returncode != 0 or
            not isinstance(result.stdout, bytes) or not isinstance(result.stderr, bytes) or
            len(result.stdout) + len(result.stderr) > MAX_TOOL_DIAGNOSTIC_BYTES):
        raise ValueError("No bounded actual Instruments device listing")
    # Exact UUID token only, not a display name, substring, host Mac or another simulator.
    matches = re.findall(rb"(?<![A-Za-z0-9-])" + re.escape(device.encode()) + rb"(?![A-Za-z0-9-])",
                         result.stdout, re.I)
    return {"exit_code": result.returncode, "selected_simulator_verified": len(matches) == 1,
            "selected_uuid_occurrences": len(matches), "listing_bytes": len(result.stdout),
            "listing_sha256": hashlib.sha256(result.stdout).hexdigest(), "raw_device_listing_uploaded": False}


def debug_entitlement_observation(result: subprocess.CompletedProcess) -> dict:
    """Read signed flags without modifying them; missing flags are not an attach diagnosis."""
    if (type(result.returncode) is not int or result.returncode != 0 or
            not isinstance(result.stdout, bytes) or not isinstance(result.stderr, bytes) or
            len(result.stdout) + len(result.stderr) > MAX_TOOL_DIAGNOSTIC_BYTES):
        raise ValueError("No bounded actual installed entitlement observation")
    try:
        info = plistlib.loads(result.stdout) if result.stdout.strip() else {}
    except (ValueError, plistlib.InvalidFileException) as error:
        raise ValueError("Unreviewable installed entitlement observation") from error
    if not isinstance(info, dict):
        raise ValueError("Unreviewable installed entitlement observation")
    return {"exit_code": result.returncode, "observed": True,
            "ios_debug_allowed": info.get("get-task-allow") is True,
            "mac_debug_allowed": info.get("com.apple.security.get-task-allow") is True,
            "entitlements_present": bool(info), "stdout_sha256": hashlib.sha256(result.stdout).hexdigest(),
            "raw_entitlements_or_paths_uploaded": False, "attach_authorization_proven": False}


def allocation_summary(path: Path) -> dict:
    tree, payload = discovery.bounded_xml(path)
    tag = lambda node: node.tag.rsplit("}", 1)[-1]
    rows, definitions = [], {}
    for index, node in enumerate(tree.iter()):
        if index >= 200_000:
            raise ValueError("Allocation XML exceeds its semantic inspection bound")
        if tag(node) == "row":
            rows.append(node)
        if tag(node) in {"frame", "backtrace"} and node.get("id"):
            key = (tag(node), node.get("id"))
            if key in definitions:
                raise ValueError("Ambiguous native allocation frame/backtrace reference")
            definitions[key] = node
    symbols = set()
    owned_rows = 0
    for row in rows:
        pending, visited_references, matched = list(row), set(), set()
        inspected = 0
        while pending:
            node = pending.pop()
            inspected += 1
            if inspected > 4096:
                raise ValueError("Allocation row/backtrace exceeds its traversal bound")
            if tag(node) == "frame":
                # Only actual stack-frame fields in this allocation row (or its
                # explicit frame/backtrace references) establish correlation.
                # Symbol-bearing metadata beside an unrelated row is not evidence.
                for value in (node.text or "", node.get("name", ""), node.get("fmt", "")):
                    if NATIVE_FRAME_SYMBOL_PATTERNS[0].search(value):
                        matched.update(symbol for symbol, pattern in zip(NATIVE_SYMBOLS, NATIVE_FRAME_SYMBOL_PATTERNS)
                                       if pattern.search(value))
            reference = (tag(node), node.get("ref"))
            if reference[0] in {"frame", "backtrace"} and reference[1] and reference not in visited_references:
                visited_references.add(reference)
                definition = definitions.get(reference)
                if definition is not None:
                    pending.append(definition)
            pending.extend(node)
        if matched:
            owned_rows += 1
            symbols.update(matched)
    return {"bytes": len(payload), "sha256": hashlib.sha256(payload).hexdigest(), "rows": len(rows),
            "owned_allocation_rows": owned_rows,
            "owned_library_frame_seen": owned_rows > 0, "matched_fixed_symbols": sorted(symbols),
            "raw_rows_addresses_values_or_trace_uploaded": False}


def leak_summary(path: Path, pid: int) -> dict:
    stat = path.stat()
    if (not path.is_file() or path.is_symlink() or stat.st_nlink != 1 or
            not 0 < stat.st_size <= discovery.MAX_XML_BYTES):
        raise ValueError("Expected bounded private leak-tool output")
    body = path.read_bytes()
    lines = re.findall(rb"Process\s+([0-9]+):\s+([0-9]+)\s+leaks?\s+for\s+([0-9]+)\s+total\s+leaked\s+bytes", body)
    if len(lines) != 1 or int(lines[0][0]) != pid:
        raise ValueError("Missing or foreign actual leak summary; do not invent zero leaks")
    return {"process_id": pid, "leaks": int(lines[0][1]), "leaked_bytes": int(lines[0][2]),
            "bytes": len(body), "sha256": hashlib.sha256(body).hexdigest(), "raw_output_uploaded": False}


class ImageProfileDriver:
    def __init__(self, root: Path, output: Path, device: str, bundle: str,
                 signed_hash: str, plist_hash: str, control):
        import ios_ui_application as app
        if not runtime.UUID.fullmatch(device) or not app.crashes.BUNDLE.fullmatch(bundle):
            raise ValueError("Profile only the exact owned simulator/application")
        if not all(re.fullmatch(r"[0-9a-f]{64}", value) for value in (signed_hash, plist_hash)):
            raise ValueError("Profile ownership requires installed executable/plist hashes")
        self.root, self.output, self.device, self.bundle = root, output, device, bundle
        self.signed_hash, self.plist_hash, self.control = signed_hash, plist_hash, control
        self.private = lt.safe_path(root, (output / "image-profile-private").relative_to(root).as_posix())
        self.ack = None
        self.ack_identity = None
        self.ready = None
        self.ready_identity = None
        self.ready_payload = None
        self.native_console_pid = None
        self.started = False
        self.receipt = {"schema_version": 1, "simulator_udid": device, "bundle_identifier": bundle,
                        "signed_application_executable_sha256": signed_hash, "application_plist_sha256": plist_hash,
                        "supported": False, "profile_passed": False, "commands": [], "exports": [], "errors": [],
                        "darwin_heap_requests": DARWIN_REQUESTS.copy(), "ASan_verified": False,
                        "every_allocator_check_attested": False, "private_files_uploaded": False,
                        "scope": "Actual Instruments/leaks tool attempt on this exact owned library UIKit app/PID. Only useful owned-frame allocation rows and an actual zero-leak summary can pass this profile; test passes alone cannot.",
                        "release_readiness_certified": False}

    def prepare(self) -> dict[str, str]:
        if self.ack is not None or self.private.exists():
            raise ValueError("Never repeat or overwrite an owned profile attempt")
        if shutil.disk_usage(self.root).free < 8192 * 1024**2 + discovery.MAX_PRIVATE_BYTES:
            raise OSError("Profile staging must preserve the production 8 GiB reserve")
        listing = self.control(["/usr/bin/xcrun", "xctrace", "list", "devices"],
                               XCTRACE_LIST_DEVICES_TIMEOUT_SECONDS)
        self.receipt["device_selection_preflight"] = selected_simulator_observation(listing, self.device)
        if not self.receipt["device_selection_preflight"]["selected_simulator_verified"]:
            raise ValueError("Actual selected simulator is unavailable to Instruments")
        result = self.control(["/usr/bin/xcrun", "simctl", "get_app_container", self.device, self.bundle, "data"],
                              CONTROL_TIMEOUT_SECONDS)
        if result.returncode or not isinstance(result.stdout, bytes) or len(result.stdout) > 4096:
            raise RuntimeError("Exact application data container is unavailable")
        container = Path(result.stdout.decode("utf-8", errors="strict").strip())
        if not container.is_absolute() or not container.is_dir() or not runtime.UUID.fullmatch(container.name):
            raise ValueError("Unexpected actual simulator application data container")
        # Follow Apple's own canonical container path, never a guessed session/device/root.
        container = container.resolve(strict=True)
        temporary = (container / "tmp").resolve(strict=True)
        if not temporary.is_dir() or not temporary.is_relative_to(container):
            raise ValueError("Profile ack must stay in this application's actual private tmp")
        self.ack = temporary / ("nativecmpkit-image-profile-" + uuid.uuid4().hex + ".ack")
        self.ready = self.ack.with_suffix(".ready")
        if any(path.exists() or path.is_symlink() for path in (self.ack, self.ready)):
            raise ValueError("Refuse any preexisting completion witness")
        self.private.mkdir(mode=0o700)
        environment = os.environ.copy()
        requested = {"NATIVECMPKIT_IMAGE_PROFILE_ACK": str(self.ack),
                     "NATIVECMPKIT_IMAGE_PROFILE_READY": str(self.ready), **DARWIN_REQUESTS}
        for name, value in requested.items():
            key = "SIMCTL_CHILD_" + name
            if environment.get(key) not in (None, value):
                raise ValueError("Inherited native diagnostic selector conflicts with this owned attempt")
            environment[key] = value
        self.receipt["ack_basename_sha256"] = hashlib.sha256(self.ack.name.encode()).hexdigest()
        self.receipt["prepared"] = True
        return environment

    def observe_native_request(self, pid: int) -> None:
        """Correlate actual console evidence; never depend on either stdout producer flushing."""
        if type(pid) is not int or not 0 < pid < 2**31 or self.native_console_pid is not None:
            raise ValueError("Exactly one actual native console PID must own the profile")
        self.native_console_pid = pid
        if self.started:
            if self.receipt.get("process_id") != pid:
                raise ValueError("Owned readiness and native console process identities differ")
        else:
            self.poll()
        if self.started:
            self.receipt["native_console_pid_correlated"] = True

    def poll(self) -> None:
        """Read one unique, app-private native handoff without waiting for buffered console frames."""
        if self.started or self.ready is None:
            return
        if self.ready.is_symlink():
            raise ValueError("Refuse a foreign native profile readiness alias")
        if not self.ready.exists():
            return
        before = self.ready.lstat()
        if (not stat.S_ISREG(before.st_mode) or before.st_nlink != 1 or
                stat.S_IMODE(before.st_mode) != 0o600 or before.st_uid != os.getuid() or
                not 0 <= before.st_size <= 64):
            raise ValueError("Expected a bounded private native profile readiness file")
        if before.st_size == 0:
            return  # Native exclusive create precedes its one bounded write, not readiness yet.
        descriptor = os.open(self.ready, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
        try:
            opened = os.fstat(descriptor)
            if (opened.st_dev, opened.st_ino, opened.st_size, opened.st_mtime_ns) != (
                    before.st_dev, before.st_ino, before.st_size, before.st_mtime_ns):
                raise ValueError("Native readiness changed before its bounded ownership read")
            payload = os.read(descriptor, 65)
            final_opened = os.fstat(descriptor)
            if (opened.st_dev, opened.st_ino, opened.st_size, opened.st_mtime_ns) != (
                    final_opened.st_dev, final_opened.st_ino, final_opened.st_size, final_opened.st_mtime_ns):
                raise ValueError("Native readiness changed during its bounded ownership read")
        finally:
            os.close(descriptor)
        after = self.ready.lstat()
        identity = lambda value: (value.st_dev, value.st_ino, value.st_size, value.st_mtime_ns)
        if identity(before) != identity(after) or self.ready.is_symlink() or len(payload) != before.st_size:
            raise ValueError("Native readiness changed during its bounded ownership read")
        match = re.fullmatch(rb"process_id=([1-9][0-9]{0,9})\n", payload)
        if match is None or int(match[1]) >= 2**31:
            raise ValueError("Invalid actual native profile readiness PID")
        pid = int(match[1])
        if self.native_console_pid is not None and self.native_console_pid != pid:
            raise ValueError("Owned readiness and native console process identities differ")
        self.ready_identity = identity(after)
        self.ready_payload = payload
        self.receipt.update(native_readiness_file_verified=True,
                            native_readiness_file_sha256=hashlib.sha256(payload).hexdigest())
        self.request(pid)
        if self.native_console_pid is not None:
            self.receipt["native_console_pid_correlated"] = True

    def request(self, pid: int) -> None:
        import ios_ui_application as app
        if (self.ack is None or self.started or type(pid) is not int or not 0 < pid < 2**31 or
                self.ready_identity is None or self.ready_payload != ("process_id=" + str(pid) + "\n").encode()):
            raise ValueError("One exact actual native process must own the profile request")
        self.started = True
        self.receipt.update(process_id=pid, started_at_utc=lt.utc_now())
        started = time.monotonic()
        stage = "verify-installed-owned-app"

        def execute(command: list[str], name: str) -> dict:
            remaining = ATTEMPT_SECONDS - (time.monotonic() - started)
            if remaining < 1:
                raise TimeoutError("Owned profile attempt exceeded its total bound")
            log = self.private / (name + ".log")
            result = lt.execute(self.root, command, log, min(150, int(remaining)), 8192)
            self.receipt["commands"].append({"command": command, **result})
            discovery.private_inventory(self.root, self.private)
            if result["exit_code"] or result.get("stop_reason"):
                self.receipt["commands"][-1]["failure_diagnostic"] = tool_failure_summary(log)
            return result

        try:
            lease = self.control(["/usr/bin/xcrun", "simctl", "get_app_container", self.device, self.bundle, "app"], 30)
            if not app.installed_identity(lease, self.bundle, self.signed_hash, self.plist_hash):
                raise ValueError("Installed profile application ownership changed")
            self.receipt["installed_application_identity_verified"] = True
            # A read-only observation helps distinguish a future actual refusal. Do not
            # add debug entitlements, elevate privileges or infer authorization here.
            try:
                flags = self.control(["/usr/bin/codesign", "--display", "--entitlements", ":-", str(
                    Path(lease.stdout.decode("utf-8", errors="strict").strip()))], 30)
                self.receipt["debug_entitlement_observation"] = debug_entitlement_observation(flags)
            except (OSError, ValueError, subprocess.SubprocessError) as error:
                self.receipt["debug_entitlement_observation"] = {
                    "observed": False, "error_type": type(error).__name__,
                    "raw_entitlements_or_paths_uploaded": False, "attach_authorization_proven": False}
            stage = "inspect-owned-process"
            process = self.control(["/bin/ps", "-p", str(pid), "-o", "comm="], 15)
            if process.returncode or not isinstance(process.stdout, bytes) or len(process.stdout) > 4096:
                raise ValueError("Actual selected native process is unavailable")
            stage = "verify-owned-process-executable"
            binary = Path(process.stdout.decode("utf-8", errors="strict").strip())
            installed = Path(lease.stdout.decode("utf-8", errors="strict").strip())
            self.receipt["process_executable_preflight"] = {
                "absolute_path_observed": binary.is_absolute(),
                "lexical_installed_path_matches": binary == installed / app.APP_EXECUTABLE,
                "raw_path_or_process_text_uploaded": False,
            }
            if (not binary.is_absolute() or binary != installed / app.APP_EXECUTABLE or
                    not binary.is_file() or binary.is_symlink() or lt.sha256(binary) != self.signed_hash):
                raise ValueError("Native PID does not execute the exact installed owned binary")
            self.receipt["actual_process_executable_identity_verified"] = True
            stage = "record-owned-allocations"
            trace = self.private / "owned-library.trace"
            self.receipt["record_target_selection"] = "selected-simulator-uuid"
            outcome = execute(["/usr/bin/xcrun", "xctrace", "record", "--template", "Allocations",
                               "--device", self.device, "--time-limit", "12s", "--output", str(trace),
                               "--attach", str(pid)], "allocations")
            if outcome["exit_code"] or outcome.get("stop_reason"):
                raise RuntimeError("Actual Instruments recording failed")
            toc = self.private / "toc.xml"
            stage = "export-owned-allocation-toc"
            outcome = execute(["/usr/bin/xcrun", "xctrace", "export", "--input", str(trace),
                               "--toc", "--output", str(toc)], "toc")
            if outcome["exit_code"] or outcome.get("stop_reason"):
                raise RuntimeError("Actual Instruments TOC export failed")
            tree, body = discovery.bounded_xml(toc)
            self.receipt["toc_sha256"] = hashlib.sha256(body).hexdigest()
            stage = "select-owned-allocation-schemas"
            self.receipt["allocation_toc_observation"] = discovery.allocation_toc_observation(tree)
            self.receipt["actual_allocation_schemas"] = self.receipt["allocation_toc_observation"]["allocation_schemas"]
            if not self.receipt["actual_allocation_schemas"]:
                raise ValueError(discovery.NO_ALLOCATION_SCHEMA)
            for index, schema in enumerate(self.receipt["actual_allocation_schemas"]):
                stage = "export-owned-allocation-rows"
                exported = self.private / ("allocation-" + str(index) + ".xml")
                outcome = execute(["/usr/bin/xcrun", "xctrace", "export", "--input", str(trace),
                                   "--xpath", "//table[@schema='" + schema + "']", "--output", str(exported)],
                                  "table-" + str(index))
                if outcome["exit_code"] or outcome.get("stop_reason"):
                    raise RuntimeError("Actual allocation export failed")
                self.receipt["exports"].append({"schema": schema, **allocation_summary(exported)})
            # A real PID-specific zero is required. Never parse missing output as no leaks.
            stage = "inspect-owned-process-leaks"
            outcome = execute(["/usr/bin/leaks", str(pid)], "leaks")
            self.receipt["leak_summary"] = leak_summary(self.private / "leaks.log", pid)
            self.receipt["supported"] = any(e["owned_allocation_rows"] > 0 and e["owned_library_frame_seen"]
                                              for e in self.receipt["exports"])
            self.receipt["profile_passed"] = (self.receipt["supported"] and outcome["exit_code"] == 0 and
                not outcome.get("stop_reason") and self.receipt["leak_summary"]["leaks"] == 0 and
                self.receipt["leak_summary"]["leaked_bytes"] == 0)
            if not self.receipt["profile_passed"]:
                self.receipt["errors"].append({"error": "No useful owned-library allocation rows or no actual zero-leak summary; profile NOT verified"})
        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError, ET.ParseError) as error:
            self.receipt["errors"].append({"error_type": type(error).__name__, "failure_stage": stage,
                "failure_reason": PREFLIGHT_FAILURE_REASONS.get(str(error), "unclassified"),
                "profile_pass_inferred": False})
        finally:
            try:
                if self.ack.exists() or self.ack.is_symlink():
                    raise ValueError("Refuse replacing a foreign completion witness")
                with self.ack.open("xb") as handle:
                    handle.write(b"complete\n")
                stat = self.ack.stat()
                self.ack_identity = (stat.st_dev, stat.st_ino)
                self.receipt["attempt_completion_ack_created"] = True
            except (OSError, ValueError) as error:
                self.receipt["errors"].append({"ack_error_type": type(error).__name__})
                self.receipt["profile_passed"] = False
            self.receipt.update(finished_at_utc=lt.utc_now(), elapsed_seconds=round(time.monotonic() - started, 2))

    def close(self) -> None:
        try:
            if self.ready is not None and (self.ready.exists() or self.ready.is_symlink()):
                info = self.ready.lstat()
                if (self.ready.is_symlink() or not self.ready.is_file() or info.st_nlink != 1 or
                        (info.st_dev, info.st_ino, info.st_size, info.st_mtime_ns) != self.ready_identity or
                        self.ready.read_bytes() != self.ready_payload):
                    raise ValueError("Refuse removing a foreign or changed native readiness witness")
                self.ready.unlink()
            if self.ack is not None and (self.ack.exists() or self.ack.is_symlink()):
                stat = self.ack.lstat()
                if (self.ack.is_symlink() or not self.ack.is_file() or stat.st_nlink != 1 or stat.st_size != len(b"complete\n") or
                        (stat.st_dev, stat.st_ino) != self.ack_identity or self.ack.read_bytes() != b"complete\n"):
                    raise ValueError("Refuse removing a foreign or changed profile ack")
                self.ack.unlink()
            if self.private.exists():
                self.receipt["private_inventory"] = discovery.private_inventory(self.root, self.private)
                if self.private != lt.safe_path(self.root, self.private.relative_to(self.root).as_posix()):
                    raise ValueError("Owned private profile tree changed")
                shutil.rmtree(self.private)
            self.receipt["owned_private_tree_removed"] = not self.private.exists()
            self.receipt["owned_ack_removed"] = self.ack is None or not self.ack.exists()
            self.receipt["owned_readiness_removed"] = self.ready is None or not self.ready.exists()
        except (OSError, ValueError) as error:
            self.receipt["errors"].append({"cleanup_error_type": type(error).__name__})
            self.receipt["profile_passed"] = False


def validate_attempt(document: dict, device: str, bundle: str) -> bool:
    """Structural attempt contract, NOT a native or Instruments pass by itself."""
    pid = document.get("process_id")
    return (type(document.get("schema_version")) is int and document["schema_version"] == 1 and document.get("simulator_udid") == device and
            document.get("bundle_identifier") == bundle and type(pid) is int and 0 < pid < 2**31 and
            document.get("darwin_heap_requests") == DARWIN_REQUESTS and document.get("ASan_verified") is False and
            document.get("private_files_uploaded") is False and document.get("prepared") is True and
            document.get("attempt_completion_ack_created") is True and document.get("owned_ack_removed") is True and
            document.get("native_readiness_file_verified") is True and document.get("owned_readiness_removed") is True and
            document.get("native_console_pid_correlated") is True and
            document.get("native_readiness_file_sha256") == hashlib.sha256(
                ("process_id=" + str(pid) + "\n").encode()).hexdigest() and
            document.get("owned_private_tree_removed") is True and
            not any("ack_error_type" in error or "cleanup_error_type" in error for error in document.get("errors", [])))
