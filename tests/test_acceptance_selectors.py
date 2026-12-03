# SPDX-License-Identifier: GPL-3.0-or-later
from pathlib import Path
import re
import sys
import unittest

ROOT = Path(__file__).parents[1]
sys.path.insert(0, str(ROOT / "scripts"))
import acceptance

DOC = ROOT / "docs/UI-TEST-TAGS.md"
SOURCES = ROOT / "android/app/src/main/kotlin"
# Tags present in the app but missing from docs/UI-TEST-TAGS.md; reported to the UI lane (Q2 handoff).
UNDOCUMENTED = {}  # tag selector value -> reason, for tags missing from docs/UI-TEST-TAGS.md


def documented_patterns():
    """Backticked tags from the contract; `<x>` and `*` are wildcards. Rename history is not a contract."""
    text = re.split(r"^## Renamed or removed", DOC.read_text(), flags=re.MULTILINE)[0]
    patterns = []
    for token in re.findall(r"`([^`\s]+)`", text):
        if not re.fullmatch(r"[a-z][a-z0-9_.\-<>*]*", token) or token.endswith((".kt", ".md")):
            continue
        parts = re.split(r"(<[^>]+>|\*)", token)
        patterns.append(re.compile("".join(".+" if p.startswith("<") or p == "*" else re.escape(p)
                                           for p in parts)))
    return patterns


class SelectorContractTest(unittest.TestCase):
    def test_every_tag_selector_is_documented(self):
        patterns = documented_patterns()
        for key, (kind, value, _, _) in acceptance.SELECTORS.items():
            if kind != "tag" or value in UNDOCUMENTED:
                continue
            sample = value.format(key="0", n="6", level="high")
            with self.subTest(key=key, tag=value):
                self.assertTrue(any(p.fullmatch(sample) for p in patterns), f"{value} not in UI-TEST-TAGS.md")

    def test_every_tag_selector_exists_in_the_app_source(self):
        source = "\n".join(p.read_text() for p in SOURCES.rglob("*.kt"))
        for key, (kind, value, _, _) in acceptance.SELECTORS.items():
            if kind != "tag":
                continue
            # Keyed tags such as "details.tab.${tab.key}" or "setting-$tag" are interpolated: require the
            # literal prefix up to the last separator, and the variable part as a literal elsewhere.
            static = value.split("{")[0]
            with self.subTest(key=key, tag=value):
                if f'"{value}"' in source:
                    continue
                def built(cut):
                    prefix, rest = static[:cut], static[cut:]
                    # The interpolated part is one token; "setting-$tag" must not vouch for "setting-network-x".
                    if re.search(r"[.-]", rest):
                        return False
                    return f'"{prefix}$' in source and (not rest or re.search(
                        rf'"{re.escape(rest)}"|\b{re.escape(rest.upper())}\b', source))
                cuts = [i + 1 for i, c in enumerate(static) if c in ".-"]
                self.assertTrue(any(built(c) for c in cuts), f"{value}: not a literal or interpolated tag in source")

    def test_text_selectors_and_fallbacks_state_why(self):
        for key, (kind, value, fallback, reason) in acceptance.SELECTORS.items():
            with self.subTest(key=key):
                self.assertIn(kind, ("tag", "text", "desc"))
                if kind != "tag" or fallback:
                    self.assertTrue(reason, f"{key} needs a reason for visible text")

    def test_driver_uses_only_catalogued_selectors_and_all_of_them(self):
        code = (ROOT / "scripts/acceptance.py").read_text()
        used = set(re.findall(r'\bsel\("([a-z_]+)"', code)) | set(re.findall(r'details_menu\("([a-z_]+)"', code))
        used |= {f"settings_{k}" for k in ("cellular", "metered")} if 'sel(f"settings_{key}")' in code else set()
        used |= {"tab_trackers", "tab_peers"} if '"tab_trackers", "tab_peers"' in code else set()
        self.assertEqual(set(), used - set(acceptance.SELECTORS), "selector keys missing from SELECTORS")
        self.assertEqual(set(), set(acceptance.SELECTORS) - used, "catalogued selectors the driver never uses")

    def test_tag_match_accepts_plain_and_package_qualified_resource_ids(self):
        selector = acceptance.sel("transfers_row", key="ab" * 20)
        self.assertTrue(acceptance.Device._match({"resource-id": "transfers.row." + "ab" * 20}, selector))
        self.assertTrue(acceptance.Device._match({"resource-id": "pkg:id/transfers.row." + "ab" * 20}, selector))
        self.assertFalse(acceptance.Device._match({"resource-id": "transfers.row.other"}, selector))
        self.assertFalse(acceptance.Device._match({"text": "transfers.row." + "ab" * 20}, selector))


if __name__ == "__main__":
    unittest.main()
