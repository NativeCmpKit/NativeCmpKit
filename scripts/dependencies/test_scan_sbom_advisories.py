import unittest

import scan_sbom_advisories as osv


class AdvisoryQueryTests(unittest.TestCase):
    def test_exact_canonical_versions_and_git_commit(self):
        items = osv.queries({"components": [{"purl": value} for value in (
            "pkg:npm/%40scope/name@1.0.0", "pkg:maven/g/a@2.0", "pkg:pypi/a@1.0%2Blocal",
            "pkg:cargo/rustix@1.1.6", "pkg:github/kotlin/karma@" + "a" * 40,
            "pkg:generic/unpublished@1.0")]})
        self.assertEqual(5, len(items))
        queries = [item["query"] for item in items]
        self.assertIn({"commit": "a" * 40}, queries)
        self.assertIn({"package": {"ecosystem": "Maven", "name": "g:a"}, "version": "2.0"}, queries)
        self.assertIn({"package": {"ecosystem": "npm", "name": "@scope/name"}, "version": "1.0.0"}, queries)

    def test_pagination_keeps_all_ids_and_queries_exact_version(self):
        calls = []
        def request(batch):
            calls.append(batch)
            return ([{"vulns": [{"id": "A"}], "next_page_token": "next"}] if len(calls) == 1
                    else [{"vulns": [{"id": "A"}, {"id": "B"}]}])
        item = {"purl": "pkg:cargo/a@1", "ecosystem": "crates.io", "query": {"version": "1"}}
        rows = osv.scan([item], request)
        self.assertEqual(["A", "B"], rows[0]["advisory_ids"])
        self.assertEqual([{"version": "1", "page_token": "next"}], calls[1])
        self.assertEqual(2, osv.summary(rows)["crates.io"]["distinct_advisories"])

    def test_incomplete_batch_is_failure_not_zero_advisories(self):
        with self.assertRaisesRegex(ValueError, "incomplete"):
            osv.scan([{"query": {}}], lambda _: [])

    def test_pagination_loop_fails(self):
        with self.assertRaisesRegex(ValueError, "repeated"):
            osv.scan([{"query": {}}], lambda _: [{"next_page_token": "same"}])

    def test_query_errors_and_invalid_ids_are_not_zero_advisories(self):
        for response in ({"error": "unavailable"}, {"vulns": [{}]}, {"vulns": None}, {"next_page_token": 42}):
            with self.subTest(response=response), self.assertRaises(ValueError):
                osv.scan([{"query": {}}], lambda _: [response])


if __name__ == "__main__":
    unittest.main()
