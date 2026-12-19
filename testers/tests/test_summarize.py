import json
import os
import sys
import tempfile
import unittest

sys.path.insert(0, os.path.join(os.path.dirname(__file__), ".."))
sys.path.insert(0, os.path.join(os.path.dirname(__file__), "..", "android"))

import phone  # noqa: E402
import summarize  # noqa: E402

PERSONAS = {"android": [{"id": "a1", "lang": "nl"}, {"id": "a2", "lang": "en"}], "desktop": [{"id": "d1", "lang": "de"}]}


class MatrixTest(unittest.TestCase):
    def test_all_none_and_ids(self):
        self.assertEqual(summarize.matrix(PERSONAS, "android", "all"), {"persona": ["a1", "a2"]})
        self.assertEqual(summarize.matrix(PERSONAS, "android", "a2"), {"persona": ["a2"]})
        # An empty matrix fails in GitHub Actions: "none" is a placeholder the job skips.
        self.assertEqual(summarize.matrix(PERSONAS, "desktop", "none"), {"persona": ["none"]})

    def test_unknown_id_stops(self):
        with self.assertRaises(SystemExit):
            summarize.matrix(PERSONAS, "android", "a1,zz")

    def test_persona_carries_its_platform(self):
        self.assertEqual(summarize.persona(PERSONAS, "desktop", "d1"), {"id": "d1", "lang": "de", "platform": "desktop"})


class SummaryTest(unittest.TestCase):
    def write(self, root, pid, platform, findings=None):
        os.makedirs(os.path.join(root, pid))
        with open(os.path.join(root, pid, "persona.json"), "w") as f:
            json.dump({"id": pid, "platform": platform, "lang": "nl"}, f)
        if findings is not None:
            with open(os.path.join(root, pid, "findings.json"), "w") as f:
                f.write(findings)

    def test_average_rows_and_issues_by_severity(self):
        with tempfile.TemporaryDirectory() as root:
            self.write(root, "a1", "android", json.dumps({"score": 6, "issues": [{"title": "Small", "severity": "minor", "screens": ["03"]}]}))
            self.write(root, "d1", "desktop", json.dumps({"score": 8, "issues": [{"title": "Crash", "severity": "blocker"}]}))
            self.write(root, "x", "desktop")
            text, average = summarize.summary(root)
        self.assertEqual(average, 7.0)
        self.assertIn("**Score: 7.0/10** (average of 2 of 3 testers)", text)
        self.assertIn("NO REPORT", text)
        self.assertLess(text.index("Crash"), text.index("Small"))
        self.assertIn("[03](a1/03.png)", text)

    def test_an_app_that_did_not_open_is_named_and_left_out(self):
        with tempfile.TemporaryDirectory() as root:
            self.write(root, "a1", "android", json.dumps({"score": 6, "issues": []}))
            self.write(root, "d1", "desktop")
            with open(os.path.join(root, "d1", "run.json"), "w") as f:
                json.dump({"exit": -1, "setup": "the app did not open"}, f)
            text, average = summarize.summary(root)
        self.assertEqual(average, 6.0)
        self.assertIn("NOT RUN: the app did not open", text)

    def test_bad_findings_count_as_no_report(self):
        with tempfile.TemporaryDirectory() as root:
            self.write(root, "a1", "android", "{not json")
            self.write(root, "a2", "android", json.dumps({"score": 42, "issues": []}))
            text, average = summarize.summary(root)
        self.assertIsNone(average)
        self.assertIn("Score: none", text)


class TranscriptTest(unittest.TestCase):
    def test_text_tools_and_result(self):
        lines = [
            json.dumps({"type": "assistant", "message": {"content": [{"type": "text", "text": "Ik open de app."}, {"type": "tool_use", "name": "Bash", "input": {"command": "python3 x screen"}}]}}),
            "not json",
            json.dumps({"type": "result", "subtype": "error_max_turns", "num_turns": 150, "is_error": True, "result": "limit"}),
        ]
        text = summarize.transcript(lines)
        self.assertIn("Ik open de app.", text)
        self.assertIn("`Bash: python3 x screen`", text)
        self.assertIn("error_max_turns, 150 turns, error: limit", text)


class PhoneTest(unittest.TestCase):
    XML = """<?xml version='1.0' encoding='UTF-8' standalone='yes' ?><hierarchy rotation="0">
<node text="" content-desc="" class="android.widget.FrameLayout" package="to.wim.planner.debug" clickable="false" bounds="[0,0][1080,2400]">
<node text="Vandaag" content-desc="" class="android.widget.Button" package="to.wim.planner.debug" clickable="true" checkable="false" enabled="true" bounds="[40,200][240,300]" />
<node text="" content-desc="" class="android.view.View" package="to.wim.planner.debug" clickable="true" bounds="[900,200][980,280]" />
<node text="" content-desc="Instellingen" class="android.view.View" package="to.wim.planner.debug" clickable="true" enabled="false" bounds="[1000,200][1080,280]" />
<node text="Week" content-desc="" class="android.widget.Switch" package="to.wim.planner.debug" checkable="true" checked="true" bounds="[0,400][1080,500]" />
<node text="" content-desc="" class="android.view.View" package="to.wim.planner.debug" clickable="false" bounds="[0,0][0,0]" />
<node text="" content-desc="" class="android.view.View" package="to.wim.planner.debug" clickable="true" bounds="[0,600][400,700]"><node text="Stoppen" class="android.widget.TextView" package="to.wim.planner.debug" bounds="[10,610][390,690]" /></node>
</node></hierarchy>"""

    def test_describe_lists_what_a_person_can_see_and_do(self):
        text = phone.describe(self.XML, (1080, 2400))
        self.assertIn("Screen 1080x2400 px", text)
        self.assertIn('- Button "Vandaag" @ 140,250 size 200x100', text)
        self.assertIn('@ 940,240 size 80x80 (NO LABEL)', text)
        self.assertIn('"Instellingen" @ 1040,240 size 80x80 (disabled)', text)
        self.assertIn('"Week" @ 540,450 size 1080x100 (checked=true)', text)
        self.assertNotIn("FrameLayout", text)
        # A button whose label is on its child is listed once, by that child, without NO LABEL.
        self.assertIn('"Stoppen" @ 200,650', text)
        self.assertEqual(text.count("NO LABEL"), 1)

    def test_type_escapes_spaces_and_shell_characters(self):
        self.assertEqual(phone.type_arg("Klant & co's"), "Klant%s\\&%sco\\'s")

    def test_demo_file_options(self):
        self.assertEqual(phone.demo_file({"theme": "dark", "lang": "de"}), "theme=dark\\nlang=de\\nview=week\\n")
        self.assertIn("data=empty", phone.demo_file({"empty": True}))


if __name__ == "__main__":
    unittest.main()


class FindTextTest(unittest.TestCase):
    XML = """<hierarchy><node text="" content-desc="" bounds="[0,0][720,1280]">
<node text="Aufgabe erledigt" content-desc="" bounds="[20,780][400,840]"/>
<node text="Rückgängig" content-desc="" bounds="[420,780][650,840]"/>
<node text="" content-desc="Einstellungen" bounds="[640,100][690,160]"/>
<node text="Leer" content-desc="" bounds="[0,0][0,0]"/>
</node></hierarchy>"""

    def test_text_and_label(self):
        self.assertEqual(phone.find_text(self.XML, "Rückgängig"), (535, 810))
        self.assertEqual(phone.find_text(self.XML, " einstellungen "), (665, 130))

    def test_missing_or_invisible(self):
        self.assertIsNone(phone.find_text(self.XML, "Undo"))
        self.assertIsNone(phone.find_text(self.XML, "Leer"))
