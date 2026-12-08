"""Stage L1 — the local describer's structure record against the remote structure read of an earlier run (evaluation
only; the recorded answer is the target, never an input).

    python3 compare_structure.py <local run dir> <recorded structure-read/answer-raw.json>
"""
import json
import sys

import os
local = json.load(open(f'{sys.argv[1]}/local-describe.json' if os.path.exists(f'{sys.argv[1]}/local-describe.json') else f'{sys.argv[1]}/describe.json'))['structure']
api = json.load(open(sys.argv[2]))['raw']
main = next((r for r in local['roofs'] if r['of'] == 'MAIN'), None)
rows = []


def cmp(name, l, a, ok):
    rows.append({'property': name, 'local': l, 'api': a, 'agree': ok})


cmp('storeys', local['storeys']['v'], api['storeys'], local['storeys']['v'] == api['storeys'])
if main:
    cmp('main roof kind', main['kind'], api['mainRoofKind'], main['kind'] == api['mainRoofKind'])
    cmp('main ridge along', main['ridgeAlong'], api['mainRidgeAlong'], main['ridgeAlong'] == api['mainRidgeAlong'])
    for k, ak, st in (('eavesM', 'eavesM', 'eavesStatus'), ('ridgeM', 'ridgeM', 'ridgeStatus')):
        lv, av = main[k]['v'], api[ak]
        cmp(f'main {k}', f"{lv} ({main[k]['status']})", f'{av} ({api[st]})', None if av is None or lv is None else abs(lv - av) <= 0.3)
    lp, ap = main['pitchDeg']['v'], api['pitchDeg']
    cmp('main pitch', lp, f"{ap} ({api['pitchStatus']})", None if ap is None else abs(lp - ap) <= 3)
lparts = sorted((p['what'], p['where']) for p in local['parts'])
aparts = sorted((p['what'], p['where']) for p in api['parts'])
cmp('parts', lparts, aparts, lparts == aparts)
for k in ('dormers', 'chimneys', 'roofWindows'):
    cmp(k, local[k]['v'], api[k], local[k]['v'] == api[k])
lnv = sorted(set((n['what'], n['where']) for n in local['notVolumes']))
anv = sorted(set((n['what'], n['where']) for n in api['notVolumes'] if n['what'] in ('BALCONY', 'TERRACE', 'DORMER')))
cmp('balconies/terraces/dormers (kind, side)', lnv, anv, lnv == anv)
agree = sum(1 for r in rows if r['agree'] is True)
told = sum(1 for r in rows if r['agree'] is not None)
print(json.dumps({'agree': agree, 'compared': told}))
for r in rows:
    print(json.dumps(r, ensure_ascii=False))
