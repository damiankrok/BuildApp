"""Stage L1 — the local describer's statements against what the remote reader stated (evaluation only).

For each house: the recorded describe answer of an earlier API run (its SET_MODULE / ADD_DORMER proposals, the target
ids resolved in THAT run's model.json to a side, a centre along it and a bottom height) is matched to the LOCAL model's
openings by side and place (centre within 1.0 m, bottom within 0.8 m), and the two statements are compared:
panes (mullion count, and positions within 0.08 of the width), garage sections, module family. Dormers are compared by
side. The recorded answers are TARGETS here; nothing of them reaches runtime.

    python3 compare_describe.py <local run dir> <recorded run out dir> [--json out.json]
"""
import json
import math
import sys


def sides_of(m):
    ext = [w for w in m['walls'] if w['kind'] == 'EXTERIOR']
    xs = [p for w in ext for p in (w['start']['x'], w['end']['x'])]
    zs = [p for w in ext for p in (w['start']['z'], w['end']['z'])]
    return min(xs), min(zs)


def openings_of(m):
    lv = {l['id']: l for l in m['levels']}
    walls = {w['id']: w for w in m['walls']}
    minx, minz = sides_of(m)
    out = {}
    for o in m['openings']:
        w = walls.get(o['wallId'])
        if not w or w['kind'] == 'INTERIOR':
            continue
        dx, dz = w['end']['x'] - w['start']['x'], w['end']['z'] - w['start']['z']
        L = math.hypot(dx, dz)
        ux, uz = dx / L, dz / L
        nx, nz = uz, -ux
        side = ('FRONT' if nz < 0 else 'REAR') if abs(nz) >= abs(nx) else ('LEFT' if nx < 0 else 'RIGHT')
        t = o['offset'] + o['width'] / 2
        c = (w['start']['x'] + ux * t - minx) if side in ('FRONT', 'REAR') else (w['start']['z'] + uz * t - minz)
        y0 = lv.get(w['levelId'], {}).get('elevation', 0) + w.get('baseOffset', 0) + o['sill']
        out[o['id']] = {'side': side, 'c': c, 'y0': y0, 'w': o['width']}
    for u in m.get('windows', []) + m.get('doors', []):
        if u['openingId'] in out:
            out[u['openingId']]['unit'] = u['id']
    return out


def api_statements(rec_dir):
    turns = json.load(open(f'{rec_dir}/check-turns.json'))
    out = []
    for r in turns:
        if r['request'].get('note') != 'describe':
            continue
        for blk in r['turn'].get('content', []):
            inp = blk.get('input') if isinstance(blk, dict) else None
            if not inp:
                continue
            out += [p for p in inp.get('proposedCorrections', []) if p['operation'] in ('SET_MODULE', 'ADD_DORMER')]
    return out


def main():
    local_dir, rec_dir = sys.argv[1], sys.argv[2]
    lm = json.load(open(f'{local_dir}/model.json'))
    import os
    ld = json.load(open(f'{local_dir}/local-describe.json' if os.path.exists(f'{local_dir}/local-describe.json') else sys.argv[sys.argv.index('--describe') + 1]))
    ld.setdefault('executed', [])
    rm = json.load(open(f'{rec_dir}/model.json'))
    lo, ro = openings_of(lm), openings_of(rm)
    unit_to_open = {v.get('unit'): k for k, v in ro.items() if v.get('unit')}
    local_by = {s['subject']: s for s in ld['statements'] if s['operation'] == 'SET_MODULE'}
    executed = {e['targetId']: e for e in ld['executed']}
    rows = []
    api = api_statements(rec_dir)
    used = set()
    for p in api:
        if p['operation'] != 'SET_MODULE':
            continue
        tid = unit_to_open.get(p['targetId'], p['targetId'])
        o = ro.get(tid)
        if not o:
            rows.append({'api': p['targetId'], 'match': None, 'why': 'not an exterior opening of the recorded model'})
            continue
        cands = [(abs(v['c'] - o['c']) + 0.5 * abs(v['y0'] - o['y0']), k) for k, v in lo.items() if v['side'] == o['side'] and abs(v['c'] - o['c']) <= 1.0 and abs(v['y0'] - o['y0']) <= 0.8 and k not in used]
        if not cands:
            rows.append({'api': tid, 'side': o['side'], 'match': None, 'why': 'LOCAL has no opening there'})
            continue
        k = min(cands)[1]
        used.add(k)
        pt = p.get('patch', {})
        api_panes = len(pt.get('mullions') or []) + 1 if pt.get('mullions') else (len(pt['sashes']) if pt.get('sashes') else None)
        s = local_by.get(k)
        row = {'api': tid, 'local': k, 'side': o['side'], 'apiModule': pt.get('module'), 'apiPanes': api_panes, 'apiMullions': pt.get('mullions'), 'apiSections': pt.get('sections')}
        if s:
            v = s['value']
            row.update({'localModule': v.get('module'), 'localPanes': v.get('panes') if 'panes' in v else None, 'localMullions': v.get('mullions'), 'localSections': v.get('sections'), 'executed': executed.get(k, {}).get('status')})
            if row['apiSections'] is not None or row['localSections'] is not None:
                row['agree'] = row['apiSections'] == row['localSections']
            elif api_panes is not None and row['localPanes'] is not None:
                same = api_panes == row['localPanes']
                if same and row['apiMullions'] and row['localMullions']:
                    same = all(abs(a - b) <= 0.08 for a, b in zip(sorted(row['apiMullions']), sorted(row['localMullions'])))
                row['agree'] = same
            else:
                row['agree'] = None
        else:
            ns = [n for n in ld['notStated'] if n['subject'] == k]
            row['notStated'] = ns[0]['code'] if ns else 'NOT_LOOKED_AT'
        rows.append(row)
    stated = [r for r in rows if r.get('local') and 'agree' in r]
    summary = {
        'apiSetModule': sum(1 for p in api if p['operation'] == 'SET_MODULE'),
        'matchedToLocal': sum(1 for r in rows if r.get('local')),
        'localStated': len(stated),
        'agree': sum(1 for r in stated if r['agree'] is True),
        'disagree': sum(1 for r in stated if r['agree'] is False),
        'notComparable': sum(1 for r in stated if r['agree'] is None),
        'localStatementsTotal': len(local_by),
        'apiDormers': [p['patch'].get('box') and p['targetId'] for p in api if p['operation'] == 'ADD_DORMER'],
        'localDormers': [s['subject'] for s in ld['statements'] if s['operation'] == 'ADD_DORMER'],
        'executed': {k: sum(1 for e in ld['executed'] if e['status'] == k) for k in sorted({e['status'] for e in ld['executed']})},
    }
    res = {'summary': summary, 'rows': rows}
    if '--json' in sys.argv:
        json.dump(res, open(sys.argv[sys.argv.index('--json') + 1], 'w'), indent=1)
    print(json.dumps(summary))
    for r in rows:
        print(json.dumps(r))


main()
