import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

from emulator_ui import find, free_y, pref, report, texts  # noqa: E402

SCREEN = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?>
<hierarchy rotation="0">
  <node index="0" text="" content-desc="" clickable="false" bounds="[0,0][1080,2400]">
    <node index="0" text="" content-desc="Menu" clickable="true" bounds="[0,100][120,220]" />
    <node index="1" text="December" content-desc="" clickable="true" bounds="[140,100][500,220]" />
    <node index="2" text="Stand-up" content-desc="" clickable="true" bounds="[300,1180][450,1320]" />
    <node index="3" text="Hidden" content-desc="" clickable="true" bounds="[0,0][0,0]" />
    <node index="4" text="" content-desc="Taken, 9 open" clickable="true" bounds="[0,2000][1080,2100]" />
    <node index="5" text="" content-desc="" clickable="true" bounds="[0,300][1080,1900]" />
  </node>
</hierarchy>
"""


def entry(key, value):
    k = key.encode()
    v = value.encode()
    inner = b"\x2a" + bytes([len(v)]) + v
    body = b"\x0a" + bytes([len(k)]) + k + b"\x12" + bytes([len(inner)]) + inner
    return b"\x0a" + bytes([len(body)]) + body


class FindTest(unittest.TestCase):
    def test_text_or_description_case_blind(self):
        self.assertEqual(find(SCREEN, "menu"), (60, 160))
        self.assertEqual(find(SCREEN, "December"), (320, 160))

    def test_contains_and_missing(self):
        self.assertEqual(find(SCREEN, "Taken", contains=True), (540, 2050))
        self.assertIsNone(find(SCREEN, "Taken"))
        self.assertIsNone(find(SCREEN, "Nieuw"))

    def test_last_match(self):
        two = SCREEN.replace('text="December"', 'text="Taken"').replace('content-desc="Taken, 9 open"', 'content-desc="Taken"')
        self.assertEqual(find(two, "Taken"), (320, 160))
        self.assertEqual(find(two, "Taken", last=True), (540, 2050))

    def test_between(self):
        two = SCREEN.replace('text="December"', 'text="Stand-up"')
        self.assertEqual(find(two, "Stand-up"), (320, 160))
        self.assertEqual(find(two, "Stand-up", between=(300, 1900)), (375, 1250))
        self.assertIsNone(find(two, "Stand-up", between=(1400, 1900)))

    def test_nodes_without_size_are_not_visible(self):
        self.assertIsNone(find(SCREEN, "Hidden"))

    def test_texts(self):
        self.assertEqual(texts(SCREEN)[:3], ["Menu", "December", "Stand-up"])


class FreeYTest(unittest.TestCase):
    def test_skips_events_but_not_the_whole_calendar(self):
        y = free_y(SCREEN, 250, 900, 1200, 1300)
        self.assertIsNone(y)
        y = free_y(SCREEN, 250, 900, 1100, 1500)
        self.assertTrue(y < 1180 or y > 1320)
        self.assertEqual(free_y(SCREEN, 250, 900, 1400, 1600), 1500)


class PrefTest(unittest.TestCase):
    def test_reads_string_values(self):
        data = entry("onboarded", "1") + entry("anchor", "2026-12-21") + entry("view", "week")
        self.assertEqual(pref(data, "anchor"), "2026-12-21")
        self.assertEqual(pref(data, "view"), "week")
        self.assertEqual(pref(data, "onboarded"), "1")
        self.assertIsNone(pref(data, "missing"))


class ReportTest(unittest.TestCase):
    def test_table(self):
        md = report("OK\tWeek\tswipe 1\t2026-12-21\tweek-1.png\nFAIL\tTaken\topen\tnot found: Taken\t\n")
        self.assertIn("1 of 2 checks passed.", md)
        self.assertIn("| ✅ | Week | swipe 1 | 2026-12-21 | [week-1.png](shots/week-1.png) |", md)
        self.assertIn("| ❌ | Taken | open | not found: Taken |  |", md)

    def test_empty(self):
        self.assertIn("No checks ran.", report(""))


if __name__ == "__main__":
    unittest.main()
