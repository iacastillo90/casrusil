#!/usr/bin/env python3
"""Cobertura de líneas del front por carpeta, desde coverage-summary.json de Vitest (v8).
Generar el JSON (sin tocar package.json):
  cd SII-ERP-AI-FRONT && npm ci && npm i --no-save @vitest/coverage-v8@<versión de vitest>
  npx vitest run --coverage --coverage.provider=v8 --coverage.reporter=json-summary \
     --coverage.include='src/**' --coverage.reportsDirectory=/tmp/front-cov
Uso: python3 -I cobertura-front-por-carpeta.py /tmp/front-cov/coverage-summary.json"""
import json, sys, collections
d = json.load(open(sys.argv[1]))
agg = collections.defaultdict(lambda: [0, 0, 0])
for f, v in d.items():
    if f == 'total': continue
    rel = f.split('/src/', 1)[1]; p = rel.split('/')
    key = p[0] if p[0] in ('app', 'features', 'components', 'lib') and len(p) > 2 else p[0]
    if p[0] in ('features', 'components') and len(p) > 2: key = '/'.join(p[:2])
    if p[0] == 'app': key = 'app (páginas)'
    a = agg[key]; a[0] += v['lines']['covered']; a[1] += v['lines']['total']; a[2] += 1
print('| Carpeta | Archivos | Líneas cubiertas | Líneas | % |'); print('|---|---:|---:|---:|---:|')
for k, (c, t, n) in sorted(agg.items(), key=lambda kv: -kv[1][1]):
    if t: print(f"| {k} | {n} | {c} | {t} | {100*c/t:.1f}% |")
T = d['total']['lines']; B = d['total']['branches']
print(f"| **Total** | {len(d)-1} | {T['covered']} | {T['total']} | **{T['pct']}%** (ramas {B['pct']}%) |")
