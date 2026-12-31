#!/usr/bin/env python3
"""Says which texts of sign-in and onboarding the two string files of core/ui do not have.

    python3 tools/strings/stage1_missing.py

The texts are those of stage1_literals.json beside this script: each as a screen shows it in English, with
%1$s or %1$d where it takes an argument. They are looked for in strings.xml, which is imported from the iOS
catalog, and in strings_stage1.xml, which is written by hand. Each one that neither has is printed, and the
exit code is 1.
"""

import json
import re
import sys
import xml.etree.ElementTree as ElementTree
from pathlib import Path

HERE = Path(__file__).resolve().parent
VALUES = HERE.parents[1] / "core/ui/src/main/res/values"
LITERALS = HERE / "stage1_literals.json"
FILES = (VALUES / "strings.xml", VALUES / "strings_stage1.xml")

ESCAPE = re.compile(r"\\(u[0-9a-fA-F]{4}|.)")


def shown(written):
    """The content of a <string> element as Android shows it: the reverse of the import's escape_android."""
    if len(written) > 1 and written.startswith('"') and written.endswith('"'):
        written = written[1:-1]

    def plain(found):
        code = found.group(1)
        if len(code) > 1:
            return chr(int(code[1:], 16))
        return {"n": "\n", "t": "\t"}.get(code, code)

    return ESCAPE.sub(plain, written)


def texts_of(path):
    return {shown(element.text or "") for element in ElementTree.parse(path).getroot().iter("string")}


def missing(literals, files):
    have = set().union(*(texts_of(path) for path in files))
    return [literal for literal in literals if literal not in have]


def main(literals=LITERALS, files=FILES):
    absent = missing(json.loads(literals.read_text(encoding="utf-8")), files)
    for literal in absent:
        print(f"missing: {json.dumps(literal, ensure_ascii=False)}", file=sys.stderr)
    return 1 if absent else 0


if __name__ == "__main__":
    sys.exit(main())
