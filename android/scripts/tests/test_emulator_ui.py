import os
import sys
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))

import struct  # noqa: E402
import zlib  # noqa: E402

from emulator_ui import empty_summaries, band_diff, find, free_y, png_rows, pref, report, texts  # noqa: E402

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


def png(rows, channels=4, filters=None):
    """A PNG of these pixel rows (lists of channel values), each row with its filter type (default 0)."""
    width = len(rows[0]) // channels

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    raw, prev = b"", [0] * len(rows[0])
    for y, row in enumerate(rows):
        f = (filters or [0] * len(rows))[y]
        out = []
        for i, v in enumerate(row):
            a = row[i - channels] if i >= channels else 0
            b = prev[i]
            c = prev[i - channels] if i >= channels else 0
            pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
            pred = [0, a, b, (a + b) // 2, a if pa <= pb and pa <= pc else b if pb <= pc else c][f]
            out.append((v - pred) & 255)
        raw += bytes([f] + out)
        prev = row
    color = 6 if channels == 4 else 2
    ihdr = struct.pack(">IIBBBBB", width, len(rows), 8, color, 0, 0, 0)
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", ihdr) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b"")


ROWS = [
    [10, 20, 30, 255, 200, 100, 50, 255, 0, 0, 0, 255],
    [11, 22, 33, 255, 210, 90, 60, 255, 5, 5, 5, 255],
    [12, 24, 36, 255, 220, 80, 70, 255, 9, 9, 9, 255],
    [13, 26, 39, 255, 230, 70, 80, 255, 250, 250, 250, 255],
    [14, 28, 42, 255, 240, 60, 90, 255, 1, 2, 3, 255],
]


class PngTest(unittest.TestCase):
    def test_every_filter_type_decodes(self):
        width, channels, rows = png_rows(png(ROWS, filters=[0, 1, 2, 3, 4]))
        self.assertEqual((width, channels), (3, 4))
        self.assertEqual([list(r) for r in rows], ROWS)

    def test_rgb(self):
        rgb = [[v for i, v in enumerate(r) if i % 4 != 3] for r in ROWS]
        self.assertEqual([list(r) for r in png_rows(png(rgb, channels=3, filters=[4, 3, 2, 1, 0]))[2]], rgb)

    def test_band_diff_counts_only_the_band(self):
        changed = [list(r) for r in ROWS]
        changed[4] = [255 - v if i % 4 != 3 else v for i, v in enumerate(changed[4])]
        a, b = png(ROWS), png(changed)
        self.assertEqual(band_diff(a, b, 0, 4), 0.0)
        self.assertEqual(band_diff(a, b, 4, 5), 1.0)
        self.assertAlmostEqual(band_diff(a, b, 3, 5), 0.5)

    def test_small_differences_are_ignored(self):
        near = [[min(255, v + 10) for v in r] for r in ROWS]
        self.assertEqual(band_diff(png(ROWS), png(near), 0, 5), 0.0)

    def test_other_size_counts_as_all_changed(self):
        self.assertEqual(band_diff(png(ROWS), png(ROWS[:4]), 0, 4), 1.0)


class EmptySummariesTest(unittest.TestCase):
    PKG = "to.wim.planner.debug"
    SUMMARY = "0|to.wim.planner.debug|24289|planner.events:1|10234"
    CHILD = "0|to.wim.planner.debug|3088|null|10234"

    def record(self, key, flags, group):
        return (f"    NotificationRecord(0x02db0ae0: pkg={self.PKG} user=UserHandle{{0}} id=1 tag=t importance=4 key={key}: "
                f"Notification(channel=events flags={flags} color=0x00000000 groupKey={group} vis=PRIVATE))\n")

    def test_counts_only_visible_summaries_without_a_visible_child(self):
        dump = self.record(self.SUMMARY, "AUTO_CANCEL|GROUP_SUMMARY", "planner.events:1") + self.record(self.CHILD, "AUTO_CANCEL", "planner.events:1")
        both = self.SUMMARY + "\n" + self.CHILD + "\n"
        self.assertEqual(empty_summaries(dump, both, self.PKG), 0)
        self.assertEqual(empty_summaries(dump, self.SUMMARY, self.PKG), 1)
        self.assertEqual(empty_summaries(dump, self.CHILD, self.PKG), 0)
        self.assertEqual(empty_summaries(dump, self.SUMMARY, "other.app"), 0)
