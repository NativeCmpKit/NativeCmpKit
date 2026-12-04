#!/usr/bin/env python3
"""Query OSV for exact SBOM versions; retain responses and fail on partial scans.

Network access is explicit. Results are point-in-time database matches, not
reachability analysis. Local roots and Maven artifact children are not queried.
"""
from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
from pathlib import Path
import sys
from urllib.parse import unquote
from urllib.request import Request, urlopen


def queries(document: dict) -> list[dict]:
    result = {}
    for component in document["components"]:
        purl = component["purl"]
        ecosystem, identity = purl.removeprefix("pkg:").split("/", 1)
        name, version = identity.rsplit("@", 1)
        name, version = unquote(name), unquote(version)
        if ecosystem == "generic":
            continue
        if ecosystem == "github":
            query = {"commit": version}
            label = "Git"
        else:
            label = {"maven": "Maven", "cargo": "crates.io", "npm": "npm", "pypi": "PyPI"}[ecosystem]
            if ecosystem == "maven":
                name = name.replace("/", ":", 1)
            query = {"package": {"ecosystem": label, "name": name}, "version": version}
        result[purl] = {"purl": purl, "ecosystem": label, "query": query}
    return [result[key] for key in sorted(result)]


def request_batch(batch: list[dict]) -> list[dict]:
    request = Request("https://api.osv.dev/v1/querybatch",
                      data=json.dumps({"queries": batch}).encode(),
                      headers={"Content-Type": "application/json", "User-Agent": "NativeCmpKit-trust-review"})
    with urlopen(request, timeout=60) as response:
        data = json.load(response)
    results = data["results"]
    if len(results) != len(batch):
        raise ValueError("OSV returned an incomplete batch")
    return results


def scan(items: list[dict], request=request_batch) -> list[dict]:
    rows = []
    for start in range(0, len(items), 100):
        batch = items[start:start + 100]
        responses = request([item["query"] for item in batch])
        if len(responses) != len(batch):
            raise ValueError("OSV returned an incomplete batch")
        for item, response in zip(batch, responses):
            validate_response(response)
            pages = [response]
            tokens = set()
            while token := response.get("next_page_token"):
                if token in tokens:
                    raise ValueError("OSV pagination token repeated")
                tokens.add(token)
                response = request([{**item["query"], "page_token": token}])[0]
                validate_response(response)
                pages.append(response)
            ids = sorted({v["id"] for page in pages for v in page.get("vulns", [])})
            rows.append({**item, "advisory_ids": ids, "responses": pages})
    return rows


def validate_response(response: dict) -> None:
    if not isinstance(response, dict) or set(response) - {"vulns", "next_page_token"}:
        raise ValueError("Unexpected OSV response; refusing to treat it as no advisories")
    if not isinstance(response.get("vulns", []), list):
        raise ValueError("Malformed OSV advisory list")
    for advisory in response.get("vulns", []):
        if not isinstance(advisory, dict) or not isinstance(advisory.get("id"), str) or not advisory["id"]:
            raise ValueError("Malformed OSV advisory identity")
    if "next_page_token" in response and not isinstance(response["next_page_token"], str):
        raise ValueError("Malformed OSV pagination token")


def summary(rows: list[dict]) -> dict:
    counts = {}
    for ecosystem in sorted({row["ecosystem"] for row in rows}):
        selected = [row for row in rows if row["ecosystem"] == ecosystem]
        counts[ecosystem] = {
            "queried": len(selected),
            "affected_components": sum(bool(row["advisory_ids"]) for row in selected),
            "advisory_version_pairs": sum(len(row["advisory_ids"]) for row in selected),
            "distinct_advisories": len({a for row in selected for a in row["advisory_ids"]}),
        }
    return counts


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sbom", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    data = args.sbom.read_bytes()
    started = dt.datetime.now(dt.timezone.utc).isoformat()
    rows = scan(queries(json.loads(data)))
    receipt = {"started_at_utc": started, "finished_at_utc": dt.datetime.now(dt.timezone.utc).isoformat(),
               "sbom_sha256": hashlib.sha256(data).hexdigest(), "summary": summary(rows), "results": rows}
    args.output.write_text(json.dumps(receipt, indent=2, sort_keys=True) + "\n")
    print(json.dumps(receipt["summary"], indent=2, sort_keys=True))
    return 0


if __name__ == "__main__":
    sys.exit(main())
