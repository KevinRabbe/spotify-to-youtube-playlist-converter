import re
import unittest
from pathlib import Path


class BrowserTemplateTests(unittest.TestCase):
    def test_literal_id_selectors_exist_in_the_library_template(self):
        root = Path(__file__).resolve().parents[1]
        html = (root / "templates" / "library.html").read_text(encoding="utf-8")
        ids = re.findall(r"\bid=[\"']([^\"']+)[\"']", html)
        selectors = re.findall(
            r"(?:\$|querySelector(?:All)?)\(\s*[\"']#([A-Za-z][\w-]*)[\"']",
            html,
        )
        self.assertEqual(len(ids), len(set(ids)), "HTML IDs must be unique")
        missing = sorted(set(selectors) - set(ids))
        self.assertEqual(missing, [], f"JavaScript references missing HTML IDs: {missing}")


if __name__ == "__main__":
    unittest.main()
