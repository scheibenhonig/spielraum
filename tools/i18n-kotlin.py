#!/usr/bin/env python3
"""Marks the user-facing texts of the Android UI files for translation: "… $x …" → L("… {0} …", x).
The English text stays the key (as in the web app). Usage: tools/i18n-kotlin.py wrap FILE… | keys FILE…"""
import re, sys, json

CSSWORDS = set()
SKIP_BEFORE = re.compile(r'(setSetting\(|settings\[|\.startsWith\(|\.endsWith\(|\.contains\(|removePrefix\(|substringBefore\(|substringAfter\(|Regex\(|getSharedPreferences\(|putString\(|getString\(|AppLog\.[a-z]+\(|AppLog\.timed\(|Log\.[a-z]\(|Typeface\.create\(|ofPattern\(|charset\(|Charset\.forName\(|forName\(|setType\(|type = |Intent\(|getSystemService\(|createChooser\(|== |!= |\bin setOf\(|\bin listOf\(|split\(|replace\(|joinToString\(|\bkey\(|PREFIX \+ |\.parse\(|query\(|execSQL\(|rawQuery\(|delete\(|update\(|put\(|ContentValues|setAction\(|EXTRA_|MediaStore|DIRECTORY_|format\(|\bL\()\s*$')

def natural(text, loose):
    s = re.sub(r'\{\d+\}', ' ', text).replace('\\n', ' ').strip()
    if not re.search(r'[A-Za-z]', s): return False
    if re.match(r'^[a-z_]+:', s): return False       # setting keys
    if re.match(r'^%[0-9.,]*[a-z]', s): return False # format strings
    words = re.findall(r"[A-Za-z][A-Za-z'’-]*", s)
    if len(words) >= 2 and re.search(r'\s', s): return True
    if len(words) == 1 and re.match(r'^[A-Z][a-z]{2,}', words[0]) and not re.match(r'^[A-Z][a-z]+[A-Z]', words[0]): return True
    if loose: return any(len(w) >= 2 for w in words)
    return bool(re.match(r'^[^A-Za-z0-9]', text)) and any(len(w) >= 3 for w in words)

def lex_string(src, i):
    """src[i] == '"' (not raw). Returns (end_index_after_quote, parts) where parts = [('t', text) | ('e', expr_src)]"""
    assert src[i] == '"'
    j = i + 1; parts = []; buf = ''
    while True:
        c = src[j]
        if c == '\\':
            buf += src[j:j+2]; j += 2; continue
        if c == '"':
            parts.append(('t', buf)); return j + 1, parts
        if c == '$' and j + 1 < len(src) and src[j+1] == '{':
            parts.append(('t', buf)); buf = ''
            k = j + 2; depth = 1
            while depth:
                ch = src[k]
                if ch == '"':
                    if src.startswith('"""', k):
                        e = src.index('"""', k + 3); k = e + 3; continue
                    k, _ = lex_string(src, k); continue
                if ch == "'":
                    k = src.index("'", k + 2 if src[k+1] == '\\' else k + 1) + 1; continue
                if ch == '{': depth += 1
                elif ch == '}': depth -= 1
                k += 1
            parts.append(('e', src[j+2:k-1])); j = k; continue
        if c == '$' and j + 1 < len(src) and re.match(r'[A-Za-z_]', src[j+1]):
            m = re.match(r'[A-Za-z_][A-Za-z0-9_]*', src[j+1:])
            parts.append(('t', buf)); buf = ''
            parts.append(('e', m.group(0))); j += 1 + len(m.group(0)); continue
        buf += c; j += 1

def transform(src):
    out = []; i = 0; n = len(src); count = 0
    while i < n:
        if src.startswith('//', i):
            e = src.find('\n', i); e = n if e < 0 else e
            out.append(src[i:e]); i = e; continue
        if src.startswith('/*', i):
            e = src.index('*/', i) + 2; out.append(src[i:e]); i = e; continue
        if src.startswith('"""', i):
            e = src.index('"""', i + 3) + 3; out.append(src[i:e]); i = e; continue
        if src[i] == "'":
            m = re.match(r"'(\\.|[^\\'])'", src[i:])
            if m: out.append(m.group(0)); i += len(m.group(0)); continue
        if src[i] == '"':
            end, parts = lex_string(src, i)
            before = ''.join(out)[-60:]
            line_before = before.split('\n')[-1]
            after = src[end:end+6]
            key = ''; args = []
            for kind, v in parts:
                if kind == 't': key += v
                else: key += '{%d}' % len(args); args.append(v)
            loose = bool(args)
            skip = (SKIP_BEFORE.search(before) or re.match(r'\s*->', after) or line_before.lstrip().startswith(('import', 'package', '@'))
                    or 'AppLog.' in line_before or re.search(r'\bconst val\b', line_before))
            if not skip and natural(key, loose):
                new_args = [transform(a)[0] for a in args]
                out.append('L("' + key.replace('$', '\\$') + '"' + ''.join(', ' + a for a in new_args) + ')')
                count += 1
            else:
                out.append(src[i:end])
            i = end; continue
        out.append(src[i]); i += 1
    return ''.join(out), count

def keys(src):
    res = []
    for m in re.finditer(r'\bL\("((?:\\.|[^"\\])*)"', src):
        k = m.group(1).encode().decode('unicode_escape').encode('latin1').decode('utf8') if '\\u' in m.group(1) else m.group(1)
        k = k.replace('\\n', '\n').replace('\\"', '"').replace('\\$', '$').replace('\\\\', '\\').replace('\\t', '\t')
        res.append(k)
    return res

if __name__ == '__main__':
    cmd, files = sys.argv[1], sys.argv[2:]
    if cmd == 'wrap':
        for f in files:
            s = open(f).read(); t, c = transform(s); open(f, 'w').write(t); print(f, c)
    else:
        allk = []
        for f in files:
            for k in keys(open(f).read()):
                if k not in allk: allk.append(k)
        print(json.dumps(allk, ensure_ascii=False))
