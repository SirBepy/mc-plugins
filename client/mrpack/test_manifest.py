import json
import tempfile
import unittest
from pathlib import Path

import manifest


class ManifestTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.site = Path(self.tmp.name) / "site-repo"
        (self.site / "site" / "downloads").mkdir(parents=True)
        self.mods = Path(self.tmp.name) / "mods"
        self.mods.mkdir()
        (self.mods / "classes-tree-1.2.3.jar").write_bytes(b"jar bytes")

    def tearDown(self):
        self.tmp.cleanup()

    def publish(self):
        manifest.publish(self.site, "1.9.7", self.mods, ["classes-tree"], "26.3")
        return self.site / "site" / "updater" / "manifest.json"

    def test_manifest_matches_schema_one_exactly(self):
        data = json.loads(self.publish().read_text(encoding="utf-8"))
        self.assertEqual(data["schema"], 1)
        self.assertEqual(data["name"], "Claude SMP")
        self.assertEqual(data["version"], "1.9.7")
        self.assertEqual((data["minecraft"], data["loader"]), ("26.3", "fabric"))
        self.assertEqual(data["remove"], ["mods/classes-tree-*.jar"])
        (entry,) = data["files"]
        self.assertEqual(set(entry), {"path", "url", "sha256", "size"})
        self.assertEqual(entry["path"], "mods/classes-tree-1.2.3.jar")
        self.assertEqual(entry["url"], "https://mc.sirbepy.dev/downloads/classes-tree-1.2.3.jar")
        self.assertEqual(entry["size"], 9)
        self.assertEqual(entry["sha256"], manifest.sha256_of(b"jar bytes"))
        self.assertEqual((self.site / "site" / "downloads" / "classes-tree-1.2.3.jar").read_bytes(), b"jar bytes")

    def test_check_fails_when_a_download_changed(self):
        self.publish()
        (self.site / "site" / "downloads" / "classes-tree-1.2.3.jar").write_bytes(b"tampered!")
        with self.assertRaises(SystemExit):
            manifest.check(self.site)

    def test_check_fails_when_a_download_is_missing(self):
        self.publish()
        (self.site / "site" / "downloads" / "classes-tree-1.2.3.jar").unlink()
        with self.assertRaises(SystemExit):
            manifest.check(self.site)

    def test_two_jars_of_one_mod_abort_the_build(self):
        (self.mods / "classes-tree-1.0.0.jar").write_bytes(b"old")
        with self.assertRaises(SystemExit):
            self.publish()


if __name__ == "__main__":
    unittest.main()
