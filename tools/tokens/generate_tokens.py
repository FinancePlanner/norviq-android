#!/usr/bin/env python3
"""Writes GeneratedTokens.kt from the design tokens that web, iOS and Android share.

    python3 tools/tokens/generate_tokens.py           writes the file
    python3 tools/tokens/generate_tokens.py --check   exits 1 if the file is not what this would write

tokens.json is a byte copy of norviq-web-v2/design/tokens.json: replace it, never edit it.
"""

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "core/designsystem/tokens/tokens.json"
OUTPUT = ROOT / "core/designsystem/src/main/kotlin/org/norviq/core/designsystem/theme/GeneratedTokens.kt"

HEADER = """\
// Written by tools/tokens/generate_tokens.py from core/designsystem/tokens/tokens.json. Do not edit.
package org.norviq.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
"""


def leaves(node, path=()):
    """Every token under `node` as (path, token)."""
    for key, child in node.items():
        if key.startswith("$"):
            continue
        if "$value" in child:
            yield (*path, key), child
        else:
            yield from leaves(child, (*path, key))


def name(path):
    """The Kotlin name of a token: ("accent", "washIos") is accentWashIos."""
    first, *rest = path
    return first + "".join(part[0].upper() + part[1:] for part in rest)


def expect(token, kind, path):
    if token["$type"] != kind:
        raise ValueError(f"{'.'.join(path)}: expected {kind}, got {token['$type']}")
    return token["$value"]


def color(value):
    """Tokens keep alpha in the last byte, Compose wants it in the first."""
    match = re.fullmatch(r"#([0-9A-Fa-f]{6})([0-9A-Fa-f]{2})?", value)
    if not match:
        raise ValueError(f"not a colour: {value}")
    rgb, alpha = match.groups()
    return f"Color(0x{(alpha or 'FF').upper()}{rgb.upper()})"


def number(value, unit):
    match = re.fullmatch(rf"(\d+){unit}", value)
    if not match:
        raise ValueError(f"not a number of {unit}: {value}")
    return match.group(1)


def color_lines(group):
    for path, token in leaves(group):
        light = color(expect(token, "color", path))
        dark = color(token["$extensions"]["norviq"]["dark"])
        yield f"val {name(path)} = TokenColor(light = {light}, dark = {dark})"


def space_lines(group):
    for path, token in leaves(group):
        yield f"val {name(('space', *path))} = {number(expect(token, 'dimension', path), 'px')}.dp"


def radius_lines(group):
    for path, token in leaves(group):
        yield f"val {name(path)} = {number(expect(token, 'dimension', path), 'px')}.dp"


def type_lines(group):
    for key, token in group.items():
        size = number(expect(token["size"], "dimension", (key, "size")), "px")
        line = number(expect(token["lineHeight"], "dimension", (key, "lineHeight")), "px")
        yield f"val {key} = TokenType(size = {size}, lineHeight = {line})"


def motion_lines(group):
    for path, token in leaves(group):
        if token["$type"] == "duration":
            yield f"const val {name(path).upper()}_MILLIS = {number(token['$value'], 'ms')}"
        else:
            points = ", ".join(f"{float(p):g}f" for p in expect(token, "cubicBezier", path))
            yield f"val {name(path)} = CubicBezierEasing({points})"


GROUPS = {
    "color": ("ColorTokens", color_lines),
    "space": ("SpaceTokens", space_lines),
    "radius": ("RadiusTokens", radius_lines),
    "type": ("TypeTokens", type_lines),
    "motion": ("MotionTokens", motion_lines),
}

# Font stacks name web and iOS fonts. Android's are in Type.kt.
IGNORED = {"font"}


def generate(tokens):
    groups = {key for key in tokens if not key.startswith("$")} - IGNORED
    if groups != set(GROUPS):
        raise ValueError(f"unknown or missing token groups: {sorted(groups ^ set(GROUPS))}")
    parts = [HEADER]
    for group, (kotlin_name, lines) in GROUPS.items():
        body = "".join(f"    {line}\n" for line in lines(tokens[group]))
        parts.append(f"internal object {kotlin_name} {{\n{body}}}\n")
    return "\n".join(parts)


def main(arguments, source=SOURCE, output=OUTPUT):
    if arguments not in ([], ["--check"]):
        print(__doc__, file=sys.stderr)
        return 2
    generated = generate(json.loads(source.read_text(encoding="utf-8")))
    if not arguments:
        output.write_text(generated, encoding="utf-8")
        return 0
    if output.exists() and output.read_text(encoding="utf-8") == generated:
        return 0
    print(f"{output.name} does not match {source.name}; run tools/tokens/generate_tokens.py", file=sys.stderr)
    return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
