"""Run with: python3 -m unittest discover tools/markers

The texts have the form of the real ones, of 2026-12-29: javap of JDK 21, R8 of AGP 9.5.2, dexdump of the SDK.
"""

import unittest

import check_markers as c

MARKERS = ["MfaCapable", "NoAuth"]
API = "org.norviq.core.data.auth.AuthApi"
BOTH = {"NoAuth", "MfaCapable"}
SOURCE = {"login": BOTH, "verifyMfa": BOTH, "logout": {"NoAuth"}}
IN_APP = {"NoAuth": "di1", "MfaCapable": "ci1"}


def request(method):
    return f"org.norviq.{method.capitalize()}Request"


def javap(source=None):
    lines = [f"public interface {API}", f"  this_class: #1             // {API.replace('.', '/')}", "{"]
    for method, markers in (source or SOURCE).items():
        lines += [
            f"  public abstract java.lang.Object {method}({request(method)}, kotlin.coroutines.Continuation"
            "<? super retrofit2.Response<org.norviq.Answer>>);",
            "    descriptor: (Lorg/norviq/Request;Lkotlin/coroutines/Continuation;)Ljava/lang/Object;",
            "    flags: (0x0401) ACC_PUBLIC, ACC_ABSTRACT",
            "    RuntimeVisibleAnnotations:",
            *(line for m in sorted(markers) for line in ("      0: #8()", f"        {c.PACKAGE}.{m}")),
            "      2: #9(#10=s#19)",
            "        retrofit2.http.POST(",
            f'          value="v1/{method}"',
            "        )",
            "    RuntimeVisibleParameterAnnotations:",
            "      parameter 0:",
            "        0: #13()",
            "          retrofit2.http.Body",
            "",
        ]
    return "\n".join([*lines, "}"])


def full(method):
    return f"java.lang.Object {method}({request(method)},kotlin.coroutines.Continuation)"


def mapping(live):
    """`live` is {method: its name in the app}."""
    lines = [f"{c.PACKAGE}.{marker} -> {name}:" for marker, name in IN_APP.items()]
    if live:
        lines += [f"{API} -> be:", '# {"id":"sourceFile","fileName":"AuthApi.kt"}']
        for method, name in live.items():
            lines += [f"    {full(method)} -> {name}", '      # {"id":"com.android.tools.r8.residualsignature"}']
    return "\n".join(lines)


def usage(live):
    if not live:
        return f"{API}\norg.norviq.Other"
    methods = [f"    public abstract {full(method)}" for method in SOURCE if method not in live]
    return "\n".join([f"{API}:", *methods, "org.norviq.Other"])


def dump(*methods):
    """`methods` are (name in the app, its markers)."""
    lines = []
    for name in IN_APP.values():
        lines += ["Class #1            -", f"  Class descriptor  : 'L{name};'"]
    lines += ["Class #2 annotations:"]
    for name, markers in methods:
        lines += [f"Annotations on method #16 '{name}'"]
        lines += ['  VISIBILITY_SYSTEM Ldalvik/annotation/Signature; value={ "()V" }']
        lines += [f"  VISIBILITY_RUNTIME L{IN_APP[m]};" for m in sorted(markers)]
        lines += ['  VISIBILITY_RUNTIME Lretrofit2/http/POST; value="v1/x"']
        lines += [f"Annotations on method #16 '{name}' parameters", "#0", "  VISIBILITY_RUNTIME Lo7;"]
    return "\n".join([*lines, "", "Class #2            -", "  Class descriptor  : 'Lbe;'"])


class CheckMarkersTest(unittest.TestCase):
    uses = {"MfaCapable": 2, "NoAuth": 3}

    def check(self, live, *methods, **changed):
        texts = {"javap": javap(), "mapping": mapping(live), "usage": usage(live), "dump": dump(*methods)}
        return c.check(MARKERS, self.uses, **{**texts, **changed})

    def test_names_what_nothing_calls_yet(self):
        says, wrong = self.check({})
        self.assertEqual([], wrong)
        self.assertEqual(
            [
                "@MfaCapable: 2 not called yet: AuthApi.login, AuthApi.verifyMfa.",
                "@NoAuth: 3 not called yet: AuthApi.login, AuthApi.logout, AuthApi.verifyMfa.",
            ],
            says,
        )

    def test_an_app_without_api_methods_passes(self):
        self.uses = {"MfaCapable": 0, "NoAuth": 0}
        says, wrong = self.check({}, javap="", usage="org.norviq.Other")
        self.assertEqual([], wrong)
        self.assertEqual([f"@{marker} is there. No method carries it yet." for marker in MARKERS], says)

    def test_a_method_that_is_called_has_its_markers(self):
        says, wrong = self.check({"login": "a"}, ("a", BOTH))
        self.assertEqual([], wrong)
        self.assertIn("@MfaCapable is there, and on a method: AuthApi.login.", says)
        self.assertIn("@MfaCapable: 1 not called yet: AuthApi.verifyMfa.", says)

    def test_a_marker_that_no_called_method_has_is_not_missed(self):
        says, wrong = self.check({"logout": "a"}, ("a", {"NoAuth"}))
        self.assertEqual([], wrong)
        self.assertIn("@NoAuth is there, and on a method: AuthApi.logout.", says)
        self.assertIn("@MfaCapable: 2 not called yet: AuthApi.login, AuthApi.verifyMfa.", says)

    def test_a_called_method_without_its_marker_fails(self):
        _, wrong = self.check({"login": "a"}, ("a", {"NoAuth"}))
        self.assertEqual(["AuthApi.login: is in the app without @MfaCapable."], wrong)

    def test_another_method_with_the_marker_does_not_help(self):
        live = {"login": "a", "verifyMfa": "b"}
        says, wrong = self.check(live, ("a", BOTH), ("b", {"NoAuth"}))
        self.assertEqual(["AuthApi.verifyMfa: is in the app without @MfaCapable."], wrong)
        self.assertIn("@MfaCapable is there, and on a method: AuthApi.login.", says)

    def test_two_methods_can_have_one_name_in_the_app(self):
        live = {"login": "a", "logout": "a"}
        self.assertEqual([], self.check(live, ("a", BOTH), ("a", {"NoAuth"}))[1])
        self.assertEqual(
            ["AuthApi.login: is in the app without @MfaCapable."],
            self.check(live, ("a", {"NoAuth"}), ("a", {"NoAuth"}))[1],
        )
        self.assertTrue(self.check(live, ("a", {"MfaCapable"}), ("a", {"NoAuth"}))[1])
        live["verifyMfa"] = "a"
        mixed = [("a", {"NoAuth"}), ("a", {"NoAuth"}), ("a", BOTH), ("a", {"MfaCapable"})]
        self.assertEqual(
            ["AuthApi.login, AuthApi.verifyMfa, AuthApi.logout: cannot tell which has which marker."],
            self.check(live, *mixed)[1],
        )

    def test_what_cannot_be_decided_fails(self):
        login = ("a", BOTH)
        for name, changed in {
            "nothing compiled": {"javap": ""},
            "no list of what was kept": {"mapping": ""},
            "no list of what was removed": {"usage": ""},
            "in both lists": {"usage": usage({}) + f"\n{API}:\n    public abstract {full('login')}"},
            "a class that is kept and gone": {"usage": usage({})},
            "in neither list": {"usage": usage(SOURCE)},
            "kept, and not in the app": {"dump": dump()},
            "no app": {"dump": ""},
        }.items():
            with self.subTest(name):
                self.assertTrue(self.check({"login": "a"}, login, **changed)[1])

    def test_a_marker_that_is_gone_fails(self):
        self.assertEqual(
            ["@NoAuth is gone. See core/network/consumer-rules.pro."],
            self.check({}, dump=dump().replace("'Ldi1;'", "'Lxx;'"))[1],
        )

    def test_a_marker_that_is_gone_is_not_said_to_be_there(self):
        gone = dump(("a", BOTH)).replace("'Ldi1;'", "'Lxx;'")
        says, wrong = self.check({"login": "a"}, dump=gone)
        self.assertEqual(["@NoAuth is gone. See core/network/consumer-rules.pro."], wrong)
        self.assertEqual([], [line for line in says if line.startswith("@NoAuth is there")])

        self.uses = {"MfaCapable": 0, "NoAuth": 0}
        gone = dump().replace("'Ldi1;'", "'Lxx;'")
        says, wrong = self.check({}, javap="", usage="org.norviq.Other", dump=gone)
        self.assertEqual(["@NoAuth is gone. See core/network/consumer-rules.pro."], wrong)
        self.assertEqual(["@MfaCapable is there. No method carries it yet."], says)

    def test_a_method_that_the_lists_call_removed_and_the_app_still_has_fails(self):
        # The whole interface, with one of the two markers of a sign-in lost.
        self.assertEqual(
            ["be.a: is in the app with @NoAuth, and R8 has not listed it as kept."],
            self.check({}, ("a", {"NoAuth"}))[1],
        )
        # One method of it.
        self.assertEqual(
            ["be.b: is in the app with @MfaCapable, @NoAuth, and R8 has not listed it as kept."],
            self.check({"login": "a"}, ("a", BOTH), ("b", BOTH))[1],
        )

    def test_a_use_in_the_source_that_was_not_compiled_fails(self):
        self.uses = {"MfaCapable": 3, "NoAuth": 3}
        self.assertEqual(
            ["@MfaCapable: 3 lines use it, and only 2 compiled methods have it."], self.check({})[1]
        )

    def test_counts_every_way_to_write_an_annotation(self):
        for line in (
            "    @NoAuth",
            "@NoAuth suspend fun login()",
            "@[NoAuth MfaCapable]",
            "@org.norviq.core.network.NoAuth",
            "import org.norviq.core.network.NoAuth as Open",
            "typealias Open = NoAuth",
            "/** Without a session. */ @NoAuth",
        ):
            self.assertTrue(c.is_use(line, "NoAuth"), line)

    def test_leaves_out_what_is_no_use(self):
        for line in (
            "import org.norviq.core.network.NoAuth",
            "annotation class NoAuth",
            "if (request.isMarked<NoAuth>()) return",
            "// @NoAuth",
            " * With @NoAuth",
            "/** With @NoAuth */",
        ):
            self.assertFalse(c.is_use(line, "NoAuth"), line)


if __name__ == "__main__":
    unittest.main()
