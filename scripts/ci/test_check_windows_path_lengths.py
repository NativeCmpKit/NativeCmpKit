"""Unit tests for scripts/ci/check_windows_path_lengths.py."""

from __future__ import annotations

import unittest

import check_windows_path_lengths as checker


class WindowsPathLengthCheckerTest(unittest.TestCase):
    def test_accepts_paths_at_or_below_limit(self) -> None:
        paths = ["README.md", "a" * 180]
        self.assertEqual([], checker.find_long_paths(paths, max_length=180))

    def test_reports_paths_above_limit_longest_first(self) -> None:
        p181 = "a" * 181
        p205 = "b" * 205
        self.assertEqual([(205, p205), (181, p181)], checker.find_long_paths([p181, "ok.kt", p205], max_length=180))


if __name__ == "__main__":
    unittest.main()
