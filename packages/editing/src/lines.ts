/**
 * What an edit changes, as lines: the feature edges of the objects whose geometry differs between two compilations of the
 * house. Cheap enough to ask for while a finger moves.
 */
import type { CompiledMesh, CompiledScene, GeometryPart, Triangle } from '@buildapp/geometry'
import type { CanonicalBuildingModel } from '@buildapp/model'
import type { EditMoved, EditSolid } from './protocol.js'

/** Pieces too small and too many to tell anything about an edit in progress. */
const LEFT_OUT: ReadonlySet<GeometryPart> = new Set<GeometryPart>(['TERRACE_COVER', 'ROOF_BATTEN', 'ROOF_RAFTER', 'ROOF_FLASHING', 'DOOR_HANDLE', 'WINDOW_HANDLE', 'RAILING_INFILL', 'ROOM_FLOOR', 'WALL_REVEAL', 'ROOF_REVEAL'])

/**
 * The model without the coverings laid piece by piece (tiles' battens and rafters, boards of a terrace): what a preview
 * compiles. The surfaces under them stay, so the shape is the house's own.
 */
export function withoutPieces(model: CanonicalBuildingModel): CanonicalBuildingModel {
  return {
    ...model,
    roofs: model.roofs.map((r) => (r.assembly ? bare(r, () => ({ ...r, assembly: undefined })) : r)),
    terraces: model.terraces.map((t) => (t.cover ? bare(t, () => ({ ...t, cover: undefined })) : t)),
    assemblies: model.assemblies.map((a) => (a.kind === 'ROOF' && a.module ? bare(a, () => ({ ...a, module: undefined })) : a)),
  }
}

/** The same record without its covering is the same record every time, so what was compiled of it stands. */
const bared = new WeakMap<object, object>()
function bare<T extends object>(of: T, make: () => T): T {
  const known = bared.get(of)
  if (known) return known as T
  const made = make()
  bared.set(of, made)
  return made
}

const sameTriangles = (a: readonly Triangle[], b: readonly Triangle[]): boolean => {
  if (a === b) return true
  if (a.length !== b.length) return false
  for (let i = 0; i < a.length; i++) {
    const s = a[i]
    const t = b[i]
    for (const k of ['a', 'b', 'c'] as const) {
      const p = s[k]
      const q = t[k]
      if (Math.abs(p.x - q.x) > 1e-6 || Math.abs(p.y - q.y) > 1e-6 || Math.abs(p.z - q.z) > 1e-6) return false
    }
  }
  return true
}

const keyOf = (m: CompiledMesh): string => `${m.objectId}|${m.part}|${m.solidId}|${m.openingId ?? ''}|${m.hostWallId ?? ''}|${m.materialId ?? ''}|${m.motion?.group ?? ''}`

function grouped(scene: CompiledScene): Map<string, Map<string, CompiledMesh[]>> {
  const out = new Map<string, Map<string, CompiledMesh[]>>()
  for (const m of scene.meshes) {
    let own = out.get(m.objectId)
    if (!own) out.set(m.objectId, (own = new Map()))
    const k = keyOf(m)
    const list = own.get(k)
    if (list) list.push(m)
    else own.set(k, [m])
  }
  return out
}

export type SceneDifference = { changed: string[]; created: string[]; removed: string[] }

/** The objects whose geometry or material differs between two compilations. */
export function sceneDifference(before: CompiledScene, after: CompiledScene): SceneDifference {
  const a = grouped(before)
  const b = grouped(after)
  const changed: string[] = []
  const created: string[] = []
  for (const [id, meshes] of b) {
    const old = a.get(id)
    if (!old) {
      created.push(id)
      continue
    }
    let same = old.size === meshes.size
    if (same) {
      for (const [k, list] of meshes) {
        const was = old.get(k)
        if (!was || was.length !== list.length || !list.every((m, i) => sameTriangles(m.triangles, was[i].triangles))) {
          same = false
          break
        }
      }
    }
    if (!same) changed.push(id)
  }
  const removed = [...a.keys()].filter((id) => !b.has(id))
  return { changed, created, removed }
}

const q = (v: number): number => Math.round(v * 1000)

/**
 * Edges where a surface ends or turns, as x,y,z,x,y,z per segment. Edges inside a flat face (a triangulation's own) are
 * left out; an edge two pieces share is drawn once.
 */
export function featureLines(scene: CompiledScene, ids: ReadonlySet<string>, out: number[] = []): number[] {
  const drawn = new Set<string>()
  const bySolid = new Map<string, Triangle[]>()
  for (const m of scene.meshes) {
    if (!ids.has(m.objectId) || LEFT_OUT.has(m.part)) continue
    const list = bySolid.get(m.solidId)
    if (list) list.push(...m.triangles)
    else bySolid.set(m.solidId, [...m.triangles])
  }
  for (const triangles of bySolid.values()) {
    const edges = new Map<string, { p: Triangle['a']; r: Triangle['a']; n: { x: number; y: number; z: number }; sharp: boolean; count: number }>()
    for (const t of triangles) {
      const ux = t.b.x - t.a.x
      const uy = t.b.y - t.a.y
      const uz = t.b.z - t.a.z
      const vx = t.c.x - t.a.x
      const vy = t.c.y - t.a.y
      const vz = t.c.z - t.a.z
      const nx = uy * vz - uz * vy
      const ny = uz * vx - ux * vz
      const nz = ux * vy - uy * vx
      const l = Math.hypot(nx, ny, nz)
      if (l < 1e-12) continue
      const n = { x: nx / l, y: ny / l, z: nz / l }
      for (const [p, r] of [
        [t.a, t.b],
        [t.b, t.c],
        [t.c, t.a],
      ] as const) {
        const pk = `${q(p.x)},${q(p.y)},${q(p.z)}`
        const rk = `${q(r.x)},${q(r.y)},${q(r.z)}`
        if (pk === rk) continue
        const k = pk < rk ? `${pk}|${rk}` : `${rk}|${pk}`
        const e = edges.get(k)
        if (!e) edges.set(k, { p, r, n, sharp: false, count: 1 })
        else {
          e.count++
          if (n.x * e.n.x + n.y * e.n.y + n.z * e.n.z < 0.94) e.sharp = true
        }
      }
    }
    for (const [k, e] of edges) {
      if (!(e.sharp || e.count === 1) || drawn.has(k)) continue
      drawn.add(k)
      out.push(q(e.p.x) / 1000, q(e.p.y) / 1000, q(e.p.z) / 1000, q(e.r.x) / 1000, q(e.r.y) / 1000, q(e.r.z) / 1000)
    }
  }
  return out
}

/** What is lifted off a storey seen from above: nothing of it is drawn there, whatever becomes of it. */
const OVERHEAD: ReadonlySet<GeometryPart> = new Set<GeometryPart>(['ROOF', 'ROOF_PLANE', 'ROOF_REVEAL', 'ROOF_TRIM', 'ROOF_BATTEN', 'ROOF_RAFTER', 'ROOF_FLASHING', 'ROOFLIGHT_FRAME', 'ROOFLIGHT_GLASS'])

const CORNERS = ['a', 'b', 'c'] as const

/** How far an object has gone, when that is all that has happened to it. */
function gone(was: readonly CompiledMesh[], now: readonly CompiledMesh[]): [number, number, number] | null {
  if (was.length !== now.length) return null
  let d: Triangle['a'] | null = null
  for (let m = 0; m < now.length; m++) {
    const a = was[m].triangles
    const b = now[m].triangles
    if (a.length !== b.length || was[m].part !== now[m].part || was[m].materialId !== now[m].materialId) return null
    for (let i = 0; i < b.length; i++) for (const k of CORNERS) {
      const p = a[i][k]
      const r = b[i][k]
      if (!d) d = { x: r.x - p.x, y: r.y - p.y, z: r.z - p.z }
      else if (Math.abs(r.x - p.x - d.x) > 1e-4 || Math.abs(r.y - p.y - d.y) > 1e-4 || Math.abs(r.z - p.z - d.z) > 1e-4) return null
    }
  }
  return d && [q(d.x), q(d.y), q(d.z)]
}

/**
 * What an edit makes of one storey, for a viewer to show under a moving finger in place of its own: `moved` what only goes
 * from its place, `solids` what comes out in another shape, `hidden` what those stand in for and what is no more. Without a
 * storey it is told of the whole house; what is covered piece by piece (roofs) is left to the lines.
 */
export function storeyDifference(before: CompiledScene, after: CompiledScene, d: SceneDifference, storey: string | null): { solids: EditSolid[]; moved: EditMoved[]; hidden: string[] } {
  const ids = new Set([...d.changed, ...d.created, ...d.removed])
  const of = (scene: CompiledScene): Map<string, CompiledMesh[]> => {
    const out = new Map<string, CompiledMesh[]>()
    for (const m of scene.meshes) {
      if (!ids.has(m.objectId) || (storey !== null && m.levelId !== undefined && m.levelId !== storey)) continue
      const own = out.get(m.objectId)
      if (own) own.push(m)
      else out.set(m.objectId, [m])
    }
    for (const [id, meshes] of out) if (meshes.some((m) => OVERHEAD.has(m.part))) out.delete(id)
    return out
  }
  const old = of(before)
  const solids: EditSolid[] = []
  const moved: EditMoved[] = []
  const now = of(after)
  const hidden = [...old.keys()].filter((id) => !now.has(id))
  for (const [id, meshes] of now) {
    const was = old.get(id)
    const by = was && gone(was, meshes)
    if (by) {
      if (by.some((v) => v !== 0)) moved.push({ id, by })
      continue
    }
    if (was) hidden.push(id)
    for (const m of meshes) {
      const at = new Array<number>(m.triangles.length * 9)
      let i = 0
      for (const t of m.triangles) for (const k of CORNERS) {
        at[i++] = q(t[k].x)
        at[i++] = q(t[k].y)
        at[i++] = q(t[k].z)
      }
      solids.push({ id, part: m.part, ...(m.materialId ? { material: m.materialId } : {}), at })
    }
  }
  return { solids, moved, hidden }
}
