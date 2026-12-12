#!/usr/bin/env python3
"""Keeps shared/composeResources/files/i18n/<code>.json in step with the tr("...") / mark("...") texts in the code.

  scripts/i18n.py            check: fails if a language is missing a text, warns about leftovers
  scripts/i18n.py new fr     writes fr.json with every text (English as the value) ready to translate;
                             then add Language("fr", "Français") to Languages in shared/src/Lang.kt
  scripts/i18n.py todo th    prints the texts th.json still lacks, as JSON to paste in
"""
import json, re, sys, pathlib

root = pathlib.Path(__file__).resolve().parent.parent
i18n = root / "shared/composeResources/files/i18n"
call = re.compile(r'\b(?:tr|mark)\(\s*"((?:[^"\\]|\\.)*)"')
esc = {'"': '"', "\\": "\\", "'": "'", "$": "$", "n": "\n", "t": "\t"}


def unescape(s):
    return re.sub(r"\\(u[0-9a-fA-F]{4}|.)", lambda m: chr(int(m[1][1:], 16)) if len(m[1]) > 1 else esc.get(m[1], m[1]), s)


def keys():
    found = set()
    for f in root.rglob("*.kt"):
        if "build" in f.parts or ".git" in f.parts or "test" in f.parts[-2]:
            continue
        code = "\n".join(l for l in f.read_text().splitlines() if not l.lstrip().startswith(("//", "*", "/*")))
        found |= {unescape(m) for m in call.findall(code)}
    found.discard("")
    return found


def load(code):
    return json.loads((i18n / f"{code}.json").read_text())


def dump(d):
    return json.dumps(d, ensure_ascii=False, indent=2, sort_keys=True) + "\n"


ks = keys()
cmd = sys.argv[1] if len(sys.argv) > 1 else "check"
if cmd == "new":
    (i18n / f"{sys.argv[2]}.json").write_text(dump({k: k for k in ks}))
elif cmd == "todo":
    print(dump({k: k for k in sorted(ks - load(sys.argv[2]).keys())}))
else:
    bad = False
    for f in sorted(i18n.glob("*.json")):
        have = set(json.loads(f.read_text()))
        for k in sorted(ks - have):
            print(f"{f.name}: missing {k!r}"); bad = True
        for k in sorted(have - ks):
            print(f"{f.name}: unused {k!r} (warning)")
    sys.exit(1 if bad else 0)
