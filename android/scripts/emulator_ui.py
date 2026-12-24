"""Reads the screen and the app's state for the emulator tests (scripts/emulator-flows.sh).

Commands (each prints its answer on one line, or nothing and exit code 1 when not found):
  find UI.XML LABEL [--contains] [--last] [--between Y1 Y2]
                                   centre "x y" of the visible node whose text or description is LABEL
                                   (with --between, only one whose centre lies between those ys)
  texts UI.XML                     every text and description on screen, one per line
  free-y UI.XML X1 X2 Y1 Y2        a y between Y1 and Y2 where no clickable node crosses x X1..X2
  pref PREFS.PB KEY                a value the app keeps in its DataStore (e.g. anchor, view)
  report RESULTS.TSV               the results as a Markdown table (README of the results branch)
  empty-summaries DUMPSYS.TXT ACTIVE.TXT PACKAGE
                                   how many group summaries of PACKAGE show without a notification under
                                   them (`dumpsys notification`, `cmd notification list`)
  band-diff A.PNG B.PNG Y1 Y2      the share (0.000-1.000) of pixels in rows Y1..Y2 that differ
                                   between two screenshots (`screencap -p`: 8-bit RGB or RGBA)

UI.XML is `uiautomator dump`; PREFS.PB is files/datastore/planner_device.preferences_pb.
Standard library only: it runs on the GitHub Actions runner next to the emulator.
"""

import re
import struct
import sys
import xml.etree.ElementTree as ET
import zlib

BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")


def nodes(xml_text):
    """Every node with its text, description, bounds (x1, y1, x2, y2) and whether it is clickable."""
    root = ET.fromstring(xml_text)
    out = []
    for n in root.iter("node"):
        m = BOUNDS.match(n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        out.append({
            "text": n.get("text", ""),
            "desc": n.get("content-desc", ""),
            "bounds": (x1, y1, x2, y2),
            "clickable": n.get("clickable") == "true",
        })
    return out


def find(xml_text, label, contains=False, last=False, between=None):
    """The centre of the first visible node whose text or description matches [label], or the
    last one with [last] (the bottom bar's tab when a title above says the same). With [between]
    (y1, y2), only a node whose centre lies there (the calendar, not the timer bar above it)."""
    want = label.casefold()
    for n in (reversed(nodes(xml_text)) if last else nodes(xml_text)):
        x1, y1, x2, y2 = n["bounds"]
        if x2 <= x1 or y2 <= y1:
            continue
        if between and not between[0] <= (y1 + y2) // 2 <= between[1]:
            continue
        for value in (n["text"], n["desc"]):
            v = value.casefold()
            if v == want or (contains and want in v):
                return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def texts(xml_text):
    seen = []
    for n in nodes(xml_text):
        for value in (n["text"], n["desc"]):
            if value and value not in seen:
                seen.append(value)
    return seen


def free_y(xml_text, x1, x2, y1, y2, step=10):
    """A y in [y1, y2] where a horizontal swipe from x1 to x2 starts on no clickable item (an event), nearest the middle."""
    # A clickable node as wide as the whole swipe is the calendar itself, not an item on it.
    busy = [n["bounds"] for n in nodes(xml_text) if n["clickable"] and not (n["bounds"][0] <= x1 and n["bounds"][2] >= x2)]

    def free(y):
        return not any(b[1] <= y <= b[3] and b[0] < x2 and b[2] > x1 for b in busy)

    middle = (y1 + y2) // 2
    for d in range(0, (y2 - y1) // 2 + 1, step):
        for y in (middle - d, middle + d):
            if y1 <= y <= y2 and free(y):
                return y
    return None


def pref(data, key):
    """A string value from a Preferences DataStore file (protobuf): the first value after [key]."""
    k = key.encode()
    i = data.find(b"\n" + bytes([len(k)]) + k)
    if i < 0:
        return None
    rest = data[i + 2 + len(k):]
    # The value message: ... 0x2a (string_value, field 5) <length> <bytes>.
    m = re.search(rb"\x2a([\x00-\x7f])", rest[:16])
    if not m:
        return None
    n = m.group(1)[0]
    start = m.end()
    return rest[start:start + n].decode("utf-8", "replace")


def report(tsv_text):
    """The results (one "status<TAB>flow<TAB>step<TAB>detail<TAB>screenshot" per line) as Markdown."""
    rows = [line.split("\t") for line in tsv_text.splitlines() if line.strip()]
    failed = sum(1 for r in rows if r[0] == "FAIL")
    lines = [
        "# Emulator test results",
        "",
        f"{len(rows) - failed} of {len(rows)} checks passed." if rows else "No checks ran.",
        "",
        "| | Flow | Step | Detail | Screen |",
        "|---|---|---|---|---|",
    ]
    for r in rows:
        r = (r + [""] * 5)[:5]
        mark = "✅" if r[0] == "OK" else "❌"
        shot = f"[{r[4]}](shots/{r[4]})" if r[4] else ""
        cells = [c.replace("|", "\\|") for c in r[1:4]]
        lines.append(f"| {mark} | {cells[0]} | {cells[1]} | {cells[2]} | {shot} |")
    return "\n".join(lines) + "\n"


def png_rows(data):
    """The pixel rows of an 8-bit, non-interlaced RGB or RGBA PNG, as (width, channels, [bytes per row])."""
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("not a PNG")
    pos, idat, width = 8, b"", 0
    while pos < len(data):
        length, kind = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + length]
        if kind == b"IHDR":
            width, height, depth, color, _, _, interlace = struct.unpack(">IIBBBBB", body)
            if depth != 8 or color not in (2, 6) or interlace:
                raise ValueError("unsupported PNG")
            channels = 3 if color == 2 else 4
        elif kind == b"IDAT":
            idat += body
        pos += 12 + length
    raw = zlib.decompress(idat)
    stride = width * channels
    rows, prev = [], bytearray(stride)
    for y in range(height):
        start = y * (stride + 1)
        kind, line = raw[start], bytearray(raw[start + 1:start + 1 + stride])
        for i in range(stride):
            a = line[i - channels] if i >= channels else 0
            b = prev[i]
            c = prev[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + a) & 255
            elif kind == 2:
                line[i] = (line[i] + b) & 255
            elif kind == 3:
                line[i] = (line[i] + (a + b) // 2) & 255
            elif kind == 4:
                pa, pb, pc = abs(b - c), abs(a - c), abs(a + b - 2 * c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        rows.append(bytes(line))
        prev = line
    return width, channels, rows


def band_diff(png_a, png_b, y1, y2, tolerance=24):
    """The share of pixels in rows y1..y2 that differ by more than [tolerance] in a colour channel."""
    wa, ca, ra = png_rows(png_a)
    wb, cb, rb = png_rows(png_b)
    if (wa, ca, len(ra)) != (wb, cb, len(rb)):
        return 1.0
    y1, y2 = max(0, y1), min(len(ra), y2)
    changed = total = 0
    for y in range(y1, y2):
        a, b = ra[y], rb[y]
        for x in range(0, wa * ca, ca):
            total += 1
            if any(abs(a[x + k] - b[x + k]) > tolerance for k in range(3)):
                changed += 1
    return changed / total if total else 0.0


RECORD = re.compile(r"NotificationRecord\(.*? pkg=(\S+) .*? key=(.+?): Notification\((.*)")


def empty_summaries(dumpsys_text, active_text, package):
    """How many visible group summaries of [package] have no visible notification in their group."""
    active = {line.strip() for line in active_text.splitlines() if line.strip()}
    summaries, filled = set(), set()
    for m in RECORD.finditer(dumpsys_text):
        pkg, key, rest = m.groups()
        group = re.search(r" groupKey=([^ )]+)", rest)
        if pkg != package or key not in active or not group:
            continue
        (summaries if "GROUP_SUMMARY" in rest else filled).add(group.group(1))
    return len(summaries - filled)


def main(argv):
    cmd = argv[1] if len(argv) > 1 else ""
    if cmd == "find" and len(argv) >= 4:
        with open(argv[2], encoding="utf-8") as f:
            opts = argv[4:]
            between = None
            if "--between" in opts:
                i = opts.index("--between")
                between = (int(opts[i + 1]), int(opts[i + 2]))
            hit = find(f.read(), argv[3], contains="--contains" in opts, last="--last" in opts, between=between)
        if hit is None:
            return 1
        print(f"{hit[0]} {hit[1]}")
        return 0
    if cmd == "texts" and len(argv) == 3:
        with open(argv[2], encoding="utf-8") as f:
            print("\n".join(texts(f.read())))
        return 0
    if cmd == "free-y" and len(argv) == 7:
        with open(argv[2], encoding="utf-8") as f:
            y = free_y(f.read(), *(int(v) for v in argv[3:7]))
        if y is None:
            return 1
        print(y)
        return 0
    if cmd == "pref" and len(argv) == 4:
        with open(argv[2], "rb") as f:
            value = pref(f.read(), argv[3])
        if value is None:
            return 1
        print(value)
        return 0
    if cmd == "band-diff" and len(argv) == 6:
        with open(argv[2], "rb") as fa, open(argv[3], "rb") as fb:
            print(f"{band_diff(fa.read(), fb.read(), int(argv[4]), int(argv[5])):.3f}")
        return 0
    if cmd == "empty-summaries" and len(argv) == 5:
        with open(argv[2], encoding="utf-8") as fd, open(argv[3], encoding="utf-8") as fa:
            print(empty_summaries(fd.read(), fa.read(), argv[4]))
        return 0
    if cmd == "report" and len(argv) == 3:
        with open(argv[2], encoding="utf-8") as f:
            sys.stdout.write(report(f.read()))
        return 0
    sys.stderr.write(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
