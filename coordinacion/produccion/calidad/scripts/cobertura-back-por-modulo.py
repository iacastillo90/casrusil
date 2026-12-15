#!/usr/bin/env python3
"""Cobertura de líneas y ramas del backend por módulo, desde el CSV de JaCoCo.
Uso: python3 -I cobertura-back-por-modulo.py <jacocoTestReport.csv> [--clases <módulo>]"""
import csv, sys, collections
rows = list(csv.DictReader(open(sys.argv[1])))
def mod(pkg):
    p = pkg.split('.')
    if 'modules' in p: return p[p.index('modules') + 1]
    if 'shared' in p: return 'shared'
    return 'raíz'
if '--clases' in sys.argv:
    m = sys.argv[sys.argv.index('--clases') + 1]
    out = []
    for r in rows:
        if mod(r['PACKAGE']) != m: continue
        lm, lc = int(r['LINE_MISSED']), int(r['LINE_COVERED'])
        out.append((lm + lc, lc, r['PACKAGE'].split('.modules.')[-1] + '.' + r['CLASS']))
    for tot, cov, name in sorted(out, reverse=True):
        print(f"{100*cov/tot if tot else 0:5.1f}%  {cov:4d}/{tot:4d}  {name}")
    sys.exit()
agg = collections.defaultdict(lambda: [0, 0, 0, 0])
for r in rows:
    a = agg[mod(r['PACKAGE'])]
    a[0] += int(r['LINE_COVERED']); a[1] += int(r['LINE_MISSED']) + int(r['LINE_COVERED'])
    a[2] += int(r['BRANCH_COVERED']); a[3] += int(r['BRANCH_MISSED']) + int(r['BRANCH_COVERED'])
tot = [sum(v[i] for v in agg.values()) for i in range(4)]
print('| Módulo | Líneas cubiertas | Líneas | % líneas | % ramas |')
print('|---|---:|---:|---:|---:|')
for k, (lc, lt, bc, bt) in sorted(agg.items(), key=lambda kv: kv[1][0] / max(kv[1][1], 1)):
    print(f"| {k} | {lc} | {lt} | {100*lc/lt:.1f}% | {(100*bc/bt if bt else 0):.1f}% |")
print(f"| **Total** | {tot[0]} | {tot[1]} | **{100*tot[0]/tot[1]:.1f}%** | **{100*tot[2]/tot[3]:.1f}%** |")
nonenergy = [sum(v[i] for k, v in agg.items() if k != 'energy') for i in range(4)]
print(f"| **Total sin energy** | {nonenergy[0]} | {nonenergy[1]} | **{100*nonenergy[0]/nonenergy[1]:.1f}%** | **{100*nonenergy[2]/nonenergy[3]:.1f}%** |")
