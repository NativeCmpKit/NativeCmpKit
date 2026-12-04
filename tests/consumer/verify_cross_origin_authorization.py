#!/usr/bin/env python3
"""Additional zero-Authorization gate for the preserved WebView wire receipt.

The original historical fixture permits either redirect result. This additional
contract rejects a leak even if both entry points leak equally. It never turns
synthetic counters into native acceptance; authenticated receipt and JUnit checks
remain required separately. No pinned historical fixture bytes are changed.
"""
import argparse
import json
from pathlib import Path

AUTHORIZATION = ("main_authorization", "script_authorization", "style_authorization",
                 "image_authorization", "unexpected_authorization")


def require_zero_cross_origin_authorization(methods: dict) -> None:
    row = methods["headers"]
    if row["claimed"] is not True or row["done"] is not True:
        raise ValueError("An actually completed headers fixture is required")
    stages = row["stages"]
    for entry in ("state", "navigator"):
        initial = stages[entry + "-cross"]
        terminal = stages[entry + "-cross-final"]
        expected_initial = {"get": 1, "redirect": 1, "main_authorization": 1, "pending": 0,
                            "unexpected_authorization": 0}
        expected_terminal = {"get": 4, "page": 1, "script": 1, "style": 1, "image": 1,
                             "pending": 0, "closed": 4, **dict.fromkeys(AUTHORIZATION, 0)}
        for counts, expected in ((initial, expected_initial), (terminal, expected_terminal)):
            for key, value in expected.items():
                if type(counts.get(key)) is not int or counts[key] != value:
                    raise ValueError(f"Cross-origin Authorization contract failed: {entry}/{key}")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("receipt", type=Path)
    args = parser.parse_args()
    try:
        require_zero_cross_origin_authorization(json.loads(args.receipt.read_text())["methods"])
    except (KeyError, TypeError, ValueError) as error:
        print(str(error))
        return 1
    print("Cross-origin Authorization absent for state and navigator; verify native receipt provenance separately")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
