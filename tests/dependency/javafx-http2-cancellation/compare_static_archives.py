# SPDX-License-Identifier: Apache-2.0
"""Distinguish GNU archive payload differences from member-header differences."""

import hashlib
import json
import mmap
from pathlib import Path
import sys


def inventory(path):
    name_table = b""
    members = []
    with path.open("rb") as stream, mmap.mmap(stream.fileno(), 0, access=mmap.ACCESS_READ) as archive:
        if archive[:8] != b"!<arch>\n":
            raise ValueError("Expected a regular GNU archive")
        offset = 8
        while offset < len(archive):
            header = archive[offset:offset + 60]
            if len(header) != 60 or header[58:] != b"`\n":
                raise ValueError("Malformed archive member header")
            name = header[:16].rstrip(b" ")
            size = int(header[48:58])
            start = offset + 60
            end = start + size
            if size < 0 or end + size % 2 > len(archive):
                raise ValueError("Archive member extends past the file")
            payload = archive[start:end]
            if name == b"//":
                name_table = payload
            elif name.startswith(b"/") and name[1:].isdigit():
                position = int(name[1:])
                name_end = name_table.find(b"/\n", position)
                if name_end == -1:
                    raise ValueError("Missing GNU long member name")
                name = name_table[position:name_end]
            members.append({
                "name": name.decode("ascii"),
                "bytes": size,
                "sha256": hashlib.sha256(payload).hexdigest(),
                "header_sha256": hashlib.sha256(header).hexdigest(),
            })
            offset = end + size % 2
        return {"sha256": hashlib.sha256(archive).hexdigest(), "members": members}


def compare(first, replay):
    a = inventory(first)
    b = inventory(replay)
    payload_fields = ("name", "bytes", "sha256")
    a_payloads = [tuple(row[field] for field in payload_fields) for row in a["members"]]
    b_payloads = [tuple(row[field] for field in payload_fields) for row in b["members"]]
    return {
        "same_bytes": a["sha256"] == b["sha256"],
        "same_ordered_member_payloads": a_payloads == b_payloads,
        "first": a,
        "replay": b,
    }


if __name__ == "__main__":
    first, replay = map(Path, sys.argv[1:])
    print(json.dumps({name: compare(first / name, replay / name)
                      for name in ("libgcc.a", "libstdc++.a")}, indent=2))
