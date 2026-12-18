#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Unit tests for the pure-Python generators in scripts/update_definitions.py."""

import json
import pathlib
import sys
import tempfile
import unittest

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent.parent))
import update_definitions


class UpdateDefinitionsGeneratorTest(unittest.TestCase):
    def test_generate_libraries_writes_aligned_xml_resources(self):
        sample_libs = [
            {
                "id": "demo_tracker",
                "exodus_id": 42,
                "label": "Demo & Co",
                "type": "Analytics",
                "website": "https://example.com/?a=1",
                "anti_features": ["Tracking"],
                "signatures": {
                    "code": "/com/example/track|com/example/extra",
                    "solib": r"libtrack\.so",
                },
            },
            {
                "id": "demo_etip",
                "etip_id": "e1",
                "label": "EtipTracker",
                "type": "Advertising",
                "signatures": {
                    "code": "net/etip/sdk",
                },
            },
        ]
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            libs_json = root / "libs.json"
            libs_xml = root / "libs.xml"
            native_xml = root / "native_libs.xml"
            trackers_xml = root / "trackers.xml"
            libs_json.write_text(json.dumps(sample_libs), encoding="utf-8")

            update_definitions.generate_libraries(
                libs_json, "2026-12-18", libs_xml, native_xml, trackers_xml
            )

            libs_text = libs_xml.read_text(encoding="utf-8")
            self.assertEqual(
                update_definitions.check_resources(
                    libs_text, ["lib_signatures", "lib_names", "lib_types", "lib_website"]
                ),
                [],
            )
            self.assertIn("<item>com.example.track</item>", libs_text)
            self.assertIn("<item>Demo &amp; Co</item>", libs_text)

            native_text = native_xml.read_text(encoding="utf-8")
            self.assertEqual(
                update_definitions.check_resources(
                    native_text,
                    [
                        "lib_native_signatures",
                        "lib_native_names",
                        "lib_native_is_tracker",
                        "lib_native_website",
                        "lib_native_types",
                    ],
                ),
                [],
            )
            self.assertIn(r"<item>libtrack\\.so</item>", native_text)
            self.assertIn("<item>1</item>", native_text)

            trackers_text = trackers_xml.read_text(encoding="utf-8")
            self.assertEqual(
                update_definitions.check_resources(
                    trackers_text, ["tracker_signatures", "tracker_names"]
                ),
                [],
            )
            self.assertEqual(update_definitions.tracker_version(trackers_text), "2026-12-18")
            self.assertIn("<item>²EtipTracker</item>", trackers_text)

    def test_generate_debloat_and_suggestions_strip_suppress_and_tag_type(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "aosp.json").write_text(
                json.dumps([{"id": "com.example.a", "removal": "caution", "suppress": True}]),
                encoding="utf-8",
            )
            sugg_dir = root / "suggestions"
            sugg_dir.mkdir()
            (sugg_dir / "browser.json").write_text(
                json.dumps([{"id": "org.example.browser", "name": "Example"}]),
                encoding="utf-8",
            )
            debloat_out = root / "out_debloat.json"
            sugg_out = root / "out_suggestions.json"

            update_definitions.generate_debloat_list(root, debloat_out)
            update_definitions.generate_suggestions(sugg_dir, sugg_out)

            debloat = json.loads(debloat_out.read_text(encoding="utf-8"))
            self.assertEqual(len(debloat), 1)
            self.assertEqual(debloat[0]["type"], "aosp")
            self.assertNotIn("suppress", debloat[0])
            self.assertEqual(update_definitions.check_debloat(debloat_out.read_bytes()), [])

            sugg = json.loads(sugg_out.read_text(encoding="utf-8"))
            self.assertEqual(len(sugg), 1)
            self.assertEqual(sugg[0]["_id"], "browser")

    def test_generated_json_bytes_match_the_retired_php_generators(self):
        # make_debloat_list.php: JSON_UNESCAPED_SLASHES | JSON_UNESCAPED_UNICODE.
        # make_suggestions.php: JSON_UNESCAPED_UNICODE only, so "/" is written as "\/".
        with tempfile.TemporaryDirectory() as tmp:
            root = pathlib.Path(tmp)
            (root / "misc.json").write_text(
                json.dumps([{"id": "com.example.a", "description": "Café https://x.org/a"}]),
                encoding="utf-8",
            )
            sugg_dir = root / "suggestions"
            sugg_dir.mkdir()
            (sugg_dir / "store.json").write_text(
                json.dumps([{"id": "com.example.store", "reason": "Ünïcode https://x.org/faq/#a"}]),
                encoding="utf-8",
            )
            debloat_out = root / "out_debloat.json"
            sugg_out = root / "out_suggestions.json"

            update_definitions.generate_debloat_list(root, debloat_out)
            update_definitions.generate_suggestions(sugg_dir, sugg_out)

            self.assertEqual(
                debloat_out.read_bytes(),
                '[{"id":"com.example.a","description":"Café https://x.org/a","type":"misc"}]'.encode("utf-8"),
            )
            self.assertEqual(
                sugg_out.read_bytes(),
                '[{"id":"com.example.store","reason":"Ünïcode https:\\/\\/x.org\\/faq\\/#a","_id":"store"}]'
                .encode("utf-8"),
            )


if __name__ == "__main__":
    unittest.main()
