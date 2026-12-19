"""The phone tools of the AI testers (docs/testing.md, "AI testers"): the Planner debug app in demo
mode (made-up data, no network) on an Android emulator, driven by an AI agent one command at a
time. Standard library only; it calls adb.

  python3 testers/android/phone.py start PERSONA.JSON      installs nothing; sets the phone up for
                                                            the persona and opens the app in demo mode
  python3 testers/android/phone.py screen DIR NN           screenshot DIR/NN.png + what is on screen
  python3 testers/android/phone.py tap X Y | longpress X Y
  python3 testers/android/phone.py taptext "Text"            taps the element with exactly that text or
                                                            label (an Undo that is gone in a few seconds)
  python3 testers/android/phone.py swipe X1 Y1 X2 Y2 [MS]
  python3 testers/android/phone.py type "text"              types into the focused field
  python3 testers/android/phone.py key back | home | enter | delete | recents
  python3 testers/android/phone.py rotate portrait|landscape
  python3 testers/android/phone.py relaunch                 closes and opens the app (data stays)

Positions are real screen pixels, as `screen` prints them.
"""

import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "to.wim.planner.debug"
ACT = PKG + "/to.wim.planner.MainActivity"
BOUNDS = re.compile(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]")
KEYS = {"back": "KEYCODE_BACK", "home": "KEYCODE_HOME", "enter": "KEYCODE_ENTER", "delete": "KEYCODE_DEL", "recents": "KEYCODE_APP_SWITCH", "tab": "KEYCODE_TAB", "escape": "KEYCODE_ESCAPE"}


def adb(*args, check=False, binary=False, timeout=60):
    out = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    if check and out.returncode != 0:
        raise SystemExit(f"adb {' '.join(args)} failed: {out.stderr.decode(errors='replace')}")
    return out.stdout if binary else out.stdout.decode(errors="replace")


def describe(xml_text, size=None):
    """One line per node a person can see or act on: its kind, text, centre and state."""
    root = ET.fromstring(xml_text)
    lines = []
    if size:
        lines.append(f"Screen {size[0]}x{size[1]} px")
    lines.append("Elements (centre x,y in screen pixels; tap there):")
    packages = set()

    def inner_text(node):
        """The texts of a node's children: Compose puts a button's label on a child node."""
        for c in node.iter("node"):
            if c is not node and (c.get("text", "").strip() or c.get("content-desc", "").strip()):
                return True
        return False

    for n in root.iter("node"):
        m = BOUNDS.match(n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        packages.add(n.get("package", ""))
        text = n.get("text", "").strip()
        desc = n.get("content-desc", "").strip()
        clickable = n.get("clickable") == "true" or n.get("long-clickable") == "true"
        scrollable = n.get("scrollable") == "true"
        editable = n.get("class", "").endswith("EditText")
        if not (text or desc or clickable or scrollable or editable):
            continue
        kind = n.get("class", "").split(".")[-1] or "View"
        state = []
        if n.get("checkable") == "true":
            state.append(f"checked={n.get('checked')}")
        if n.get("selected") == "true":
            state.append("selected")
        if n.get("enabled") == "false":
            state.append("disabled")
        if n.get("focused") == "true":
            state.append("focused")
        if scrollable:
            state.append("scrollable")
        if clickable and not (text or desc):
            if inner_text(n):
                continue  # Its label is on the child, listed next.
            state.append("NO LABEL")
        w, h = x2 - x1, y2 - y1
        name = desc if desc and not text else text if text and not desc else f"{text}" + (f' (description "{desc}")' if desc and desc != text else "")
        lines.append(f"- {kind} \"{name}\" @ {(x1 + x2) // 2},{(y1 + y2) // 2} size {w}x{h}" + (f" ({', '.join(state)})" if state else ""))
    others = sorted(p for p in packages if p and p != PKG and p != "com.android.systemui")
    if others:
        lines.append(f"Other apps on screen: {', '.join(others)}")
    return "\n".join(lines)


def find_text(xml_text, text):
    """The centre of the first node whose text or label is exactly [text] (case and spaces ignored)."""
    want = " ".join(text.split()).casefold()
    for n in ET.fromstring(xml_text).iter("node"):
        m = BOUNDS.match(n.get("bounds", ""))
        if not m:
            continue
        x1, y1, x2, y2 = (int(v) for v in m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        for value in (n.get("text", ""), n.get("content-desc", "")):
            if " ".join(value.split()).casefold() == want:
                return (x1 + x2) // 2, (y1 + y2) // 2
    return None


def ui_xml():
    for _ in range(3):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        text = adb("exec-out", "cat", "/sdcard/ui.xml")
        if "<hierarchy" in text:
            return text[text.index("<?xml") if "<?xml" in text else text.index("<hierarchy"):]
        time.sleep(1)
    return "<hierarchy/>"


def screen_size():
    m = re.search(r"(\d+)x(\d+)", adb("shell", "wm", "size").splitlines()[-1] if adb("shell", "wm", "size") else "")
    return (int(m.group(1)), int(m.group(2))) if m else None


def crashed():
    text = adb("logcat", "-d", "-b", "crash")
    return [line for line in text.splitlines() if PKG in line or "FATAL EXCEPTION" in line][-5:]


def screen(folder, nn):
    os.makedirs(folder, exist_ok=True)
    time.sleep(0.8)
    png = adb("exec-out", "screencap", "-p", binary=True)
    path = os.path.join(folder, f"{nn}.png")
    with open(path, "wb") as f:
        f.write(png)
    text = describe(ui_xml(), screen_size())
    crash = crashed()
    if crash:
        text += "\nCRASH in the log:\n" + "\n".join(crash)
        adb("logcat", "-c", "-b", "crash")
    with open(os.path.join(folder, f"{nn}.txt"), "w") as f:
        f.write(text)
    print(f"Screenshot: {path}\n{text}")


def type_arg(text):
    """`adb shell input text` with spaces and shell characters escaped."""
    out = []
    for ch in text:
        if ch == " ":
            out.append("%s")
        elif ch in "\\'\"`$&|;<>()*?#~!{}[]":
            out.append("\\" + ch)
        else:
            out.append(ch)
    return "".join(out)


def demo_file(persona):
    lines = [f"theme={persona.get('theme', 'light')}", f"lang={persona.get('lang', 'nl')}", f"view={persona.get('view', 'week')}"]
    if persona.get("empty"):
        lines.append("data=empty")
    return "\\n".join(lines) + "\\n"


def start(persona_file):
    with open(persona_file) as f:
        persona = json.load(f)
    adb("shell", "settings", "put", "global", "hide_error_dialogs", "1")
    adb("shell", "settings", "put", "system", "screen_off_timeout", "1800000")
    adb("shell", "svc", "power", "stayon", "true")
    if persona.get("size"):
        adb("shell", "wm", "size", persona["size"])
    if persona.get("density"):
        adb("shell", "wm", "density", str(persona["density"]))
    adb("shell", "settings", "put", "system", "font_scale", str(persona.get("font_scale", 1.0)))
    adb("shell", "cmd", "uimode", "night", "yes" if persona.get("theme") == "dark" else "no")
    locale = persona.get("locale")
    if locale:
        adb("shell", "cmd", "locale", "set-app-locales", PKG, "--locales", locale)
    adb("shell", "am", "force-stop", PKG)
    adb("shell", f"run-as {PKG} sh -c 'mkdir -p files && rm -f files/demo.seeded && printf \"{demo_file(persona)}\" > files/demo'")
    adb("logcat", "-c")
    adb("logcat", "-c", "-b", "crash")
    adb("shell", "am", "start", "-W", "-n", ACT)
    time.sleep(8)
    adb("shell", "am", "broadcast", "-a", "android.intent.action.CLOSE_SYSTEM_DIALOGS")
    print(f"Planner is open on the phone ({persona.get('lang')}, {persona.get('theme')}, text size {persona.get('font_scale', 1.0)}).")


def main(argv):
    if not argv:
        raise SystemExit(__doc__)
    cmd, args = argv[0], argv[1:]
    if cmd == "start":
        start(args[0])
    elif cmd == "screen":
        screen(args[0], args[1] if len(args) > 1 else "00")
    elif cmd == "tap":
        adb("shell", "input", "tap", args[0], args[1])
    elif cmd == "taptext":
        text = " ".join(args)
        at = find_text(ui_xml(), text)
        if at is None:
            raise SystemExit(f'Nothing with the text "{text}" on screen.')
        adb("shell", "input", "tap", str(at[0]), str(at[1]))
        print(f'Tapped "{text}" at {at[0]},{at[1]}.')
    elif cmd == "longpress":
        adb("shell", "input", "swipe", args[0], args[1], args[0], args[1], "900")
    elif cmd == "swipe":
        adb("shell", "input", "swipe", *args[:4], args[4] if len(args) > 4 else "400")
    elif cmd == "type":
        adb("shell", "input", "text", type_arg(" ".join(args)))
    elif cmd == "key":
        adb("shell", "input", "keyevent", KEYS.get(args[0].lower(), args[0]))
    elif cmd == "rotate":
        adb("shell", "settings", "put", "system", "accelerometer_rotation", "0")
        adb("shell", "settings", "put", "system", "user_rotation", "1" if args[0] == "landscape" else "0")
    elif cmd == "relaunch":
        adb("shell", "am", "force-stop", PKG)
        adb("shell", "am", "start", "-W", "-n", ACT)
        time.sleep(5)
    else:
        raise SystemExit(f"Unknown command {cmd}\n{__doc__}")
    if cmd not in ("start", "screen"):
        time.sleep(1.2)
        print("ok")


if __name__ == "__main__":
    main(sys.argv[1:])
