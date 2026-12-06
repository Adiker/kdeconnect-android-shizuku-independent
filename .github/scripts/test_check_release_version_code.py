import importlib
import unittest

check = importlib.import_module("check-release-version-code")
selection = importlib.import_module("select-upstream-tag")


def badging(code, name="1.37.10", package=check.PACKAGE):
    return f"package: name='{package}' versionCode='{code}' versionName='{name}'\n"


class VersionCodeTest(unittest.TestCase):
    def test_strictly_increasing_code_or_first_release(self):
        self.assertEqual(13800, check.require_increase(badging(13800), badging(13799)))
        self.assertEqual(13706, check.require_increase(badging(13706)))

    def test_newer_name_does_not_make_equal_or_lower_codes_installable(self):
        for code in (13706, 13705):
            with self.subTest(code=code), self.assertRaisesRegex(ValueError, "must exceed"):
                check.require_increase(badging(code), badging(13706, "1.37.6"))

    def test_missing_invalid_or_foreign_package_badging(self):
        for invalid in ("", badging(0), badging("abc"), badging(13710, package="org.kde.kdeconnect_tp.debug")):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                check.require_increase(invalid)

    def test_floor_for_the_next_apk_is_above_the_previous_real_code(self):
        self.assertEqual(13707, check.next_version_code(badging(13706)))
        with self.assertRaises(ValueError):
            check.next_version_code(badging(2_100_000_000))

    def test_baseline_uses_newest_numeric_published_fork_tag(self):
        releases = [
            {"tagName": "v1.37.10-shizuku-clipboard"},
            {"tagName": "v1.37.9-shizuku-clipboard"},
            {"tagName": "v2.0.0-shizuku-clipboard", "isDraft": True},
            {"tagName": "v3.0.0-shizuku-clipboard", "isPrerelease": True},
            {"tagName": "v4.0.0"},
        ]
        self.assertEqual(((1, 37, 10, 0), "v1.37.10-shizuku-clipboard"), selection.latest_published_release(releases))
        self.assertEqual((None, None), selection.latest_published_release([]))
