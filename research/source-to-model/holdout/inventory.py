"""Stage A2: what a local run produced, read from its own files (evaluation only; nothing here reaches runtime).

    python3 -I inventory.py <runs/<label>> <houses.tsv> [--json out.json] [--md out.md]

For each house in <houses.tsv> (name in the first column) it reads <runs>/<name>/{result,audit,model,scene,facts}.json
and time.log (GNU time -v), and reports: completion, wall time, peak memory, OCR crops, storeys, the ground storey's
slabs and estimated outer area (union of ground-storey mass rectangles), the outline (ground wall rings), the roof (kind, pitch,
ridge heights from the scene's roof meshes), dormers, chimneys, rooflights, exterior openings by side and module type,
interior walls and doors, terraces, balconies, finishes, and every element that was built without a module or under an
assumed fallback. It names no house and holds no expected value: comparing with the page is the report's job.
"""
import json
import math
import os
import re
import sys
from collections import Counter


def load(p, default=None):
    try:
        with open(p, encoding='utf8') as f:
            return json.load(f)
    except (OSError, ValueError):
        return default


def shoelace(poly):
    a = 0.0
    for i, p in enumerate(poly):
        q = poly[(i + 1) % len(poly)]
        a += p['x'] * q['z'] - q['x'] * p['z']
    return abs(a) / 2


def projected_body_area(bodies):
    """Union of exterior rectangles, before recess cuts. None when not recorded."""
    if not bodies:
        return None
    xs = sorted({b[key] for b in bodies for key in ('x0', 'x1')})
    area = 0.0
    for left, right in zip(xs, xs[1:]):
        intervals = sorted((b['z0'], b['z1']) for b in bodies if b['x0'] < right and b['x1'] > left)
        high = -math.inf
        for start, end in intervals:
            area += (right - left) * max(0, end - max(start, high))
            high = max(high, end)
    return round(area, 2)


def side_of(w):
    """The side an exterior wall faces, from its direction (rings run so that the outside is on the left of travel)."""
    dx, dz = w['end']['x'] - w['start']['x'], w['end']['z'] - w['start']['z']
    L = math.hypot(dx, dz) or 1
    nx, nz = dz / L, -dx / L
    if abs(nz) >= abs(nx):
        return 'FRONT' if nz < 0 else 'REAR'
    return 'LEFT' if nx < 0 else 'RIGHT'


def gnu_time(p):
    out = {}
    try:
        txt = open(p, encoding='utf8').read()
    except OSError:
        return out
    m = re.search(r'Elapsed \(wall clock\) time \(h:mm:ss or m:ss\): (\S+)', txt)
    if m:
        parts = [float(x) for x in m.group(1).split(':')]
        s = 0.0
        for x in parts:
            s = s * 60 + x
        out['wallS'] = round(s, 1)
    m = re.search(r'Maximum resident set size \(kbytes\): (\d+)', txt)
    if m:
        out['peakMiB'] = round(int(m.group(1)) / 1024)
    m = re.search(r'User time \(seconds\): ([\d.]+)', txt)
    if m:
        out['userS'] = float(m.group(1))
    return out


def evidence_status(x):
    e = x.get('evidence') or {}
    return e.get('status')


def summarise(d):
    res = load(os.path.join(d, 'result.json'), {}) or {}
    rec = {'status': res.get('status', 'NOT_RUN')}
    rec.update(gnu_time(os.path.join(d, 'time.log')))
    if res.get('status') != 'COMPLETED':
        rec['code'] = res.get('code')
        rec['reasonCode'] = res.get('reasonCode')
        rec['message'] = (res.get('message') or '')[:400]
        return rec
    audit = load(os.path.join(d, 'audit.json'), {}) or {}
    trace = load(os.path.join(d, 'trace.json'), {}) or {}
    rec['degraded'] = [f"{e.get('substage')}:{e.get('reasonCode') or (e.get('counts') or {}).get('gate') or ''}" for e in trace.get('entries', []) if e.get('status') != 'PASSED']
    rec['degradedDetail'] = [f"{e.get('substage')}: {e.get('detail', '')}"[:200] for e in trace.get('entries', []) if e.get('status') != 'PASSED' and e.get('detail')]
    rec['stageMs'] = {}
    for e in trace.get('entries', []):
        k = e.get('substage') or e.get('stage')
        rec['stageMs'][k] = rec['stageMs'].get(k, 0) + (e.get('durationMs') or 0)
    rec['traceCounts'] = {e.get('substage'): e.get('counts') for e in trace.get('entries', []) if e.get('substage') in ('PLAN_DECOMPOSITION', 'STRUCTURAL_LAYOUT', 'ELEVATION_REGISTRATION', 'TOPOLOGY', 'METRICS', 'LOCAL_DESCRIBE', 'DELIVERY_RULES', 'SEAL', 'EMISSION')}
    rec['dimensionCrops'] = audit.get('dimensionCrops')
    rec['ocrSubmittedCrops'] = (audit.get('workerOcr') or {}).get('submittedCrops')
    rec['timings'] = audit.get('timings')
    m = load(os.path.join(d, 'model.json'), {}) or {}
    facts = load(os.path.join(d, 'facts.json'), {}) or {}
    pf = {f['key']: f['value'] for f in facts.get('publishedFacts', [])}
    rec['facts'] = {k: pf.get(k) for k in ('footprint_area', 'usable_area', 'usable_area_without_stairs', 'building_height', 'roof_area', 'garage_area', 'roof_pitch')}
    rec['publishedRooms'] = len(facts.get('publishedRooms', []))
    rec['publishedRoomStoreys'] = sorted({r.get('storey') for r in facts.get('publishedRooms', []) if r.get('storey')})
    levels = sorted(m.get('levels', []), key=lambda l: l['elevation'])
    rec['levels'] = [{'id': l['id'], 'elevation': round(l['elevation'], 2), 'height': round(l.get('height', 0), 2)} for l in levels]
    walls = m.get('walls', [])
    lvl_walls = Counter(w['levelId'] for w in walls)
    rec['storeysWithWalls'] = sum(1 for l in levels if lvl_walls.get(l['id']))
    # the ground storey: the level standing at the finished ground floor (elevation >= -0.5 m, nearest 0); a basement
    # below it is not the footprint. Without such a level the lowest level stands in, and that is reported.
    at_ground = [l for l in levels if l['elevation'] >= -0.5]
    low = (min(at_ground, key=lambda l: abs(l['elevation'])) if at_ground else (levels[0] if levels else {})).get('id')
    rec['groundLevelFound'] = bool(at_ground)
    slabs = [s for s in m.get('slabs', []) if s.get('levelId') == low]
    bodies = load(os.path.join(d, 'ground-bodies.json'))
    if bodies is None:  # Offline reconstruction replays.
        masses = (load(os.path.join(d, 'building.json')) or {}).get('masses', [])
        bodies = [next((r for r in b.get('storeyRects', []) if r['storey'] == 0), b)
                  for b in masses if 0 in b['storeys']]
    rec['groundBodyArea'] = projected_body_area(bodies)
    rec['groundSlabArea'] = round(sum(shoelace(s['polygon']) for s in slabs), 2)
    lowest = levels[0]['id'] if levels else None
    rec['lowestSlabArea'] = round(sum(shoelace(s['polygon']) for s in m.get('slabs', []) if s.get('levelId') == lowest), 2)
    rings = [r for r in m.get('wallRings', []) if r.get('levelId') == low]
    rec['groundRings'] = len(rings)
    rec['groundRingWalls'] = [len(r.get('wallIds', [])) for r in rings]
    ext = [w for w in walls if w.get('kind') == 'EXTERIOR']
    xs = [p for w in ext for p in (w['start']['x'], w['end']['x'])]
    zs = [p for w in ext for p in (w['start']['z'], w['end']['z'])]
    rec['bbox'] = [round(max(xs) - min(xs), 2), round(max(zs) - min(zs), 2)] if xs else None
    rec['exteriorWalls'] = len(ext)
    rec['interiorWalls'] = sum(1 for w in walls if w.get('kind') == 'INTERIOR')
    wall_by = {w['id']: w for w in walls}
    # roofs: legacy rectangles and roof assemblies of planes
    roofs = []
    for r in m.get('roofs', []):
        roofs.append({'id': r['id'], 'kind': r['kind'], 'pitch': round(r.get('pitchDeg', 0), 1), 'axis': r.get('ridgeAxis'),
                      'module': (r.get('assembly') or {}).get('module'), 'status': evidence_status(r),
                      'why': ((r.get('evidence') or {}).get('interpretation') or '')[:160]})
    asm = m.get('assemblies', [])
    roof_asm = [a for a in asm if a['kind'] == 'ROOF']
    for a in roof_asm:
        roofs.append({'id': a['id'], 'kind': 'ASM:' + a.get('classification', '?'), 'planes': len(a.get('planeIds', [])),
                      'module': (a.get('module') or {}).get('module'), 'status': evidence_status(a)})
    rec['roofs'] = roofs
    planes = m.get('roofPlanes', [])
    rec['roofPlanes'] = len(planes)
    rec['roofPlanePitches'] = sorted({round(p['pitchDeg']) for p in planes})
    # ridge heights: the top of each roof mesh in the scene, clustered at 0.25 m
    scene = load(os.path.join(d, 'scene.json'), {}) or {}
    tops = []
    for o in scene.get('objects', []):
        if o.get('kind') in ('roof', 'roofPlane') and 'dormer' not in str(o.get('id')):
            tops.append(round(o['bounds']['max']['y'], 2))
    levels_y = []
    for t in sorted(tops, reverse=True):
        if not levels_y or abs(levels_y[-1] - t) > 0.25:
            levels_y.append(t)
    rec['roofTopLevels'] = levels_y
    rec['sceneKinds'] = dict(Counter(o.get('kind') for o in scene.get('objects', [])))
    # dormers
    dormers = [a for a in asm if a['kind'] == 'DORMER']
    rec['dormers'] = [a.get('dormerType') for a in dormers]
    rec['dormerOpenings'] = sum(1 for o in m.get('roofOpenings', []) if o.get('kind') == 'DORMER')
    rec['chimneys'] = len(m.get('chimneys', []))
    rl = m.get('rooflights', [])
    rec['rooflights'] = len(rl)
    rec['rooflightModules'] = sum(1 for u in rl if u.get('module'))
    # openings
    units = {}
    for u in m.get('windows', []) + m.get('doors', []):
        units[u['openingId']] = u
    ext_ops, int_doors, no_module = [], 0, []
    for o in m.get('openings', []):
        w = wall_by.get(o['wallId'])
        if not w:
            continue
        if w.get('kind') == 'INTERIOR':
            int_doors += 1
            if not (units.get(o['id']) or {}).get('module'):
                no_module.append(o['id'])
            continue
        u = units.get(o['id']) or {}
        mod = (u.get('module') or {}).get('type')
        if not mod:
            no_module.append(o['id'])
        ext_ops.append({'side': side_of(w), 'kind': o['kind'], 'module': mod or 'NONE', 'w': round(o['width'], 2),
                        'h': round(o['height'], 2), 'sill': round(o.get('sill', 0), 2), 'level': w['levelId'],
                        'status': evidence_status(o)})
    rec['exteriorOpenings'] = len(ext_ops)
    rec['openingsBySide'] = dict(Counter(o['side'] for o in ext_ops))
    rec['openingModules'] = dict(Counter(o['module'] for o in ext_ops))
    rec['openingKinds'] = dict(Counter(o['kind'] for o in ext_ops))
    rec['openings'] = ext_ops
    rec['interiorDoors'] = int_doors
    rec['interiorDoorModules'] = dict(Counter(((units.get(o['id']) or {}).get('module') or {}).get('type', 'NONE') for o in m.get('openings', []) if (wall_by.get(o['wallId']) or {}).get('kind') == 'INTERIOR'))
    rec['openingsWithoutModule'] = len(no_module)
    rec['rooms'] = len(m.get('rooms', []))
    rec['stairs'] = len(m.get('stairs', []))
    rec['terraces'] = len(m.get('terraces', []))
    rec['balconies'] = len(m.get('balconies', []))
    rec['railings'] = len(m.get('railings', []))
    rec['wallPanels'] = dict(Counter(p.get('role') for p in m.get('wallPanels', [])))
    rec['assemblies'] = dict(Counter(a['kind'] for a in asm))
    rec['finishes'] = dict(Counter(s.get('materialId') for s in m.get('surfaceRegions', [])))
    ld = load(os.path.join(d, 'local-describe.json'))
    rec['describe'] = dict(Counter(x.get('operation') + ':' + x.get('status') for x in (ld or {}).get('executed', []))) if ld else None
    rec['linearSolids'] = len(m.get('linearSolids', []))
    # assumed / fallback elements, by evidence status, across every element list
    assumed = Counter()
    for k, v in m.items():
        if isinstance(v, list):
            for x in v:
                if isinstance(x, dict) and evidence_status(x) in ('ASSUMED_FOR_RENDERING', 'HYPOTHETICAL', 'ASSUMED'):
                    assumed[k] += 1
    rec['assumedElements'] = dict(assumed)
    rec['flatRoofsAssumed'] = sum(1 for r in roofs if r['kind'] == 'FLAT' and r.get('status') in ('ASSUMED', 'ASSUMED_FOR_RENDERING', 'HYPOTHETICAL'))
    return rec


def main():
    runs, tsv = sys.argv[1], sys.argv[2]
    names = []
    for line in open(tsv, encoding='utf8'):
        if not line.strip() or line.startswith('#') or line.startswith('name\t'):
            continue
        names.append(line.split('\t')[0])
    out = {h: summarise(os.path.join(runs, h)) for h in names}
    if '--json' in sys.argv:
        with open(sys.argv[sys.argv.index('--json') + 1], 'w', encoding='utf8') as f:
            json.dump(out, f, indent=1, ensure_ascii=False, sort_keys=True)
    rows = ['| dom | wynik | czas s | pamięć MiB | OCR | kond. | płyta / obrys brył ≈ / katalog m² | dach | szczyty (m) | lukarny | kominy | okna dach. | otwory zewn. | bez modułu | ściany wewn. | drzwi wewn. | założone |',
            '|---|---|---:|---:|---:|---:|---|---|---|---|---:|---:|---:|---:|---:|---:|---|']
    for h, r in out.items():
        if r['status'] != 'COMPLETED':
            rows.append(f"| {h} | {r['status']} {r.get('code') or ''} | {r.get('wallS', '')} | {r.get('peakMiB', '')} | – | – | – | – | – | – | – | – | – | – | – | – | – |")
            continue
        roof = ', '.join(f"{x['kind']}{'/' + str(x['pitch']) + '°' if x.get('pitch') else ''}{'*' if x.get('status') in ('ASSUMED', 'ASSUMED_FOR_RENDERING', 'HYPOTHETICAL') else ''}" for x in r['roofs'])
        rows.append(f"| {h} | OK | {r.get('wallS', '')} | {r.get('peakMiB', '')} | {r.get('ocrSubmittedCrops')} | {len(r['levels'])} | {r['groundSlabArea']} / {r.get('groundBodyArea') or '–'} / {r['facts'].get('footprint_area')} | {roof} | {', '.join(str(x) for x in r['roofTopLevels'])} | {', '.join(r['dormers']) or '0'} | {r['chimneys']} | {r['rooflights']} | {r['exteriorOpenings']} | {r['openingsWithoutModule']} | {r['interiorWalls']} | {r['interiorDoors']} | {', '.join(f'{k}:{v}' for k, v in r['assumedElements'].items())} |")
    md = '\n'.join(rows) + '\n'
    if '--md' in sys.argv:
        with open(sys.argv[sys.argv.index('--md') + 1], 'w', encoding='utf8') as f:
            f.write(md)
    sys.stdout.write(md)


if __name__ == '__main__':
    main()
