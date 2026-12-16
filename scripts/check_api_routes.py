"""Contrato front-back: cada llamada api.get/post/put/delete/patch del front debe tener una ruta en
algún controlador del backend. Sale con código 1 si alguna no existe. Uso: python3 scripts/check_api_routes.py ."""
import re, os, sys
root = sys.argv[1] if len(sys.argv) > 1 else "."
back = os.path.join(root, 'SII-ERP-AI-BACK/src/main/java')
front = os.path.join(root, 'SII-ERP-AI-FRONT/src')
eps = []
for dp, _, fs in os.walk(back):
    for f in fs:
        if not f.endswith('.java'): continue
        s = open(os.path.join(dp, f), encoding='utf-8', errors='ignore').read()
        if '@RestController' not in s and '@Controller' not in s: continue
        m = re.search(r'@RequestMapping\(\s*(?:value\s*=\s*|path\s*=\s*)?(\{[^}]*\}|"[^"]*")', s)
        bases = re.findall(r'"([^"]*)"', m.group(1)) if m else ['']
        for mm in re.finditer(r'@(Get|Post|Put|Delete|Patch)Mapping(?:\(\s*(?:value\s*=\s*|path\s*=\s*)?(\{[^}]*\}|"[^"]*")?[^)]*\))?', s):
            verb = mm.group(1).upper()
            paths = re.findall(r'"([^"]*)"', mm.group(2)) if mm.group(2) else ['']
            for b in bases:
                for p in paths:
                    eps.append((verb, (b + p).rstrip('/') or '/'))
def to_re(p):
    return '^' + re.sub(r'\\\{[^}]*\\\}', '[^/]+', re.escape(p)) + '$'
eprx = [(v, re.compile(to_re(p))) for v, p in eps]
missing = []
calls = 0
for dp, _, fs in os.walk(front):
    for f in fs:
        if not re.search(r'\.(ts|tsx)$', f) or '.test.' in f: continue
        path = os.path.join(dp, f)
        s = open(path, encoding='utf-8').read()
        for m in re.finditer(r'\bapi\.(get|post|put|delete|patch)\s*(?:<[^()]*?>)?\(\s*([`\'"])(.*?)\2', s, re.S):
            calls += 1
            verb = m.group(1).upper()
            url = m.group(3).split('?')[0]
            url = re.sub(r'\$\{[^}]*\}', 'X', url)
            full = '/api/v1' + (url if url.startswith('/') else '/' + url)
            full = full.rstrip('/')
            if not any(v == verb and r.match(full) for v, r in eprx):
                line = s[:m.start()].count('\n') + 1
                missing.append(f'{os.path.relpath(path, front)}:{line} {verb} {url}')
print(f"{len(eps)} endpoints, {calls} llamadas del front, {len(missing)} sin ruta")
print('\n'.join(missing))
sys.exit(1 if missing else 0)
