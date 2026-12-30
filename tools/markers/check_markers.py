#!/usr/bin/env python3
"""Checks that every API method in the beta and release app still has its markers. Run by scripts/check-markers.sh.

Which method has which marker comes from the classes that R8 was given, so it does not matter how the annotation is
written. What became of the method comes from R8's own lists: mapping.txt has what it kept, usage.txt what it removed.

- A method that was kept needs each of its markers in the app, where Retrofit can read it at run time.
- One that was removed cannot be called without its marker. It is passed over, and named.
- One that is in both lists or in neither is an error, for then nobody knows.
- A method in the app that has a marker, and that R8 did not list as kept, is an error too: the lists are wrong then.

The marker itself has to be in the app in any case, which the rules in core/network/consumer-rules.pro see to.
"""

import os
import re
import subprocess
import sys
import tempfile
import zipfile
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
PACKAGE = "org.norviq.core.network"
DEFINITIONS = "core/network/src/main/kotlin/org/norviq/core/network/CallMarkers.kt"


def signature(line):
    """`type name(types)`, without modifiers, or None if the line has no method."""
    found = re.search(r"(\S+) ([^\s(]+)\(([^)]*)\)", line)
    return found and f"{found[1]} {found[2]}({found[3].replace(', ', ',').replace('...', '[]')})"


def compiled_methods(javap):
    """{class: {signature: its markers}} from `javap -v -p`."""
    classes, methods, method, section = {}, {}, None, None
    for line in javap.splitlines():
        if found := re.match(r'  this_class: #\d+ +// "?([^\s"]+)', line):
            methods = classes.setdefault(found[1].replace("/", "."), {})
        elif re.match(r"  \S.*\)( throws .*)?;$", line):
            # The type arguments, from the inside out: R8 writes none.
            while (plain := re.sub(r"<[^<>]*>", "", line)) != line:
                line = plain
            method, section = signature(line), None
            methods[method] = set()
        elif re.match(r"    \S", line):
            section = line.strip()
        elif section == "RuntimeVisibleAnnotations:" and method:
            if found := re.match(rf" {{8}}{re.escape(PACKAGE)}\.(\w+)", line):
                methods[method].add(found[1])
    return classes


def kept(mapping):
    """{class: (its name in the app, {signature: name in the app})} from mapping.txt."""
    classes, methods = {}, {}
    for line in mapping.splitlines():
        if found := re.match(r"(\S+) -> (\S+):$", line):
            methods = {}
            classes[found[1]] = (found[2], methods)
        elif found := re.match(r"    (?:\d+:\d+:)?(\S+ [^\s(]+\([^)]*\))\S* -> (\S+)$", line):
            methods[found[1]] = found[2]
    return classes


def removed(usage):
    """{class: signatures} from usage.txt, with None for a class that is gone as a whole."""
    classes, name = {}, None
    for line in usage.splitlines():
        if line.startswith(" "):
            classes[name].add(signature(line))
        elif line:
            name = line.removesuffix(":")
            classes[name] = set() if line.endswith(":") else None
    return classes


def app_methods(dump, marker_names):
    """{class in the app: Counter of (method, its markers)} from `dexdump -a`, for the methods that have any.

    marker_names is {name in the app: marker}. dexdump prints the annotations of a class before its name.
    """
    classes, found, method = {}, [], None
    for line in dump.splitlines():
        if re.match(r"Class #\d+ annotations", line):
            found, method = [], None
        elif line.startswith("Annotations on "):
            name = re.match(r"Annotations on method #\d+ '(.*)'$", line)
            method = name and (name[1], set())
            if method:
                found.append(method)
        elif annotation := re.match(r"  VISIBILITY_RUNTIME L([^;]+);", line):
            if method and (marker := marker_names.get(annotation[1].replace("/", "."))):
                method[1].add(marker)
        elif descriptor := re.match(r"  Class descriptor  : 'L(.*);'", line):
            classes[descriptor[1].replace("/", ".")] = Counter((n, frozenset(m)) for n, m in found if m)
            found, method = [], None
    return classes


def check(markers, uses, javap, mapping, usage, dump):
    """(what to say, what is wrong) for one build. `uses` counts the lines of the source that use each marker."""
    says, wrong = [], []
    compiled, mapped, gone = compiled_methods(javap), kept(mapping), removed(usage)
    names = {mapped[f"{PACKAGE}.{marker}"][0]: marker for marker in markers if f"{PACKAGE}.{marker}" in mapped}
    app = app_methods(dump, names)
    missing = {marker for marker in markers if not any(names[name] == marker for name in names if name in app)}
    for marker in markers:
        if marker in missing:
            wrong.append(f"@{marker} is gone. See core/network/consumer-rules.pro.")

    live, uncalled = {m: [] for m in markers}, {m: [] for m in markers}
    known = set()
    for owner, methods in compiled.items():
        short = owner.rsplit(".", 1)[-1]
        expected = {}
        for method, marked in methods.items():
            label = f"{short}.{signature(method).split(' ')[1].split('(')[0]}"
            in_app = owner in mapped and mapped[owner][1].get(method)
            if in_app:
                known.add((mapped[owner][0], in_app))
            is_gone = owner in gone and (gone[owner] is None or method in gone[owner])
            is_in_both = is_gone and (in_app or (owner in mapped and gone[owner] is None))
            if marked and (is_in_both or not (in_app or is_gone)):
                where = "in both" if is_in_both else "in neither"
                wrong.append(f"{label}: R8 has it {where} of its lists of what it kept and removed.")
            elif in_app:
                expected.setdefault(in_app, []).append((label, frozenset(marked)))
            else:
                for marker in marked:
                    uncalled[marker].append(label)

        # R8 can give two methods one name, and dexdump does not say which is which. So they are compared together, and
        # markers that two of them have swapped are not seen.
        found = app.get(mapped[owner][0], Counter()) if owner in mapped else Counter()
        for name, group in expected.items():
            in_app = Counter({marks: count for (n, marks), count in found.items() if n == name})
            lost = False
            for marker in sorted({marker for _, marks in group for marker in marks}):
                labels = [label for label, marks in group if marker in marks]
                if sum(count for marks, count in in_app.items() if marker in marks) == len(labels):
                    live[marker] += labels
                else:
                    lost = True
                    wrong.append(f"{', '.join(labels)}: is in the app without @{marker}.")
            if not lost and in_app != Counter(marks for _, marks in group if marks):
                wrong.append(f"{', '.join(label for label, _ in group)}: cannot tell which has which marker.")

    for owner, methods in app.items():
        for name, marks in methods:
            if (owner, name) not in known:
                found = ", ".join(f"@{marker}" for marker in sorted(marks))
                wrong.append(f"{owner}.{name}: is in the app with {found}, and R8 has not listed it as kept.")

    for marker in markers:
        count = sum(marker in marked for methods in compiled.values() for marked in methods.values())
        if count < uses[marker]:
            wrong.append(f"@{marker}: {uses[marker]} lines use it, and only {count} compiled methods have it.")
        if live[marker] and marker not in missing:
            says.append(f"@{marker} is there, and on a method: {', '.join(sorted(live[marker]))}.")
        if uncalled[marker]:
            says.append(f"@{marker}: {len(uncalled[marker])} not called yet: {', '.join(sorted(uncalled[marker]))}.")
        if not count and marker not in missing:
            says.append(f"@{marker} is there. No method carries it yet.")
    return says, wrong


def is_use(text, marker):
    """Whether a line with the name of a marker counts as a use. One too many fails, one missed would not."""
    text = re.sub(r"/\*+[^*]*\*/", "", text.strip())
    text = text.replace(f"annotation class {marker}", "").replace(f"isMarked<{marker}>", "")
    is_comment = text.startswith("//") or (text.startswith(("/*", "*")) and "*/" not in text)
    return marker in text and not is_comment and not re.fullmatch(r"import [\w.]+\s*", text)


def source_uses(marker):
    """The files that use a marker, once for each line."""
    # With submodule.recurse on, as ~/.gitconfig can have it, git refuses.
    git = ["git", "-c", "submodule.recurse=false", "grep", "-nwF", "--no-color", "--no-column", "--untracked"]
    found = subprocess.run([*git, "-e", marker, "--", "*/src/main/*.kt"], cwd=ROOT, capture_output=True, text=True)
    # 1 is "not found", and more is an error.
    if found.returncode > 1:
        sys.exit(f"Git could not search for @{marker}, so nobody knows what carries it.\n{found.stderr}")
    lines = [line.split(":", 2) for line in found.stdout.splitlines()]
    return [file for file, _, text in lines if is_use(text, marker)]


def marked_classes(build, markers, needed, scratch):
    """Unpacks the classes of a build that name a marker. Each module in `needed` must have been compiled."""
    descriptors = [f"L{PACKAGE.replace('.', '/')}/{marker};".encode() for marker in markers]
    files, modules = [], set()

    def add(module, content):
        modules.add(module)
        if any(descriptor in content for descriptor in descriptors):
            files.append(scratch / f"{len(files)}.class")
            files[-1].write_bytes(content)

    roots = [*ROOT.glob(f"**/build/intermediates/runtime_library_classes_jar/{build}")]
    roots += ROOT.glob(f"app/build/intermediates/classes/{build}/transform*")
    for root in roots:
        module = root.relative_to(ROOT).as_posix().split("/build/")[0]
        for path in root.rglob("*.class"):
            add(module, path.read_bytes())
        for path in root.rglob("*.jar"):
            with zipfile.ZipFile(path) as jar:
                for name in jar.namelist():
                    if name.endswith(".class"):
                        add(module, jar.read(name))
    if missing := needed - modules:
        sys.exit(f"{build}: no compiled classes of {', '.join(sorted(missing))}.")
    return files


def run(*command):
    return subprocess.run([*map(str, command)], check=True, capture_output=True, text=True, errors="replace").stdout


def main():
    # With whatever stands before it on the line, such as internal, but not in a comment.
    markers = re.findall(r"^[^/*\n]*annotation class (\w+)", (ROOT / DEFINITIONS).read_text(), re.MULTILINE)
    if not markers:
        sys.exit(f"No annotation class in {DEFINITIONS}")
    uses = {marker: source_uses(marker) for marker in markers}
    needed = {file.split("/src/")[0] for files in uses.values() for file in files}
    dexdump = max(Path(os.environ["ANDROID_HOME"]).glob("build-tools/*/dexdump"))
    failed = False
    for build in ("release", "beta"):
        outputs = ROOT / "app/build/outputs"
        with tempfile.TemporaryDirectory() as scratch:
            files = marked_classes(build, markers, needed, Path(scratch))
            with zipfile.ZipFile(outputs / f"apk/{build}/app-{build}-unsigned.apk") as apk:
                dexes = [apk.extract(n, scratch) for n in apk.namelist() if re.fullmatch(r"classes\d*\.dex", n)]
            says, wrong = check(
                markers,
                {marker: len(files) for marker, files in uses.items()},
                run("javap", "-v", "-p", *files) if files else "",
                (outputs / f"mapping/{build}/mapping.txt").read_text(),
                (outputs / f"mapping/{build}/usage.txt").read_text(),
                "".join(run(dexdump, "-a", dex) for dex in dexes),
            )
        for line in says:
            print(f"{build}: {line}", flush=True)
        for line in wrong:
            print(f"{build}: {line}", file=sys.stderr)
        failed = failed or bool(wrong)
    return int(failed)


if __name__ == "__main__":
    sys.exit(main())
