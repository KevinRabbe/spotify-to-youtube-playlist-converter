import re
import unittest
from pathlib import Path


class BrowserTemplateTests(unittest.TestCase):
    def test_literal_id_selectors_exist_in_the_library_template(self):
        root = Path(__file__).resolve().parents[1]
        html = (root / "templates" / "library.html").read_text(encoding="utf-8")
        # Match the complete HTML attribute name; ``data-id`` is not an element ID.
        ids = re.findall(r"(?<![\w-])id=[\"']([^\"']+)[\"']", html)
        selectors = re.findall(
            r"(?:\$|querySelector(?:All)?)\(\s*[\"']#([A-Za-z][\w-]*)[\"']",
            html,
        )
        self.assertEqual(len(ids), len(set(ids)), "HTML IDs must be unique")
        missing = sorted(selector for selector in set(selectors) if selector not in ids and not (selector.endswith("_") and any(item.startswith(selector) for item in ids)))
        self.assertEqual(missing, [], f"JavaScript references missing HTML IDs: {missing}")

    def test_playlist_builder_uses_shared_rule_filter_and_wires_all_actions(self):
        root = Path(__file__).resolve().parents[1]
        html = (root / "templates" / "library.html").read_text(encoding="utf-8")
        for expected in (
            'apiSend("/api/library/query", "POST"',
            'addEventListener("input"',
            'addEventListener("change"',
            'data-builder-preview',
            'data-builder-move',
            'data-builder-remove',
            'addBuilderSelection()',
            'builder_rule_field',
            'builder_playlist_value',
            'state.builderRule = { field, operator, value }',
            'data-home-rule',
            'home_collections',
            'state.editingHomeSectionId = homeSectionId',
        ):
            with self.subTest(expected=expected):
                self.assertIn(expected, html)


if __name__ == "__main__":
    unittest.main()
