import contextlib
import io
import json
import tempfile
import unittest
from pathlib import Path

import stage1_missing
from import_xcstrings import escape_android


def resources(folder, name, *texts):
    lines = [f'<string name="s{number}">{escape_android(text)}</string>' for number, text in enumerate(texts)]
    path = Path(folder) / name
    path.write_text(f"<resources>{''.join(lines)}</resources>", encoding="utf-8")
    return path


class Stage1MissingTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)

    def test_a_text_is_found_in_either_file_however_it_is_written(self):
        texts = [" and ", ", ", "\"Save more\" isn't a plan?", "a@b.c <&>", "two\nlines", "no\u00a0break"]
        files = (resources(self.folder, "a.xml", *texts[:3]), resources(self.folder, "b.xml", *texts[3:]))

        self.assertEqual([], stage1_missing.missing(texts, files))

    def test_what_neither_file_has_is_printed_and_fails(self):
        literals = self.folder / "literals.json"
        literals.write_text(json.dumps(["Done", "and", "Log in →"]), encoding="utf-8")
        files = (resources(self.folder, "a.xml", "Done"), resources(self.folder, "b.xml", " and "))
        said = io.StringIO()

        with contextlib.redirect_stderr(said):
            code = stage1_missing.main(literals, files)

        self.assertEqual(1, code)
        self.assertEqual('missing: "and"\nmissing: "Log in →"\n', said.getvalue())

    def test_the_repository_has_every_text_of_the_list(self):
        self.assertEqual(0, stage1_missing.main())


if __name__ == "__main__":
    unittest.main()
