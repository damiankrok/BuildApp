/**
 * v3.55.1 (stages A, D, E): the general delivery rules — joinery modules with their motion, one plate per gable
 * frame, one ground base — on the sealed Marcówki model and on models they must leave alone. No rule names a house;
 * the assertions here are about what the rules do, held on a real model.
 */
import { describe, expect, it } from 'vitest'
import { applyDeliveryRules, compileBuilding, geometryClosureAudit, orthogonalUnion, unifyGableFrames, unifyGroundBase, type CompiledMesh } from '../../geometry/src/index.js'
import { MODULE_CATALOG, MODULE_TYPES, assignJoineryModules, moduleCatalogText, moduleProblems, serializeModel, validateModel } from '../../model/src/index.js'
import { sealedOwnerModel } from '../scripts/scenes.js'
import { buildMobileSceneBundle } from '../src/index.js'

const V35423 = '2ac7ee126a342a924c7a7fe28cb106708fb19976952209e49b24aaeb1ee1386e'
const base = sealedOwnerModel('marcowki-c-v35423', V35423, 'owner-v35423')
const delivered = applyDeliveryRules(base)
const scene = compileBuilding(delivered.model)

describe('the module catalogue', () => {
  it('names every module, the hosts it fills and what the analyzer builds from it', () => {
    expect(MODULE_TYPES).toHaveLength(8)
    for (const t of MODULE_TYPES) {
      const d = MODULE_CATALOG[t]
      expect(d.type).toBe(t)
      expect(d.hosts.length).toBeGreaterThan(0)
      expect(d.builds.length).toBeGreaterThan(10)
      expect(d.parameters.some((p) => p.name === 'width')).toBe(true)
    }
    expect(moduleCatalogText()).toContain('"version":"1.0.0"')
  })

  it('refuses a module on a host it cannot fill, and sashes that do not match the panes', () => {
    expect(moduleProblems({ type: 'ROOFLIGHT' }, 'WINDOW', 1)).toHaveLength(1)
    expect(moduleProblems({ type: 'SLIDING_HS', sashes: [{ operation: 'SLIDING' }, { operation: 'FIXED' }] }, 'WINDOW', 3)[0]).toMatch(/2 sashes named for 3 panes/)
    expect(moduleProblems({ type: 'SLIDING_HS', sashes: [{ operation: 'SLIDING' }, { operation: 'SLIDING' }] }, 'WINDOW', 2)[0]).toMatch(/fixed/)
    expect(moduleProblems({ type: 'WINDOW_SASH', sashes: [{ operation: 'SLIDING' }] }, 'WINDOW', 1)[0]).toMatch(/SLIDING_HS/)
    expect(moduleProblems({ type: 'GARAGE_SECTIONAL', sections: 4 }, 'DOOR', undefined)).toEqual([])
    const bad = { ...base, windows: base.windows.map((w, i) => (i === 0 ? { ...w, module: { type: 'GARAGE_SECTIONAL' as const } } : w)) }
    expect(validateModel(bad).issues.some((x) => x.code === 'MODULE_INVALID')).toBe(true)
  })
})

describe('stage A — joinery modules from what the model states', () => {
  const byType = (t: string) => delivered.record.joinery.filter((a) => a.module.type === t).map((a) => a.elementId)

  it('gives every window, door and rooflight a module, each with its reason', () => {
    expect(delivered.record.joinery).toHaveLength(base.windows.length + base.doors.length + base.rooflights.length)
    for (const a of delivered.record.joinery) expect(a.because.length).toBeGreaterThan(5)
    expect(byType('SLIDING_HS').sort()).toEqual(['opening-0-east-1-0-unit', 'opening-0-rear-2-0-unit'])
    expect(byType('GARAGE_SECTIONAL')).toEqual(['opening-0-front-8-0-leaf'])
    expect(byType('ROOFLIGHT')).toHaveLength(3)
    expect(byType('INTERIOR_DOOR')).toHaveLength(10)
  })

  // v3.64.2 (OWNER: windows of houses read through the API did not open): a window with no pane stated gets the
  // commonest joinery for its size as a display assumption; shaped heads and very wide panes stay fixed glazing.
  it('gives an unstated ordinary window an assumed sash, and keeps shaped or very wide glazing fixed', () => {
    const openings = new Map(base.openings.map((o) => [o.id, o]))
    const unstated = base.windows.filter((x) => !x.operations)
    expect(unstated.length).toBeGreaterThan(0)
    for (const w of unstated) {
      const o = openings.get(w.openingId)!
      const m = delivered.model.windows.find((x) => x.id === w.id)!
      const panes = m.mullions ? m.mullions.length + 1 : m.divisions
      if (o.head) expect(m.module).toEqual({ type: 'WINDOW_FIXED' })
      else if (o.width / panes <= 1.2) expect(['WINDOW_SASH', 'BALCONY_DOOR']).toContain(m.module?.type)
      if (m.module && m.module.type !== 'WINDOW_FIXED') expect(m.module.sashes).toHaveLength(panes)
    }
  })

  it('keeps a module the model already names, and is idempotent', () => {
    const again = assignJoineryModules(delivered.model)
    expect(again.assigned).toEqual([])
    expect(serializeModel(applyDeliveryRules(delivered.model).model)).toBe(serializeModel(delivered.model))
  })
})

describe('stage A — the compiler states each moving piece\'s motion', () => {
  const moving = scene.meshes.filter((m): m is CompiledMesh & { motion: NonNullable<CompiledMesh['motion']> } => !!m.motion)

  it('moves sashes, leaves with their pane and handle, sections and rooflight glazing — never a frame', () => {
    expect(moving.length).toBeGreaterThan(30)
    for (const m of moving) {
      expect(['DOOR_FRAME', 'WINDOW_MULLION']).not.toContain(m.part)
      const kinds = [m.motion.rotate, m.motion.translate, m.motion.fold, m.motion.track].filter(Boolean)
      expect(kinds).toHaveLength(1)
      if (m.motion.rotate) expect(Math.hypot(m.motion.rotate.axis.x, m.motion.rotate.axis.y, m.motion.rotate.axis.z)).toBeCloseTo(1, 9)
    }
  })

  it('opens a door towards the side its swing names, about a vertical hinge', () => {
    for (const m of moving.filter((x) => x.motion.operation === 'SWING')) {
      expect(Math.abs(m.motion.rotate?.axis.y ?? 0)).toBeCloseTo(1, 9)
      expect(m.motion.rotate?.degrees).toBe(88)
    }
  })

  it('pivots a rooflight\'s sash (its ring, pane and handle) about a level axis across its slope; the frame in the roof stays', () => {
    const r = moving.filter((x) => x.motion.operation === 'CENTRE_PIVOT')
    expect(new Set(r.map((x) => x.objectId)).size).toBe(3)
    for (const m of r) expect(m.motion.rotate?.axis.y).toBe(0)
    for (const id of new Set(r.map((x) => x.objectId))) {
      expect(new Set(r.filter((x) => x.objectId === id).map((x) => x.part))).toEqual(new Set(['ROOFLIGHT_FRAME', 'ROOFLIGHT_GLASS', 'WINDOW_HANDLE']))
      expect(scene.meshes.some((x) => x.objectId === id && x.part === 'ROOFLIGHT_FRAME' && !x.motion)).toBe(true)
    }
  })

  it('gives every opening sash a handle that moves with it, and a module door a handle on both faces', () => {
    for (const id of ['opening-0-rear-2-0-unit', 'opening-0-east-1-0-unit']) expect(moving.some((x) => x.objectId === id && x.part === 'WINDOW_HANDLE')).toBe(true)
    const entrance = moving.filter((x) => x.objectId === 'opening-0-front-0-1-leaf' && x.part === 'DOOR_HANDLE')
    // v3.58.0: the lever with its spindle is a piece of its own (pressed before the leaf swings); the rest is the leaf's fixed hardware
    expect(entrance).toHaveLength(2)
    expect(entrance.filter((x) => x.motion?.lever)).toHaveLength(1)
    // v3.55.3: real hardware — a pull bar on standoffs and a button outside, a lever on a rosette and an escutcheon inside
    expect(entrance.reduce((n, x) => n + x.triangles.length, 0)).toBeGreaterThan(200)
  })

  it('compiles a model with no modules exactly as before: no motion anywhere', () => {
    expect(compileBuilding(base).meshes.some((m) => m.motion)).toBe(false)
  })

  it('carries the motion into the bundle, mesh for mesh, with the module as a fact', () => {
    const bundle = buildMobileSceneBundle(delivered.model)
    const withMotion = bundle.scene.meshes.filter((m) => m.motion)
    expect(withMotion).toHaveLength(moving.length)
    const hs = bundle.objects.find((o) => o.id === 'opening-0-rear-2-0-unit')
    expect(hs?.facts).toContainEqual({ label: 'Module', value: 'Sliding hs' })
    expect(hs?.facts).toContainEqual({ label: 'Sashes', value: 'Sliding, Fixed' })
  })
})

describe('stage D — a gable frame is one plate', () => {
  it('replaces the returns at both gable ends of the main roof with one GABLE_FRAME plate each', () => {
    expect(delivered.record.gableFrames.map((f) => f.side).sort()).toEqual(['MAX_Z', 'MIN_Z'])
    const returns = delivered.record.gableFrames.flatMap((f) => f.returns)
    expect(returns).toHaveLength(7)
    for (const id of returns) expect(delivered.model.walls.some((w) => w.id === id)).toBe(false)
    expect(delivered.model.wallPanels.filter((p) => p.role === 'GABLE_FRAME')).toHaveLength(2)
  })

  it('compiles no verge board at a framed end, and keeps the covering cap over it', () => {
    const ids = new Set(scene.meshes.map((m) => m.solidId))
    expect(ids.has('roof-main:verge-min-z')).toBe(false)
    expect(ids.has('roof-main:verge-max-z')).toBe(false)
    expect(ids.has('roof-main:verge-cap-min-z')).toBe(true)
    expect(ids.has('roof-main:verge-cap-max-z')).toBe(true)
  })

  it('stands each leg from its lowest return and reaches the ridge in one piece', () => {
    const front = delivered.model.wallPanels.find((p) => p.id === 'roof-main:gable-frame-min-z')
    expect(front?.bottom[0].y).toBe(0)
    expect(front?.bottom[front.bottom.length - 1].y).toBe(3.06) // the right leg stands on the garage roof
    expect(Math.max(...(front?.top ?? []).map((q) => q.y))).toBeCloseTo(7.9, 6)
  })

  it('adds no closure finding the returns and the board did not have', () => {
    const key = (f: { code: string; message: string }) => `${f.code} ${f.message}`
    const before = new Set(geometryClosureAudit(base, compileBuilding(base)).findings.map(key))
    const framed = unifyGableFrames(base).model
    const after = geometryClosureAudit(framed, compileBuilding(framed)).findings.map(key)
    expect(after.filter((k) => !before.has(k))).toEqual([])
  })

  it('leaves a model with no returns as it was', () => {
    const none = { ...base, walls: base.walls.filter((w) => !w.id.startsWith('return-')), surfaceRegions: base.surfaceRegions.filter((r) => !r.hostId.startsWith('return-')) }
    expect(unifyGableFrames(none).unified).toEqual([])
  })
})

describe('stage E — one ground layer, no gaps (v3.55.2: no second layer under it)', () => {
  it('puts every ground piece\'s underside in one plane and adds no plinth', () => {
    const b = delivered.record.groundBase
    expect(b.deepened.sort()).toEqual(['terrace-front-66', 'terrace-rear-66'])
    const bottoms = [
      ...delivered.model.slabs.filter((s) => s.levelId === 'lvl-0').map((s) => s.topOffset - s.thickness),
      ...delivered.model.terraces.filter((t) => t.levelId === 'lvl-0').map((t) => t.topOffset - t.thickness),
    ]
    for (const y of bottoms) expect(y).toBeCloseTo(b.datum ?? NaN, 6)
    expect(delivered.model.platforms.some((p) => p.role === 'PLINTH')).toBe(false)
  })

  it('carries the front terrace on under the frame leg and the garage pier that stood on nothing', () => {
    expect(delivered.record.groundBase.filled?.slice().sort()).toEqual(['terrace-front-66', 'terrace-rear-66'])
    const t = delivered.model.terraces.find((x) => x.id === 'terrace-front-66')
    const xs = (t?.polygon ?? []).map((p) => p.x)
    expect(Math.min(...xs)).toBe(0)
    expect(Math.max(...xs)).toBe(12.05)
  })

  it('never moves a top: what is walked on is unchanged', () => {
    for (const s of delivered.model.slabs) expect(s.topOffset).toBe(base.slabs.find((x) => x.id === s.id)?.topOffset)
    for (const t of delivered.model.terraces) expect(t.topOffset).toBe(base.terraces.find((x) => x.id === t.id)?.topOffset)
  })

  it('unions axis-aligned outlines exactly, and refuses two pieces touching only at a corner', () => {
    const sq = (x: number, z: number) => [{ x, z }, { x: x + 1, z }, { x: x + 1, z: z + 1 }, { x, z: z + 1 }]
    expect(orthogonalUnion([sq(0, 0), sq(1, 0)])).toHaveLength(4)
    expect(orthogonalUnion([sq(0, 0), sq(1, 0), sq(0, 1)])).toHaveLength(6)
    expect(orthogonalUnion([sq(0, 0), sq(1, 1)])).toBeUndefined()
    expect(orthogonalUnion([sq(0, 0), sq(5, 5)])).toBeUndefined()
  })

  it('leaves a one-piece ground floor alone', () => {
    const one = { ...base, terraces: [], slabs: base.slabs.filter((s) => s.id !== 'slab-attached-0-0') }
    expect(unifyGroundBase(one).base.deepened).toEqual([])
    expect(unifyGroundBase(one).model).toBe(one)
  })
})

describe('stage C — a finish runs to its wall\'s edges (v3.55.2)', () => {
  it('fills the strip behind each gable frame\'s band: the staircase along the rakes is gone', () => {
    const before = (id: string) => base.surfaceRegions.find((r) => r.id === id)?.outline?.length ?? 0
    const after = (id: string) => delivered.model.surfaceRegions.find((r) => r.id === id)?.outline?.length ?? 0
    for (const id of ['appearance-front-ring-main-1-w0-timber-0', 'appearance-rear-ring-main-1-w2-dark-render-0']) {
      expect(before(id)).toBeGreaterThan(500)
      expect(after(id)).toBeLessThan(12)
    }
  })

  it('never moves a boundary between two finishes inside a wall, and leaves the regions valid', () => {
    expect(validateModel(delivered.model).ok).toBe(true)
    for (const t of delivered.record.finishes) expect(t.after).toBeLessThanOrEqual(t.before)
  })
})

describe('stage G — each material states what it is clad in (v3.55.2)', () => {
  it('reads the finish from what the model says: the terraces\' surfaces and the analyzer\'s own material vocabulary', () => {
    const f = (id: string) => delivered.model.materials.find((x) => x.id === id)?.finishClass
    expect(f('mat-deck')).toBe('DECK_BOARDS')
    expect(f('mat-terrace')).toBe('PAVING')
    expect(f('mat-timber')).toBe('TIMBER_VERTICAL')
    expect(f('mat-wall')).toBe('RENDER')
    expect(f('mat-glass')).toBeUndefined()
    expect(f('mat-roof')).toBeUndefined()
  })

  it('carries the finish into the bundle, and nothing for an earlier model', () => {
    const bundle = buildMobileSceneBundle(delivered.model)
    expect(bundle.materials.find((m) => m.id === 'mat-deck')?.finishClass).toBe('DECK_BOARDS')
    expect(buildMobileSceneBundle(base).materials.some((m) => 'finishClass' in m)).toBe(false)
  })
})
