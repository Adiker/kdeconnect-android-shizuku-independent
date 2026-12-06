import importlib
import unittest

selection = importlib.import_module("select-upstream-tag")


class ReleasePlanTest(unittest.TestCase):
    base = "v1.37.6"
    revision = "v1.37.6.1"
    next_base = "v1.37.7"

    def releases(self, *versions):
        return [{"tagName": f"{version}-shizuku-clipboard"} for version in versions]

    def test_publish_fork_revision_once_without_replacing_the_based_on_release(self):
        before = self.releases(self.base)
        plan = selection.plan([self.base], before, self.revision)
        self.assertEqual({
            "upstream_tag": self.base,
            "release_tag": f"{self.revision}-shizuku-clipboard",
            "version": "1.37.6.1",
            "previous": f"{self.base}-shizuku-clipboard",
        }, plan)
        self.assertIsNone(selection.plan([self.base], self.releases(self.base, self.revision), self.revision))
        self.assertIsNone(selection.select([self.base], self.releases(self.revision)))

    def test_following_upstream_release_orders_after_fork_revision(self):
        before = self.releases(self.base, self.revision)
        tags = [self.base, self.next_base]
        self.assertEqual(self.next_base, selection.select(tags, before))
        plan = selection.plan(tags, before, self.revision)
        self.assertEqual(f"{self.next_base}-shizuku-clipboard", plan["release_tag"])
        self.assertEqual(f"{self.revision}-shizuku-clipboard", plan["previous"])

    def test_draft_does_not_consume_a_revision_and_cannot_create_a_new_base(self):
        draft = {"tagName": f"{self.revision}-shizuku-clipboard", "isDraft": True}
        plan = selection.plan([self.base], self.releases(self.base) + [draft], self.revision)
        self.assertEqual(f"{self.revision}-shizuku-clipboard", plan["release_tag"])
        self.assertEqual(f"{self.base}-shizuku-clipboard", selection.plan([self.base], [], self.revision)["release_tag"])
        with self.assertRaisesRegex(ValueError, "Fork revision"):
            selection.plan([self.base], self.releases(self.base), "v1.37.6.0")
