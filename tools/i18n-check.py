#!/usr/bin/env python3
"""Checks that every text of the Android UI (L("…")) has a German version in De.kt, with the same values."""
import re, sys, os
sys.path.insert(0, os.path.dirname(__file__))
from importlib import import_module
k = import_module('i18n-kotlin')
root = os.path.join(os.path.dirname(__file__), '..', 'src', 'app', 'spielraum', 'app')
keys = []
for f in ['MainActivity.kt', 'Ui.kt', 'Views.kt']:
    keys += k.keys(open(os.path.join(root, f)).read())
data = open(os.path.join(root, 'De.kt')).read().split('private val DATA = """', 1)[1].rsplit('"""', 1)[0]
def un(s): return re.sub(r'\\(.)', lambda m: {'n': '\n', 't': '\t'}.get(m.group(1), m.group(1)), s.replace("${'$'}", '$'))
de = {}
for line in data.split('\n'):
    if '\t' in line:
        a, b = line.split('\t', 1); de[un(a)] = un(b)
missing = [x for x in dict.fromkeys(keys) if x not in de]
bad = [x for x, v in de.items() if sorted(set(re.findall(r'\{(\d+)\}', x))) != sorted(set(re.findall(r'\{(\d+)(?::[^}]*)?\}', v)))]
for x in missing: print('no German text:', repr(x))
for x in bad: print('values differ:', repr(x), '->', repr(de[x]))
print(f'German texts: {len(set(keys))} used, {len(missing)} missing, {len(bad)} with other values')
sys.exit(1 if missing or bad else 0)
