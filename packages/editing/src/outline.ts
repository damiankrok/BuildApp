/**
 * The line round a surface as it is seen: the outer edge of triangles that lie in one plane, whichever things they belong
 * to. Where two of them meet, overlap or leave no more than a joint there is no line (OWNER, 1436: "analizator potrafi
 * wykryć płaszczyzny i je połączyć").
 */
export type AB = { a: number; b: number }

/** A joint this wide between two parts of a surface is no edge of it. */
const JOINT_M = 0.06
/** How far beside an edge it is asked whether the surface goes on. */
const BESIDE_M = 0.004
const WELD_M = 0.002
/** A corner that stands out less than this is none. */
const FLAT_M = 0.012
const LEAST_M2 = 0.01

type Edge = { p: AB; q: AB }
const doubled = (p: AB, q: AB, r: AB): number => (q.a - p.a) * (r.b - p.b) - (q.b - p.b) * (r.a - p.a)
const apart = (p: AB, q: AB): number => Math.hypot(p.a - q.a, p.b - q.b)
export const loopArea = (loop: readonly AB[]): number => loop.reduce((s, p, i) => s + p.a * loop[(i + 1) % loop.length].b - loop[(i + 1) % loop.length].a * p.b, 0) / 2

/** The outer edges of the union of [triangles], each counter-clockwise; what is cut out of the surface is not told. */
export function outerEdges(triangles: ReadonlyArray<readonly AB[]>): AB[][] {
  const tris = triangles.map((t) => (doubled(t[0], t[1], t[2]) < 0 ? [t[0], t[2], t[1]] : [...t])).filter((t) => doubled(t[0], t[1], t[2]) > 1e-6)
  const boxes = tris.map((t) => [Math.min(...t.map((p) => p.a)), Math.max(...t.map((p) => p.a)), Math.min(...t.map((p) => p.b)), Math.max(...t.map((p) => p.b))])
  const covered = (a: number, b: number): boolean =>
    tris.some((t, i) => {
      const x = boxes[i]
      return a >= x[0] && a <= x[1] && b >= x[2] && b <= x[3] && t.every((p, k) => doubled(p, t[(k + 1) % 3], { a, b }) >= 0)
    })
  const edges: Edge[] = tris.flatMap((t) => t.map((p, k) => ({ p, q: t[(k + 1) % 3] })))
  const kept = new Map<string, Edge>()
  const key = (p: AB): string => `${Math.round(p.a / WELD_M)}:${Math.round(p.b / WELD_M)}`
  for (const e of edges) {
    const length = apart(e.p, e.q)
    if (length < WELD_M) continue
    const [ua, ub] = [(e.q.a - e.p.a) / length, (e.q.b - e.p.b) / length]
    const cuts = [0, length]
    const [lo, hi, low, high] = [Math.min(e.p.a, e.q.a) - WELD_M, Math.max(e.p.a, e.q.a) + WELD_M, Math.min(e.p.b, e.q.b) - WELD_M, Math.max(e.p.b, e.q.b) + WELD_M]
    for (const f of edges) {
      if (f === e || Math.max(f.p.a, f.q.a) < lo || Math.min(f.p.a, f.q.a) > hi || Math.max(f.p.b, f.q.b) < low || Math.min(f.p.b, f.q.b) > high) continue
      const off = (r: AB): number => (r.b - e.p.b) * ua - (r.a - e.p.a) * ub
      const on = (r: AB): number => (r.a - e.p.a) * ua + (r.b - e.p.b) * ub
      const [d0, d1] = [off(f.p), off(f.q)]
      if (Math.abs(d0) < WELD_M) cuts.push(on(f.p))
      if (d0 * d1 < 0) cuts.push(on(f.p) + ((on(f.q) - on(f.p)) * d0) / (d0 - d1))
    }
    const at = cuts.filter((t) => t >= 0 && t <= length).sort((x, y) => x - y)
    for (let i = 0; i + 1 < at.length; i++) {
      if (at[i + 1] - at[i] < WELD_M / 2) continue
      const t = (at[i] + at[i + 1]) / 2
      // the surface lies on the left of the edges of its triangles
      const [a, b] = [e.p.a + ua * t, e.p.b + ub * t]
      const out = (d: number): boolean => covered(a + ub * d, b - ua * d)
      if (out(BESIDE_M) || out(JOINT_M / 3) || out((JOINT_M * 2) / 3) || out(JOINT_M)) continue
      const [p, q] = [{ a: e.p.a + ua * at[i], b: e.p.b + ub * at[i] }, { a: e.p.a + ua * at[i + 1], b: e.p.b + ub * at[i + 1] }]
      kept.set(`${key(p)} ${key(q)}`, { p, q })
    }
  }
  return chained([...kept.values()]).map(simplified).filter((l) => l.length > 2 && loopArea(l) > LEAST_M2)
}

function chained(edges: Edge[]): AB[][] {
  const left = [...edges]
  const out: AB[][] = []
  while (left.length > 0) {
    const first = left.pop()!
    const loop = [first.p, first.q]
    let end = first
    for (;;) {
      const home = apart(end.q, first.p)
      let best = -1
      let cost = home < WELD_M * 2 ? 0 : home <= JOINT_M * 1.6 ? home + 10 : Infinity
      left.forEach((e, i) => {
        const gap = apart(end.q, e.p)
        if (gap > JOINT_M * 1.6) return
        // where more than one goes on, the one that turns most to the outside; across a joint, the nearest
        const c = gap < WELD_M * 2 ? turn(end, e) - 10 : gap + 5
        if (c < cost) [best, cost] = [i, c]
      })
      if (best < 0) break
      end = left.splice(best, 1)[0]
      loop.push(end.p, end.q)
    }
    out.push(loop)
  }
  return out
}

/** 0 for a sharp turn to the right, 2π for one to the left. */
function turn(e: Edge, f: Edge): number {
  const [ea, eb, fa, fb] = [e.q.a - e.p.a, e.q.b - e.p.b, f.q.a - f.p.a, f.q.b - f.p.b]
  return Math.atan2(ea * fb - eb * fa, ea * fa + eb * fb) + Math.PI
}

function simplified(loop: AB[]): AB[] {
  const out = loop.filter((p, i) => apart(p, loop[(i + 1) % loop.length]) > WELD_M / 2)
  while (out.length > 3) {
    let least = FLAT_M
    let at = -1
    out.forEach((p, i) => {
      const [o, q] = [out[(i + out.length - 1) % out.length], out[(i + 1) % out.length]]
      const d = apart(o, q) < WELD_M ? 0 : Math.abs(doubled(o, p, q)) / apart(o, q)
      if (d < least) [least, at] = [d, i]
    })
    if (at < 0) break
    out.splice(at, 1)
  }
  return out
}
