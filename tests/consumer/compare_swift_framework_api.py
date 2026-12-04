#!/usr/bin/env python3
"""Conservative Objective-C/Swift-import header and defined-export compatibility gate.

Run on macOS for one explicit architecture. This compares generated framework APIs;
link success alone is not compatibility or Swift client/runtime acceptance. Header
changes (including additions, reordering and changed Swift names/nullability) require review. No regex
rewrites of API names, comments, availability or ownership annotations are allowed.
"""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import re
import subprocess


def header_lines(text: str) -> tuple[str, ...]:
    lines = tuple(line.strip() for line in text.splitlines() if line.strip())
    if not lines or not any("@interface " in line for line in lines):
        raise ValueError("Expected a nonempty generated Objective-C framework API header")
    return lines


def exported_symbols(text: str) -> set[str]:
    symbols = set()
    for line in text.splitlines():
        line = line.strip()
        if not line or line.endswith(":"):  # nm's object/member headings for static frameworks
            continue
        if not re.fullmatch(r"[_$][^\s]+", line):
            raise ValueError("Expected names-only defined nm exports (-gUj)")
        symbols.add(line)
    if not symbols:
        raise ValueError("A framework with no observed exports cannot pass")
    return symbols


def compare(baseline_header: str, candidate_header: str, baseline_symbols: str, candidate_symbols: str) -> dict:
    old, new = header_lines(baseline_header), header_lines(candidate_header)
    before, after = exported_symbols(baseline_symbols), exported_symbols(candidate_symbols)
    removed_lines = sorted((Counter(old) - Counter(new)).elements())
    removed_symbols = sorted(before - after)
    return {"compatible": old == new and not removed_symbols, "header_unchanged": old == new,
            "removed_header_lines": removed_lines, "added_header_lines": sorted((Counter(new) - Counter(old)).elements()),
            "removed_symbols": removed_symbols, "added_symbols": sorted(after - before),
            "baseline_symbol_count": len(before), "candidate_symbol_count": len(after)}


def snapshot(framework: Path, arch: str) -> tuple[str, str, dict]:
    if arch not in ("arm64", "x86_64") or framework.suffix != ".framework" or not framework.is_dir():
        raise ValueError("An actual framework and explicit supported architecture are required")
    binary = framework / framework.stem
    header = framework / "Headers" / (framework.stem + ".h")
    content = header.read_bytes()
    symbols = subprocess.check_output(["xcrun", "nm", "-arch", arch, "-gUj", str(binary)], text=True)
    return content.decode("utf-8"), symbols, {
        "framework": framework.name, "arch": arch,
        "header_sha256": hashlib.sha256(content).hexdigest(),
        "binary_sha256": hashlib.sha256(binary.read_bytes()).hexdigest(),
        "symbols_sha256": hashlib.sha256(symbols.encode()).hexdigest(),
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--arch", choices=("arm64", "x86_64"), required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.baseline.name != args.candidate.name:
        raise ValueError("Framework identities differ")
    old_header, old_symbols, old_inputs = snapshot(args.baseline, args.arch)
    new_header, new_symbols, new_inputs = snapshot(args.candidate, args.arch)
    result = compare(old_header, new_header, old_symbols, new_symbols)
    result.update(baseline=old_inputs, candidate=new_inputs,
                  scope="generated header and defined exports; zero Swift execution tests")
    args.output.write_text(json.dumps(result, indent=2) + "\n")
    print(json.dumps(result))
    return 0 if result["compatible"] else 1


if __name__ == "__main__":
    raise SystemExit(main())
