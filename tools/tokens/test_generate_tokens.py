"""Run with: python3 -m unittest discover tools/tokens"""

import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import generate_tokens as g


def token(light="#80612A", dark="#D8B477", kind="color"):
    return {"$type": kind, "$value": light, "$extensions": {"norviq": {"dark": dark}}}


class GenerateTokensTest(unittest.TestCase):
    def setUp(self):
        self.tokens = json.loads(g.SOURCE.read_text(encoding="utf-8"))

    def test_moves_alpha_to_the_front(self):
        self.assertEqual("Color(0x1A80612A)", g.color("#80612A1A"))
        self.assertEqual("Color(0xFF80612A)", g.color("#80612a"))

    def test_refuses_what_is_not_a_colour(self):
        for value in ("80612A", "#80612", "#80612A1", "red", "#80612A1A00"):
            with self.assertRaises(ValueError):
                g.color(value)

    def test_names_a_token_after_its_path(self):
        self.assertEqual("accentWashIos", g.name(("accent", "washIos")))
        self.assertEqual("space6", g.name(("space", "6")))

    def test_writes_every_colour_with_both_themes(self):
        lines = list(g.color_lines(self.tokens["color"]))
        self.assertEqual(59, len(lines))
        self.assertIn(
            "val accentWashIos = TokenColor(light = Color(0x1A80612A), dark = Color(0x1FD8B477))",
            lines,
        )

    def test_needs_a_dark_value(self):
        broken = token()
        del broken["$extensions"]["norviq"]["dark"]
        with self.assertRaises(KeyError):
            list(g.color_lines({"accent": {"action": broken}}))

    def test_refuses_another_type_or_unit(self):
        with self.assertRaises(ValueError):
            list(g.color_lines({"accent": {"action": token(kind="dimension")}}))
        with self.assertRaises(ValueError):
            list(g.space_lines({"1": {"$type": "dimension", "$value": "1rem"}}))

    def test_keeps_the_overshoot(self):
        self.assertIn(
            "val emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1.1f)",
            list(g.motion_lines(self.tokens["motion"])),
        )

    def test_refuses_a_group_it_does_not_know(self):
        self.tokens["shadow"] = {}
        with self.assertRaises(ValueError):
            g.generate(self.tokens)

    def test_check_finds_drift(self):
        with tempfile.TemporaryDirectory() as folder:
            output = Path(folder) / "GeneratedTokens.kt"
            with contextlib.redirect_stderr(io.StringIO()):
                self.assertEqual(1, g.main(["--check"], output=output))
                self.assertEqual(0, g.main([], output=output))
                self.assertEqual(0, g.main(["--check"], output=output))
                output.write_text(output.read_text().replace("0x1A80612A", "0x80612A1A"))
                self.assertEqual(1, g.main(["--check"], output=output))

    def test_committed_file_is_up_to_date(self):
        self.assertEqual(0, g.main(["--check"]))


if __name__ == "__main__":
    unittest.main()
