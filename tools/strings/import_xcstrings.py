#!/usr/bin/env python3
"""Writes the string resources of core/ui from the iOS string catalog.

    python3 tools/strings/import_xcstrings.py --xcstrings <path> --commit <sha>   writes the files
    python3 tools/strings/import_xcstrings.py --xcstrings <path> --check          exits 1 if they would change
    python3 tools/strings/import_xcstrings.py --check                             the same without the catalog: exits 1
                                                                                  if a file was edited since the import
    --out <res folder> and --map <key-map.json> say where; both default to the ones in this repository
    --new-map accepts a map without every name the files have: without the flag that is taken for a mistake

Its tests run from the repository root with
python3 -B -m unittest discover tools/strings

The catalog is financeplan/Localizable.xcstrings of the iOS app, and --commit is the commit it is read
at, which the files name in their header. --check takes it from that header.

    git -C <ios> show origin/main:financeplan/Localizable.xcstrings > <path>

- key-map.json says which resource name each iOS key has. A name never changes once given, and no
  entry is ever removed, so it is never given to another key either.
- keep-stale.json lists the keys the catalog marks stale that the iOS source still uses.
- overrides.json gives the Android text, in both languages, where the iOS one does not work: it names
  something only Apple has, carries Markdown or inflection that Android would print, or is wrong until
  the catalog is corrected. "allow" lists the keys whose Apple wording is right on Android too. "drops"
  lists, by number, the arguments of the key that the override leaves out, such as an English plural
  "s". The texts name what stays by the key's numbers. The resource numbers it from 1 again, so a
  caller passes only what is left, in the key's order, whichever argument was dropped.
- generated.sha256 holds a hash of what the import read here and of all it wrote. Whoever has no iOS catalog, such as
  CI, sees by it that a file was edited by hand, or that the import was not run again.

The text is fixed in the iOS catalog or in overrides.json, never in the generated files.
"""

import argparse
import hashlib
import json
import re
import sys
import unicodedata
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[1]
OUT = ROOT / "core/ui/src/main/res"
MAP = HERE / "key-map.json"
OVERRIDES = HERE / "overrides.json"
KEEP_STALE = HERE / "keep-stale.json"

ENGLISH, PORTUGUESE = "en", "pt-PT"
FOLDERS = {ENGLISH: "values", PORTUGUESE: "values-pt-rPT"}
QUANTITIES = ("zero", "one", "two", "few", "many", "other")

# What lint says about the imported texts that only the catalog could change. Set on the generated
# files alone, so the same checks still hold for every other resource.
IGNORED_LINT = ("UnusedResources", "PluralsCandidate", "TypographyDashes", "TypographyEllipsis", "Typos")

# Names that are taken: :app's, and the unprefixed ones of the libraries on its classpath. A library
# string of the same name would be replaced by ours, "selected" in what TalkBack says for one.
RESERVED = frozenset(
    "app_name "
    # androidx.compose.ui and foundation
    "androidx_compose_foundation_autofill androidx_compose_ui_autofill close_drawer close_sheet "
    "default_error_message default_popup_window_title dropdown_menu in_progress indeterminate navigation_menu "
    "not_selected range_end range_start selected snackbar_pane_title state_empty state_off state_on switch_role "
    "tab template_percent tooltip_description tooltip_label "
    # androidx.core and startup
    "androidx_startup call_notification_answer_action call_notification_answer_video_action "
    "call_notification_decline_action call_notification_hang_up_action call_notification_incoming_text "
    "call_notification_ongoing_text call_notification_screening_text status_bar_notification_info_overflow".split()
)
# Those of core/designsystem all start with this.
RESERVED_PREFIX = "ds_"
MAX_NAME = 60
KEYWORDS = frozenset(
    # Java's, which aapt refuses as resource names, then Kotlin's hard ones, which would need backticks.
    "abstract assert boolean break byte case catch char class const continue default do double else enum "
    "extends false final finally float for goto if implements import instanceof int interface long native "
    "new null package private protected public return short static strictfp super switch synchronized this "
    "throw throws transient true try void volatile while "
    "as fun in is object typealias typeof val var when".split()
)

# Every specifier the catalog uses, and %%. No space flag: "100% sure" holds no specifier.
SPECIFIER = re.compile(r"%%|%(?:(?P<number>\d+)\$)?(?P<type>@|lld|\+?(?:\.\d+)?f)")
# What any other printf conversion looks like.
CONVERSION = re.compile(r"%(?:\d+\$)?[-+#0]*\d*(?:\.\d+)?(?:hh|h|ll|l|q|z|j|t)?[@a-zA-Z]")
MARKUP = re.compile(r"\*\*|\]\(|\^\[")
# Whole words, but also "iOS18" and "Face IDs". "Curiosidade" holds "ios".
APPLE = re.compile(
    r"(?<!\w)(?:Face ID|Touch ID|App Store|iPhone|iPad|iPadOS|iCloud|TestFlight|iOS|Siri|StoreKit"
    r"|Apple Pay|Apple Wallet|AirDrop|Files app)s?(?![^\W\d_])",
    re.IGNORECASE,
)
NAME = re.compile(r"[a-z][a-z0-9_]*")
HEADER_COMMIT = re.compile(r"from norviq-ios (\S+),")


class CatalogError(ValueError):
    pass


def digest(key):
    return hashlib.sha1(key.encode("utf-8")).hexdigest()


def resource_name(key, taken):
    """The name of a new key, made from the key so that editing the English text cannot change it."""
    text = re.sub(r"\^?\[([^\]]*)\]\([^)]*\)", r"\1", key)
    text = SPECIFIER.sub(lambda found: " percent " if found.group() == "%%" else " arg ", text)
    text = text.replace("%", " percent ").replace("'", "").replace("\u2019", "")
    ascii_text = unicodedata.normalize("NFKD", text).encode("ascii", "ignore").decode()
    name = "_".join(re.findall(r"[a-z0-9]+", ascii_text.lower())) or "s_" + digest(key)[:6]
    if name[0].isdigit() or name in KEYWORDS or name.startswith(RESERVED_PREFIX):
        name = "s_" + name

    def suffixed(length):
        return name[: MAX_NAME - length - 1].rstrip("_") + "_" + digest(key)[:length]

    if len(name) <= MAX_NAME and name not in taken:
        return name
    return next(candidate for candidate in map(suffixed, range(6, 41)) if candidate not in taken)


def is_reserved(name):
    return name in RESERVED or name.startswith(RESERVED_PREFIX)


def check_names(names):
    """Refuses a key-map.json that would give a resource a name it cannot have or must not have."""
    if not isinstance(names, dict):
        raise CatalogError("key-map.json is not an object of key: name")
    errors, owners = [], {}
    for key, name in names.items():
        if not (isinstance(name, str) and NAME.fullmatch(name) and len(name) <= MAX_NAME and name not in KEYWORDS):
            errors.append(f"key-map.json: {key!r} has the name {name!r}, which is not a resource name")
            continue
        if is_reserved(name):
            errors.append(f"key-map.json: {key!r} has the name {name!r}, which is reserved")
        if name in owners:
            errors.append(f"key-map.json gives the name {name} to two keys: {owners[name]!r} and {key!r}")
        owners[name] = key
    if errors:
        raise CatalogError("\n".join(errors))


def arguments(text):
    """The arguments a text takes, as {number: "s" or "d"}, numbering them in order where it does not."""
    found = [match for match in SPECIFIER.finditer(text) if match.group() != "%%"]
    numbered = [match for match in found if match["number"]]
    if numbered and len(numbered) != len(found):
        raise CatalogError("numbered and unnumbered specifiers together")
    taken = {}
    for position, match in enumerate(found, 1):
        number = int(match["number"] or position)
        kind = "d" if match["type"] == "lld" else "s"
        if taken.setdefault(number, kind) != kind:
            raise CatalogError(f"argument {number} is of two types")
    return taken


def convert_format(text, formatted=None, renumber=None):
    """The text with Android specifiers. A float becomes %s: MoneyFormatter formats numbers first.

    `formatted` says whether Android will format the string. It defaults to whether it takes arguments;
    a plural form may take none and still be formatted. `renumber` maps an argument's number to the one
    it gets, where an override has left out an argument before it.
    """
    if formatted is None:
        formatted = bool(arguments(text))
    rest = SPECIFIER.sub("", text)
    if ("%" in rest) if formatted else CONVERSION.search(rest):
        raise CatalogError("a % that is neither a known specifier nor %%")
    position = 0

    def replace(match):
        nonlocal position
        if match.group() == "%%":
            return "%%" if formatted else "%"
        position += 1
        number = int(match["number"] or position)
        return f"%{(renumber or {}).get(number, number)}${'d' if match['type'] == 'lld' else 's'}"

    return SPECIFIER.sub(replace, text)


def escape_android(text):
    """The text as the content of a <string> element."""
    escaped = text.replace("\\", "\\\\")
    for plain, written in (
        ("&", "&amp;"),
        ("<", "&lt;"),
        (">", "&gt;"),
        ("'", "\\'"),
        ('"', '\\"'),
        ("@", "\\@"),
        ("?", "\\?"),
        ("\n", "\\n"),
        ("\t", "\\t"),
    ):
        escaped = escaped.replace(plain, written)
    # A space that is not the plain one: written out, so that nothing on the way takes it for one.
    escaped = "".join(
        f"\\u{ord(char):04X}" if char != " " and unicodedata.category(char) in ("Zs", "Zl", "Zp") else char
        for char in escaped
    )
    if any(ord(char) < 32 for char in escaped):
        raise CatalogError("a control character")
    # aapt drops edge spaces and folds runs of them, unless the string is quoted.
    if escaped != escaped.strip(" ") or "  " in escaped:
        return f'"{escaped}"'
    return escaped


def check_quantities(forms):
    unknown = sorted(set(forms) - set(QUANTITIES))
    if unknown:
        raise CatalogError(f"not a plural quantity: {', '.join(unknown)}")
    if "other" not in forms:
        raise CatalogError('a plural needs "other"')


def read_override(override):
    """(English, Portuguese, the numbers of the arguments left out), each text or plural checked for shape."""
    if not isinstance(override, dict) or set(override) - {"drops"} != {ENGLISH, PORTUGUESE}:
        raise CatalogError(f'an override has {ENGLISH} and {PORTUGUESE}, both, and may have "drops": not {override!r}')
    for language in (ENGLISH, PORTUGUESE):
        value = override[language]
        if isinstance(value, dict):
            check_quantities(value)
        if not all(isinstance(text, str) and text for text in forms_of(value).values()):
            raise CatalogError(f"the {language} of an override is a text or a plural of texts, none empty")
    english, portuguese = override[ENGLISH], override[PORTUGUESE]
    if isinstance(english, dict) != isinstance(portuguese, dict):
        raise CatalogError("an override is a plural in both languages or in neither")
    drops = override.get("drops", [])
    if not isinstance(drops, list) or any(type(number) is not int for number in drops):
        raise CatalogError('"drops" is a list of argument numbers')
    return english, portuguese, set(drops)


def read_text(localization):
    """(text or {quantity: text}, whether it is translated, whether it waits for review)."""
    if set(localization) == {"stringUnit"}:
        units = {None: localization["stringUnit"]}
    elif set(localization) == {"variations"} and set(localization["variations"]) == {"plural"}:
        forms = localization["variations"]["plural"]
        check_quantities(forms)
        if any(set(form) != {"stringUnit"} for form in forms.values()):
            raise CatalogError("a plural of a shape this script does not know")
        units = {quantity: forms[quantity]["stringUnit"] for quantity in QUANTITIES if quantity in forms}
    else:
        raise CatalogError("a localization that is neither a text nor a plural")
    values = {quantity: unit["value"] for quantity, unit in units.items()}
    states = {unit.get("state") for unit in units.values()}
    return values.get(None, values), states == {"translated"}, "needs_review" in states


def is_translated(entry):
    localization = entry.get("localizations", {}).get(PORTUGUESE)
    if localization is None:
        return False
    value, translated, _ = read_text(localization)
    return translated and all(forms_of(value).values())


def forms_of(value):
    return value if isinstance(value, dict) else {None: value}


def check_arguments(value, expected, dropped=frozenset()):
    for quantity, text in forms_of(value).items():
        taken = arguments(text)
        still_used = sorted(dropped & taken.keys())
        if still_used:
            raise CatalogError(f"drops argument {still_used[0]} and still uses it")
        complete = quantity in (None, "other")
        if not (taken == expected if complete else taken.items() <= expected.items()):
            raise CatalogError("specifiers differ from the English ones")


def check_wording(value, allowed):
    for text in forms_of(value).values():
        if MARKUP.search(text):
            raise CatalogError("markup that Android would print: give it an override")
        if not allowed and APPLE.search(text):
            raise CatalogError("Apple wording: give it an override or allow it")


def convert(value, formatted, renumber):
    converted = {
        quantity: escape_android(convert_format(text, formatted, renumber))
        for quantity, text in forms_of(value).items()
    }
    return converted if isinstance(value, dict) else converted[None]


def read_entry(key, entry, override, allowed):
    """The resource of one live key, or None where there is nothing to translate.

    Returns (texts by language, formatted, Portuguese missing from the catalog, Portuguese under review).
    """
    catalog = entry.get("localizations", {})
    english, portuguese, review, translated = key, None, False, False
    if ENGLISH in catalog:
        english = read_text(catalog[ENGLISH])[0]
    if PORTUGUESE in catalog:
        value, translated, review = read_text(catalog[PORTUGUESE])
        translated = translated and all(forms_of(value).values())
        portuguese = value if translated else None

    reference = forms_of(english)
    reference = reference.get(None, reference.get("other"))
    words = SPECIFIER.sub("", reference)
    if override is None and not any(char.isalpha() for char in words):
        return None

    expected, dropped = arguments(reference), set()
    if override is not None:
        english, portuguese, dropped = read_override(override)
        unknown = sorted(dropped - expected.keys())
        if unknown:
            raise CatalogError(f"drops argument {unknown[0]}, which the key does not have")
        expected = {number: kind for number, kind in expected.items() if number not in dropped}
    elif portuguese is not None and isinstance(english, dict) != isinstance(portuguese, dict):
        raise CatalogError("a plural in one language and not in the other")

    texts = {ENGLISH: english}
    if portuguese is not None:
        texts[PORTUGUESE] = portuguese
    for value in texts.values():
        check_arguments(value, expected, dropped)
        check_wording(value, allowed)

    # Lint asks Portuguese for "many", which the catalog does not have: it reads like "other".
    if isinstance(texts.get(PORTUGUESE), dict):
        forms = {"many": texts[PORTUGUESE]["other"], **texts[PORTUGUESE]}
        texts[PORTUGUESE] = {quantity: forms[quantity] for quantity in QUANTITIES if quantity in forms}

    formatted = isinstance(english, dict) or bool(expected)
    # Android and lint want the numbers without a gap.
    renumber = {number: position for position, number in enumerate(sorted(expected), 1)} if dropped else None
    converted = {language: convert(value, formatted, renumber) for language, value in texts.items()}
    return converted, formatted, not translated, review


def render(resources, commit):
    """strings.xml of one language. `resources` is a list of (name, text or plural forms, formatted)."""
    ignore = ""
    if IGNORED_LINT:
        ignore = f' xmlns:tools="http://schemas.android.com/tools" tools:ignore="{",".join(IGNORED_LINT)}"'
    lines = [
        '<?xml version="1.0" encoding="utf-8"?>',
        f"<!-- Generated. Do not edit. tools/strings/import_xcstrings.py wrote this from norviq-ios {commit},",
        "     financeplan/Localizable.xcstrings and tools/strings/overrides.json. -->",
        f"<resources{ignore}>",
    ]
    for name, value, formatted in sorted(resources):
        if isinstance(value, dict):
            lines.append(f'    <plurals name="{name}">')
            lines += [f'        <item quantity="{quantity}">{text}</item>' for quantity, text in value.items()]
            lines.append("    </plurals>")
        else:
            literal = ' formatted="false"' if not formatted and "%" in value else ""
            lines.append(f'    <string name="{name}"{literal}>{value}</string>')
    lines.append("</resources>")
    return "\n".join(lines) + "\n"


def written_names(paths):
    """The resource names of the files as they are now."""
    texts = (path.read_text(encoding="utf-8") for path in paths if path.exists())
    return {name for text in texts for name in re.findall(r'<(?:string|plurals) name="([^"]*)"', text)}


def build(catalog, names, overrides, keep_stale, commit):
    """(files by language, the key map, the summary). Raises CatalogError naming every key at fault."""
    strings = catalog["strings"]
    check_names(names)
    stale = {key for key, entry in strings.items() if entry.get("extractionState") == "stale"}
    live = [key for key in sorted(strings) if key not in stale or key in keep_stale]
    errors = [f"keep-stale.json: {key!r} is not in the catalog" for key in keep_stale if key not in strings]

    read, without_letters, review = {}, [], []
    missing_portuguese = 0
    for key in live:
        override = overrides["overrides"].get(key)
        try:
            entry = read_entry(key, strings[key], override, key in overrides["allow"])
        except CatalogError as error:
            errors.append(f"{key!r}: {error}")
            continue
        if entry is None:
            without_letters.append(key)
            continue
        read[key] = entry
        missing_portuguese += entry[2]
        if entry[3]:
            review.append(key)

    for file, keys in (("overrides", overrides["overrides"]), ("allow", overrides["allow"])):
        errors += [f"overrides.json, {file}: {key!r} is not a live key" for key in keys if key not in live]
    if errors:
        raise CatalogError("\n".join(errors))

    names = dict(names)
    taken = set(names.values()) | RESERVED
    for key in sorted(read.keys() - names.keys()):
        names[key] = resource_name(key, taken)
        taken.add(names[key])

    files = {
        language: render(
            [(names[key], texts[language], formatted) for key, (texts, formatted, *_) in read.items() if language in texts],
            commit,
        )
        for language in FOLDERS
    }

    # Over every live key, those left out too: the brief's counts are of the catalog.
    floats = [key for key in live if any(match.group()[-1] == "f" for match in SPECIFIER.finditer(key))]
    live_untranslated = sum(not is_translated(strings[key]) for key in strings.keys() - stale)

    unwritten = sorted((names[key], key) for key in names.keys() - read.keys())

    plurals = sum(isinstance(texts[ENGLISH], dict) for texts, *_ in read.values())
    without_portuguese = sum(PORTUGUESE not in texts for texts, *_ in read.values())
    summary = [
        f"keys: {len(strings)}, live: {len(strings) - len(stale)}, stale but kept: {len(stale & set(keep_stale))}",
        f"imported: {len(read)} ({plurals} plurals), {len(overrides['overrides'])} of them overridden",
        f"left out, stale: {len(strings) - len(live)}",
        f"left out, no letters: {len(without_letters)}",
        f"Portuguese missing: {missing_portuguese} imported keys have no translated text in the catalog; "
        f"{without_portuguese} still have none after the overrides "
        f"({live_untranslated} of the catalog's live keys have no translated text)",
        f"needs_review: {len(review)}",
        *(f"    {key!r}" for key in review),
        f"floats: {len(floats)}",
        *(f"    {key!r}{' (left out)' if key in without_letters else ''}" for key in floats),
        f"names no longer written: {len(unwritten)}",
        *(f"    {name} ({key!r})" for name, key in unwritten),
    ]
    return files, names, "\n".join(summary)


def hash_lines(contents):
    """What generated.sha256 says about the files, given as {path: bytes}."""
    folders = set(FOLDERS.values())
    return "".join(
        f"{hashlib.sha256(content).hexdigest()}  "
        f"{path.parent.name + '/' if path.parent.name in folders else ''}{path.name}\n"
        for path, content in contents.items()
    )


def check_hashes(paths, hashes):
    """1 if one of the files is not as the last import left it."""
    written = set(hashes.read_text(encoding="utf-8").splitlines()) if hashes.exists() else set()
    now = {path: path.read_bytes() if path.exists() else b"" for path in paths}
    changed = [path for path in now if hash_lines({path: now[path]}).strip() not in written]
    for path in changed:
        print(f"{path} is not as the import left it, by {hashes.name}", file=sys.stderr)
    if changed:
        print("Undo it, or fix the text as tools/strings/import_xcstrings.py says and run that", file=sys.stderr)
    return 1 if changed else 0


def main(command_line, overrides=OVERRIDES, keep_stale=KEEP_STALE):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--xcstrings", type=Path)
    parser.add_argument("--out", default=OUT, type=Path)
    parser.add_argument("--map", default=MAP, type=Path)
    parser.add_argument("--commit")
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--new-map", action="store_true")
    options = parser.parse_args(command_line)

    paths = {language: options.out / folder / "strings.xml" for language, folder in FOLDERS.items()}
    hashes = options.map.with_name("generated.sha256")
    if not options.xcstrings:
        if not options.check:
            parser.error("the import needs --xcstrings")
        return check_hashes([*paths.values(), options.map, overrides, keep_stale], hashes)

    commit = options.commit
    if not commit and options.check and paths[ENGLISH].exists():
        found = HEADER_COMMIT.search(paths[ENGLISH].read_text(encoding="utf-8"))
        commit = found and found[1]
    if not commit:
        print("say which iOS commit the catalog is read at, with --commit", file=sys.stderr)
        return 2

    def unique(pairs):
        keys = [key for key, _ in pairs]
        twice = sorted({key for key in keys if keys.count(key) > 1})
        if twice:
            raise CatalogError(f"{', '.join(map(repr, twice))} written twice")
        return dict(pairs)

    def load(path, missing=None):
        if missing is not None and not path.exists():
            return missing
        try:
            return json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique)
        except ValueError as error:
            raise CatalogError(f"{path.name}: {error}") from error

    try:
        known = load(options.map, {})
        files, names, summary = build(load(options.xcstrings), known, load(overrides), load(keep_stale), commit)
        lost = written_names(paths.values()) - set(known.values())
        if lost and not options.new_map:
            raise CatalogError(
                f"{options.map} lacks names the files have, so they could move: {', '.join(sorted(lost))}\n"
                "Restore the entries, or --new-map to give names afresh"
            )
    except CatalogError as error:
        print(error, file=sys.stderr)
        return 1
    print(summary)

    outputs = {paths[language]: text for language, text in files.items()}
    outputs[options.map] = json.dumps(names, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    contents = {path: text.encode() for path, text in outputs.items()}
    outputs[hashes] = hash_lines({**contents, overrides: overrides.read_bytes(), keep_stale: keep_stale.read_bytes()})
    if options.check:
        changed = [path for path, text in outputs.items() if not path.exists() or path.read_bytes() != text.encode()]
        for path in changed:
            print(f"{path} would change; run tools/strings/import_xcstrings.py", file=sys.stderr)
        return 1 if changed else 0
    for path, text in outputs.items():
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(text.encode())
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
