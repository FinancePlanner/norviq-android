"""Run from the repository root: python3 -B -m unittest tools/strings/test_import_xcstrings.py"""

import contextlib
import hashlib
import io
import json
import sys
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))

import import_xcstrings as s  # noqa: E402


def sha(key):
    return hashlib.sha1(key.encode("utf-8")).hexdigest()[:6]


def unit(value, state="translated"):
    return {"stringUnit": {"state": state, "value": value}}


def entry(en=None, pt=None, pt_state="translated", stale=False):
    result = {}
    localizations = {}
    if en is not None:
        localizations["en"] = unit(en)
    if pt is not None:
        localizations["pt-PT"] = unit(pt, pt_state)
    if localizations:
        result["localizations"] = localizations
    if stale:
        result["extractionState"] = "stale"
    return result


def plural(en, pt):
    def forms(texts):
        return {"variations": {"plural": {quantity: unit(text) for quantity, text in texts.items()}}}

    return {"localizations": {"en": forms(en), "pt-PT": forms(pt)}}


FOUR_KEYS = {
    "Good evening": entry(pt="Boa noite"),
    "%@ of %@": entry(en="%1$@ of %2$@", pt="%1$@ de %2$@"),
    "Untranslated": entry(),
    "Under review": entry(pt="Em revisão", pt_state="needs_review"),
}


class NameTest(unittest.TestCase):
    def test_names_after_the_key(self):
        self.assertEqual("good_evening", s.resource_name("Good evening", set()))
        self.assertEqual("performers_arg", s.resource_name("Performers · %@", set()))
        self.assertEqual("arg_shares", s.resource_name("%@ shares", set()))
        self.assertEqual("target_percent", s.resource_name("Target %", set()))
        self.assertEqual("couldnt_load", s.resource_name("Couldn’t load", set()))
        self.assertEqual("cafe", s.resource_name("Café", set()))

    def test_leaves_markup_out_of_a_name(self):
        self.assertEqual("following_arg_pilot", s.resource_name("Following ^[%lld pilot](inflect: true)", set()))
        self.assertEqual("email_us_now", s.resource_name("Email [us](mailto:a@b.c) **now**", set()))

    def test_may_not_start_with_a_digit_or_be_a_keyword(self):
        self.assertEqual("s_10th_percentile", s.resource_name("10th percentile", set()))
        for key in ("Continue", "Return", "New", "Default", "Import", "In", "When", "Val"):
            self.assertEqual("s_" + key.lower(), s.resource_name(key, set()), key)

    def test_keeps_off_the_names_other_modules_use(self):
        self.assertEqual("s_ds_up", s.resource_name("DS up", set()))
        self.assertEqual("app_name_" + sha("App name"), s.resource_name("App name", set(s.RESERVED)))

    def test_keeps_off_the_names_libraries_give_their_own_strings(self):
        for key in ("Selected", "Not selected", "Tab", "In progress", "Close sheet"):
            name = key.lower().replace(" ", "_") + "_" + sha(key)
            self.assertEqual(name, s.resource_name(key, set(s.RESERVED)))

    def test_truncates_with_a_hash_of_the_key(self):
        name = s.resource_name("x" * 300, set())
        self.assertLessEqual(len(name), 60)
        self.assertTrue(name.endswith("_" + sha("x" * 300)), name)

    def test_a_collision_gets_the_hash_suffix(self):
        self.assertEqual("save_" + sha("Save"), s.resource_name("Save", {"save"}))

    def test_a_taken_suffix_is_not_taken_twice(self):
        name = s.resource_name("Save", {"save", "save_" + sha("Save")})
        self.assertNotIn(name, {"save", "save_" + sha("Save")})
        self.assertTrue(name.startswith("save_"), name)


class FormatTest(unittest.TestCase):
    def test_numbers_every_argument(self):
        self.assertEqual("Performers · %1$s", s.convert_format("Performers · %@"))
        self.assertEqual("%1$s of %2$s", s.convert_format("%@ of %@"))
        self.assertEqual("%1$d items in %2$s", s.convert_format("%lld items in %@"))
        self.assertEqual("%1$s and %2$s", s.convert_format("%1$@ and %2$@"))
        self.assertEqual("%2$s, %1$d", s.convert_format("%2$@, %1$lld"))

    def test_a_float_is_text_by_the_time_it_arrives(self):
        self.assertEqual("%1$s YoY", s.convert_format("%+.1f YoY"))
        self.assertEqual("$%1$s - $%2$s", s.convert_format("$%.2f - $%.2f"))

    def test_a_literal_percent_is_escaped_only_beside_an_argument(self):
        self.assertEqual("%1$s%% of spend", s.convert_format("%@%% of spend"))
        self.assertEqual("100% sure", s.convert_format("100% sure"))
        self.assertEqual("100% sure", s.convert_format("100%% sure"))
        self.assertEqual("Pillars must total 100%", s.convert_format("Pillars must total 100%"))
        self.assertEqual("Shock % applies", s.convert_format("Shock % applies"))

    def test_refuses_a_percent_it_does_not_understand(self):
        for text in ("%d items", "%s", "%lu", "%5.2f", "%@ is 100% sure", "%@ at %", "%1$@ and %@"):
            with self.assertRaises(ValueError, msg=text):
                s.convert_format(text)


class EscapeTest(unittest.TestCase):
    def test_escapes_what_android_and_xml_read(self):
        self.assertEqual(
            "Don\\'t \\\"quote\\\" &lt;b&gt; &amp; \\@you \\?x", s.escape_android("Don't \"quote\" <b> & @you ?x")
        )
        self.assertEqual("\\@start", s.escape_android("@start"))
        self.assertEqual("\\?start", s.escape_android("?start"))
        self.assertEqual("a\\\\b", s.escape_android("a\\b"))
        self.assertEqual("one\\ntwo\\tthree", s.escape_android("one\ntwo\tthree"))

    def test_keeps_edge_and_doubled_spaces_by_quoting(self):
        self.assertEqual('" a month"', s.escape_android(" a month"))
        self.assertEqual('"Ask: "', s.escape_android("Ask: "))
        self.assertEqual('"a  •  b"', s.escape_android("a  •  b"))
        self.assertEqual("a b", s.escape_android("a b"))

    def test_keeps_a_space_that_is_not_the_plain_one(self):
        self.assertEqual("1\\u00A0000\\u202F€", s.escape_android("1\u00a0000\u202f€"))


class ImportTestCase(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.folder = Path(folder.name)
        self.out = self.folder / "res"
        self.map = self.folder / "key-map.json"
        self.catalog = self.folder / "Localizable.xcstrings"
        self.overrides = {"allow": [], "overrides": {}}
        self.keep_stale = []
        self.overrides_text = None

    def run_import(self, strings, *extra, commit="abc1234"):
        self.catalog.write_text(json.dumps({"sourceLanguage": "en", "strings": strings}), encoding="utf-8")
        overrides = self.folder / "overrides.json"
        overrides.write_text(self.overrides_text or json.dumps(self.overrides), encoding="utf-8")
        keep_stale = self.folder / "keep-stale.json"
        keep_stale.write_text(json.dumps(self.keep_stale), encoding="utf-8")
        arguments = ["--xcstrings", str(self.catalog), "--out", str(self.out), "--map", str(self.map), *extra]
        if commit:
            arguments += ["--commit", commit]
        self.stdout, self.stderr = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(self.stdout), contextlib.redirect_stderr(self.stderr):
            return s.main(arguments, overrides=overrides, keep_stale=keep_stale)

    def ok(self, strings, *extra, **keywords):
        self.assertEqual(0, self.run_import(strings, *extra, **keywords), self.stderr.getvalue())

    def fails(self, strings, message):
        self.assertEqual(1, self.run_import(strings))
        self.assertIn(message, self.stderr.getvalue())
        self.assertFalse(self.out.exists(), "a failed import writes nothing")
        self.assertFalse(self.map.exists(), "a failed import writes nothing")

    def file(self, folder="values"):
        return (self.out / folder / "strings.xml").read_text(encoding="utf-8")

    def resources(self, folder="values"):
        root = ET.fromstring(self.file(folder))
        return {
            child.get("name"): child.text if child.tag == "string" else {i.get("quantity"): i.text for i in child}
            for child in root
        }

    def names(self):
        return json.loads(self.map.read_text(encoding="utf-8"))

    def snapshot(self):
        return [
            self.file(),
            self.file("values-pt-rPT"),
            self.map.read_bytes(),
            (self.folder / "generated.sha256").read_bytes(),
        ]

class ImportTest(ImportTestCase):
    def test_writes_both_languages(self):
        self.ok(FOUR_KEYS)
        self.assertEqual(["arg_of_arg", "good_evening", "under_review", "untranslated"], list(self.resources()))
        self.assertEqual("%1$s of %2$s", self.resources()["arg_of_arg"])
        self.assertEqual(
            {"arg_of_arg": "%1$s de %2$s", "good_evening": "Boa noite"}, self.resources("values-pt-rPT")
        )
        self.assertIn("Generated. Do not edit.", self.file())
        self.assertIn("abc1234", self.file("values-pt-rPT"))
        self.assertIn("needs_review: 1", self.stdout.getvalue())
        self.assertIn("Under review", self.stdout.getvalue())
        self.assertIn("Portuguese missing: 2", self.stdout.getvalue())

    def test_running_twice_changes_nothing(self):
        self.ok(FOUR_KEYS)
        first = self.snapshot()
        self.ok(FOUR_KEYS)
        self.assertEqual(first, self.snapshot())

    def test_a_name_never_changes(self):
        self.ok({"Shares": entry()})
        self.ok({"%@ Shares": entry(), "SHARES": entry(), "Shares": entry(en="Stock held")})
        self.assertEqual("shares", self.names()["Shares"])
        self.assertEqual("shares_" + sha("SHARES"), self.names()["SHARES"])

    def test_a_name_stays_reserved_after_its_key_is_gone(self):
        self.ok({"Shares": entry()})
        self.ok({"shares!": entry()})
        self.assertEqual({"Shares": "shares", "shares!": "shares_" + sha("shares!")}, self.names())
        self.ok({"Shares": entry(), "shares!": entry()})
        self.assertEqual("shares", self.names()["Shares"])

    def test_refuses_a_map_with_one_name_twice(self):
        self.map.write_text(json.dumps({"a": "x", "b": "x"}), encoding="utf-8")
        self.assertEqual(1, self.run_import({"a": entry()}))
        self.assertIn("x", self.stderr.getvalue())

    def test_a_new_key_does_not_take_a_library_name(self):
        self.ok({"Selected": entry()})
        self.assertEqual({"Selected": "selected_" + sha("Selected")}, self.names())

    def test_leaves_out_stale_keys_except_those_listed(self):
        self.keep_stale = ["Still used"]
        self.ok({"Still used": entry(stale=True), "Old": entry(stale=True), "New one": entry()})
        self.assertEqual(["new_one", "still_used"], list(self.resources()))
        self.assertIn("stale: 1", self.stdout.getvalue())

    def test_refuses_a_listed_key_that_is_gone(self):
        self.keep_stale = ["Gone"]
        self.fails({"Here": entry()}, "Gone")

    def test_leaves_out_what_has_no_letters(self):
        self.ok({key: entry() for key in ("%@ · %@", "8%", "—", " ", "", "%lld%%", "%+.1f%%", "A")})
        self.assertEqual(["a"], list(self.resources()))
        self.assertIn("no letters: 7", self.stdout.getvalue())

    def test_marks_a_percent_that_is_not_a_format(self):
        self.ok({"Total 100%": entry(), "%@%% used": entry(), "Rate (%%)": entry()})
        self.assertIn('<string name="total_100_percent" formatted="false">Total 100%</string>', self.file())
        self.assertIn('<string name="arg_percent_used">%1$s%% used</string>', self.file())
        self.assertIn('<string name="rate_percent" formatted="false">Rate (%)</string>', self.file())

    def test_writes_plurals_with_a_portuguese_many(self):
        self.ok({"%lld pages": plural({"one": "%lld page", "other": "%lld pages"}, {"one": "%lld página", "other": "%lld páginas"})})
        self.assertEqual({"one": "%1$d page", "other": "%1$d pages"}, self.resources()["arg_pages"])
        self.assertEqual(
            {"one": "%1$d página", "many": "%1$d páginas", "other": "%1$d páginas"},
            self.resources("values-pt-rPT")["arg_pages"],
        )
        self.assertIn('<plurals name="arg_pages">', self.file())

    def test_refuses_specifiers_that_differ_between_languages(self):
        self.fails({"%@ left": entry(pt="%lld restantes")}, "%@ left")
        self.fails({"%@ right": entry(pt="restantes")}, "%@ right")

    def test_refuses_a_shape_it_does_not_know(self):
        self.fails({"On a device": {"localizations": {"en": {"variations": {"device": {}}}}}}, "On a device")

    def test_names_the_key_with_an_unknown_specifier(self):
        self.fails({"%d days": entry()}, "%d days")

    def test_refuses_markup_without_an_override(self):
        for text in ("**Log in**", "[mail](mailto:a@b.c)", "^[%lld pilot](inflect: true)"):
            self.fails({text: entry()}, "markup")
        self.fails({"Plain": entry(pt="**Negrito**")}, "markup")

    def test_refuses_apple_wording_without_an_override(self):
        for word in ("Face ID", "Touch ID", "App Store", "iPhone", "iPad", "iCloud", "TestFlight", "iOS", "Siri", "StoreKit"):
            self.fails({f"Use {word} here": entry()}, "Apple wording")
        self.fails({"Biometrics": entry(pt="Use o Face ID")}, "Apple wording")

    def test_allows_apple_wording_on_the_list(self):
        self.overrides["allow"] = ["Made on iOS"]
        self.ok({"Made on iOS": entry()})

    def test_an_override_replaces_both_languages(self):
        self.overrides["overrides"] = {
            "Face ID": {"en": "Fingerprint or face", "pt-PT": "Impressão digital ou rosto"},
            "Following ^[%lld pilot](inflect: true)": {
                "en": {"one": "Following %lld pilot", "other": "Following %lld pilots"},
                "pt-PT": {"one": "A seguir %lld piloto", "other": "A seguir %lld pilotos"},
            },
        }
        self.ok({"Face ID": entry(pt="Face ID"), "Following ^[%lld pilot](inflect: true)": entry()})
        self.assertEqual("Fingerprint or face", self.resources()["face_id"])
        self.assertEqual("Impressão digital ou rosto", self.resources("values-pt-rPT")["face_id"])
        self.assertEqual("Following %1$d pilots", self.resources()["following_arg_pilot"]["other"])
        self.assertEqual("A seguir %1$d pilotos", self.resources("values-pt-rPT")["following_arg_pilot"]["many"])

    def test_refuses_an_override_or_allowance_for_a_key_that_is_gone(self):
        self.overrides["overrides"] = {"Gone": {"en": "a", "pt-PT": "b"}}
        self.fails({"Here": entry()}, "Gone")
        self.overrides = {"allow": ["Left"], "overrides": {}}
        self.fails({"Here": entry(), "Left": entry(stale=True)}, "Left")

    def test_refuses_an_override_with_other_arguments_or_forbidden_text(self):
        self.overrides["overrides"] = {"%@ on iPhone": {"en": "On a phone", "pt-PT": "%@ no telemóvel"}}
        self.fails({"%@ on iPhone": entry()}, "%@ on iPhone")
        self.overrides["overrides"] = {"Rate": {"en": "Rate on the App Store", "pt-PT": "Avaliar"}}
        self.fails({"Rate": entry()}, "Apple wording")
        self.overrides["overrides"] = {"Rate": {"en": "Rate"}}
        self.fails({"Rate": entry()}, "pt-PT")

    def test_lists_the_floats(self):
        self.ok({"%+.1f%% YoY": entry(), "$%.2f - $%.2f": entry()})
        self.assertIn("floats: 2", self.stdout.getvalue())
        self.assertIn("'%+.1f%% YoY'\n", self.stdout.getvalue())
        self.assertIn("'$%.2f - $%.2f' (left out)", self.stdout.getvalue())

    def test_check_notices_a_change_and_writes_nothing(self):
        self.ok(FOUR_KEYS)
        first = self.snapshot()
        self.ok(FOUR_KEYS, "--check", commit=None)
        changed = {**FOUR_KEYS, "Another": entry()}
        self.assertEqual(1, self.run_import(changed, "--check", commit=None))
        self.assertIn("strings.xml", self.stderr.getvalue())
        self.assertEqual(first, self.snapshot())

    def check_without_a_catalog(self):
        self.stdout, self.stderr = io.StringIO(), io.StringIO()
        with contextlib.redirect_stdout(self.stdout), contextlib.redirect_stderr(self.stderr):
            return s.main(
                ["--check", "--out", str(self.out), "--map", str(self.map)],
                overrides=self.folder / "overrides.json",
                keep_stale=self.folder / "keep-stale.json",
            )

    def test_check_without_a_catalog_notices_an_edit_by_hand(self):
        self.ok(FOUR_KEYS)
        self.assertEqual(0, self.check_without_a_catalog(), self.stderr.getvalue())
        for path in (
            self.out / "values/strings.xml",
            self.out / "values-pt-rPT/strings.xml",
            self.map,
            self.folder / "overrides.json",
            self.folder / "keep-stale.json",
        ):
            before = path.read_bytes()
            path.write_bytes(before + b" ")
            self.assertEqual(1, self.check_without_a_catalog(), path)
            self.assertIn(path.name, self.stderr.getvalue())
            path.unlink()
            self.assertEqual(1, self.check_without_a_catalog(), path)
            path.write_bytes(before)
        self.assertEqual(0, self.check_without_a_catalog())

    def test_check_without_a_catalog_needs_the_hashes(self):
        self.ok(FOUR_KEYS)
        (self.folder / "generated.sha256").unlink()
        self.assertEqual(1, self.check_without_a_catalog())
        self.assertIn("generated.sha256", self.stderr.getvalue())
        self.assertEqual(1, self.run_import(FOUR_KEYS, "--check"))
        self.assertIn("generated.sha256", self.stderr.getvalue())

    def test_writing_needs_the_catalog(self):
        with self.assertRaises(SystemExit), contextlib.redirect_stderr(io.StringIO()) as stderr:
            s.main(["--commit", "abc1234"])
        self.assertIn("--xcstrings", stderr.getvalue())

    def test_writing_needs_the_commit(self):
        self.assertEqual(2, self.run_import(FOUR_KEYS, commit=None))
        self.assertIn("--commit", self.stderr.getvalue())


POSITIONS = "%lld position%@ ready"
TRIAL = "Trial ends in %lld day%@."


def forms(one, other):
    return {"one": one, "other": other}


class DroppedArgumentTest(ImportTestCase):
    """An override leaves out an argument that only English can use, the plural "s" for one."""

    CATALOG = {
        POSITIONS: entry(en="%1$lld position%2$@ ready", pt="%lld posição anterior %@ pronto"),
        TRIAL: entry(en="Trial ends in %1$lld day%2$@."),
    }

    def override(self, drops=(2,), en=None, pt=None):
        result = {
            "en": en or forms("%lld position ready", "%lld positions ready"),
            "pt-PT": pt or forms("%lld posição pronta", "%lld posições prontas"),
        }
        if drops is not None:
            result["drops"] = list(drops)
        return result

    def use(self, **keywords):
        self.overrides["overrides"] = {POSITIONS: self.override(**keywords)}

    def test_a_declared_drop_makes_a_plural_without_the_suffix(self):
        self.overrides["overrides"] = {
            POSITIONS: self.override(),
            TRIAL: self.override(
                en=forms("Trial ends in %lld day.", "Trial ends in %lld days."),
                pt=forms("O período experimental termina em %lld dia.", "O período experimental termina em %lld dias."),
            ),
        }
        self.ok(self.CATALOG)
        self.assertEqual(
            {"one": "%1$d position ready", "other": "%1$d positions ready"}, self.resources()["arg_position_arg_ready"]
        )
        self.assertEqual(
            "Trial ends in %1$d days.", self.resources()["trial_ends_in_arg_day_arg"]["other"]
        )
        self.assertEqual(
            "%1$d posições prontas", self.resources("values-pt-rPT")["arg_position_arg_ready"]["many"]
        )

    def test_refuses_a_difference_that_is_not_declared(self):
        self.use(drops=None)
        self.fails(self.CATALOG, "specifiers differ")

    def test_refuses_a_drop_that_a_text_still_uses(self):
        for keywords in (
            {"en": forms("%lld position%@ ready", "%lld positions ready")},
            {"pt": forms("%lld posição pronta", "%lld posições %@ prontas")},
        ):
            self.use(**keywords)
            self.fails(self.CATALOG, "drops argument 2 and still uses it")

    def test_refuses_to_drop_what_the_key_does_not_have(self):
        for drops in ([3], [0], ["2"], [True]):
            self.use(drops=drops)
            self.fails(self.CATALOG, "drops")
        self.overrides["overrides"] = {POSITIONS: {**self.override(), "drops": 2}}
        self.fails(self.CATALOG, "drops")

    def test_still_checks_what_remains_in_every_language_and_quantity(self):
        self.use(pt=forms("%lld posição pronta", "posições prontas"))
        self.fails(self.CATALOG, "specifiers differ")
        self.use(en=forms("%@ position ready", "%lld positions ready"))
        self.fails(self.CATALOG, "specifiers differ")

    def test_what_stays_is_renumbered_when_a_dropped_argument_is_not_the_last(self):
        """Android and lint want no gap, so a caller passes only what is left, in the key's order.

        The override names arguments by the key's numbers.
        """
        key = "%@ of %@ in %@"
        self.overrides["overrides"] = {key: {"en": "%1$@, %3$@", "pt-PT": "%3$@, %1$@", "drops": [2]}}
        self.ok({key: entry()})
        self.assertEqual("%1$s, %2$s", self.resources()["arg_of_arg_in_arg"])
        self.assertEqual("%2$s, %1$s", self.resources("values-pt-rPT")["arg_of_arg_in_arg"])
        self.overrides["overrides"][key]["en"] = "%@, %@"
        self.assertEqual(1, self.run_import({key: entry()}))
        self.assertIn("drops argument 2 and still uses it", self.stderr.getvalue())

    def test_a_string_that_drops_every_argument_is_not_formatted(self):
        key = "Pro access continues%@."
        self.overrides["overrides"] = {key: {"en": "100% access continues.", "pt-PT": "Acesso a 100%.", "drops": [1]}}
        self.ok({key: entry()})
        self.assertIn('formatted="false">100% access continues.<', self.file())


class OverrideShapeTest(ImportTestCase):
    KEY = "Following ^[%lld pilot](inflect: true)"

    def use(self, en, pt):
        self.overrides["overrides"] = {self.KEY: {"en": en, "pt-PT": pt}}

    def test_a_plural_needs_other_in_both_languages(self):
        good = forms("%lld a", "%lld b")
        for en, pt in (({"one": "%lld a"}, good), (good, {"one": "%lld a"}), ({}, {})):
            self.use(en, pt)
            self.fails({self.KEY: entry()}, "other")
            self.assertIn(self.KEY, self.stderr.getvalue())

    def test_a_plural_has_only_the_quantities_android_knows(self):
        good = forms("%lld a", "%lld b")
        bad = {**good, "mny": "%lld c"}
        for en, pt in ((bad, good), (good, bad)):
            self.use(en, pt)
            self.fails({self.KEY: entry()}, "mny")
            self.assertIn(self.KEY, self.stderr.getvalue())

    def test_a_text_is_a_text_that_says_something(self):
        # A key without arguments: nothing else would refuse an empty text.
        for value in ("", 3, None, ["a"], forms("a", ""), forms("a", 3)):
            self.overrides["overrides"] = {"Here": {"en": value, "pt-PT": value}}
            self.fails({"Here": entry()}, "none empty")

    def test_refuses_a_field_it_does_not_know(self):
        self.overrides["overrides"] = {"Here": {"en": "a", "pt-PT": "b", "drop": [1]}}
        self.fails({"Here": entry()}, "drop")

    def test_refuses_a_key_that_is_plural_in_one_language_only(self):
        def units(language, value):
            return {"localizations": {language: value}}

        plural_forms = plural({"one": "%lld page", "other": "%lld pages"}, {"one": "%lld", "other": "%lld"})
        english = plural_forms["localizations"]["en"]
        portuguese = plural_forms["localizations"]["pt-PT"]
        for catalog_entry in (
            units("pt-PT", portuguese),
            {"localizations": {"en": english, "pt-PT": unit("%lld páginas")}},
            {"localizations": {"en": unit("%lld pages"), "pt-PT": portuguese}},
        ):
            self.fails({"%lld pages": catalog_entry}, "plural")

    def test_an_empty_portuguese_text_is_a_missing_one(self):
        self.ok({"Empty": entry(pt=""), "%lld pages": plural(forms("%lld page", "%lld pages"), forms("", "%lld p"))})
        self.assertEqual({}, self.resources("values-pt-rPT"))
        self.assertIn("Portuguese missing: 2", self.stdout.getvalue())
        self.assertIn("(2 of the catalog's live keys", self.stdout.getvalue())


class AppleWordingTest(ImportTestCase):
    def test_catches_the_words_in_any_case(self):
        for text in (
            "Use face id",
            "Open on IOS",
            "Your iPhones",
            "Runs on iPadOS",
            "Pay with Apple Pay",
            "Add to Apple Wallet",
            "Send by airdrop",
            "Save it in the Files app",
            "iCloud+ only",
            "Needs iOS18",
            "Made for iPhone16",
            "Two Face IDs",
        ):
            self.fails({text: entry()}, "Apple wording")

    def test_leaves_words_that_only_contain_them(self):
        self.ok({
            "Curiosity": entry(pt="Curiosidade"),
            "Syria": entry(pt="Síria, ou Siria"),
            "Your files appear here": entry(),
            "BIOS settings": entry(),
            "Sirius": entry(),
        })


class MapTest(ImportTestCase):
    def refuses_map(self, text, *messages):
        self.map.write_text(text, encoding="utf-8")
        self.assertEqual(1, self.run_import({"a": entry(), "b": entry()}))
        for message in messages:
            self.assertIn(message, self.stderr.getvalue())
        self.assertFalse(self.out.exists())
        self.assertEqual(text, self.map.read_text(encoding="utf-8"))

    def test_refuses_a_name_android_cannot_take(self):
        for name in ("With Space", "1st", "Upper", "class", "", "x" * 61, "a-b"):
            self.refuses_map(json.dumps({"a": name}), "key-map.json", "'a'")
        self.refuses_map(json.dumps({"a": 3}), "key-map.json", "'a'")
        self.refuses_map(json.dumps(["a"]), "key-map.json")

    def test_names_the_key_whose_name_is_now_reserved(self):
        for name in ("selected", "app_name", "ds_up"):
            self.refuses_map(json.dumps({"Gone key": name}), "Gone key", "reserved")

    def test_refuses_the_same_key_twice(self):
        self.refuses_map('{"a": "a", "a": "b"}', "twice", "'a'")

    def test_refuses_the_same_name_twice(self):
        self.refuses_map(json.dumps({"a": "x", "b": "x"}), "x", "two keys")

    def test_says_which_file_is_damaged(self):
        self.refuses_map('{"a": "a",', "key-map.json")

    def test_refuses_an_override_written_twice(self):
        self.overrides_text = '{"allow": [], "overrides": {"a": {}, "a": {}}}'
        self.fails({"a": entry()}, "overrides.json")

    def test_does_not_start_a_new_map_over_existing_files(self):
        self.ok({"Shares": entry()})
        self.map.unlink()
        before = self.file()
        self.assertEqual(1, self.run_import({"SHARES": entry()}))
        self.assertIn("--new-map", self.stderr.getvalue())
        self.assertFalse(self.map.exists())
        self.assertEqual(before, self.file())
        self.ok({"SHARES": entry()}, "--new-map")
        self.assertEqual({"SHARES": "shares"}, self.names())

    def test_refuses_a_map_that_lacks_a_name_the_files_have(self):
        """An emptied map, or entries lost in a merge, would let new keys take the names."""
        strings = {"Shares": entry(), "Cash": entry(), "%lld pages": plural(
            {"one": "%lld page", "other": "%lld pages"}, {"one": "%lld", "other": "%lld"}
        )}
        self.ok(strings)
        whole = self.names()
        before = self.file()
        for kept, missing in (({}, ["arg_pages", "cash", "shares"]), (["Shares", "Cash"], ["arg_pages"])):
            text = json.dumps({key: whole[key] for key in kept})
            self.map.write_text(text, encoding="utf-8")
            for extra in ((), ("--check",)):
                self.assertEqual(1, self.run_import(strings, *extra), self.stdout.getvalue())
                for name in missing:
                    self.assertIn(name, self.stderr.getvalue())
                self.assertIn("--new-map", self.stderr.getvalue())
                self.assertEqual(text, self.map.read_text(encoding="utf-8"))
                self.assertEqual(before, self.file())
        self.ok(strings, "--new-map")
        self.assertEqual(whole, self.names())

    def test_lists_the_names_no_longer_written(self):
        self.ok({"Kept": entry(), "Gone": entry()})
        self.assertIn("names no longer written: 0", self.stdout.getvalue())
        self.ok({"Kept": entry()})
        self.assertIn("names no longer written: 1", self.stdout.getvalue())
        self.assertIn("gone ('Gone')", self.stdout.getvalue())


if __name__ == "__main__":
    unittest.main()
