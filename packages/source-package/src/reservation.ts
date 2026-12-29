/**
 * What a publisher says to programs (1431): `robots.txt` (RFC 9309) and the reservation of text and data mining
 * (TDMRep: a response header, a `<meta>`, or `/.well-known/tdmrep.json`). A page its publisher keeps for people is not
 * read; the owner of the app may still bring a picture of a plan they have.
 *
 * Only a statement counts. A file that is missing, or that a server fails to give, states nothing.
 */
import { DEFAULT_FETCH_POLICY, FetchRefused, safeFetch, type FetchDeps, type FetchPolicy } from './net.js'

type Rule = { allow: boolean; path: string }

/** The rules that hold for `agent`: its own groups when there are any, else those for everybody. */
export function robotsRules(text: string, agent: string): Rule[] {
  const groups: { agents: string[]; rules: Rule[] }[] = []
  let open = false
  for (const raw of text.replace(/^\uFEFF/, '').split(/\r\n|\r|\n/)) {
    const m = /^\s*([A-Za-z-]+)\s*:\s*(.*?)\s*$/.exec(raw.replace(/#.*$/, ''))
    if (!m) continue
    const key = m[1].toLowerCase()
    if (key === 'user-agent') {
      if (!open) groups.push({ agents: [], rules: [] })
      open = true
      groups[groups.length - 1].agents.push(m[2].toLowerCase())
    } else if (key === 'allow' || key === 'disallow') {
      open = false
      // an empty "Disallow:" forbids nothing
      if (m[2] && groups.length > 0) groups[groups.length - 1].rules.push({ allow: key === 'allow', path: m[2] })
    }
  }
  const name = agent.toLowerCase().split('/')[0]
  const own = groups.filter((g) => g.agents.includes(name))
  return (own.length > 0 ? own : groups.filter((g) => g.agents.includes('*'))).flatMap((g) => g.rules)
}

/** One pattern of a rule against a path: `*` is anything, a closing `$` is the end. Linear in both, whatever a file says. */
export function pathMatches(pattern: string, path: string): boolean {
  const end = pattern.endsWith('$')
  const parts = (end ? pattern.slice(0, -1) : pattern).split('*')
  if (!path.startsWith(parts[0])) return false
  let at = parts[0].length
  for (let i = 1; i < parts.length; i++) {
    if (end && i === parts.length - 1) return path.length - parts[i].length >= at && path.endsWith(parts[i])
    const found = path.indexOf(parts[i], at)
    if (found < 0) return false
    at = found + parts[i].length
  }
  return !end || at === path.length
}

/** The longest rule that fits decides; of two as long, the one that allows. */
export function robotsAllow(rules: readonly Rule[], path: string): boolean {
  let best: Rule | null = null
  for (const r of rules) if (pathMatches(r.path, path) && (!best || r.path.length > best.path.length || (r.path.length === best.path.length && r.allow))) best = r
  return best?.allow ?? true
}

/** The page's own markup reserves it: `<meta name="tdm-reservation" content="1">`, in whichever order. */
export function reservedByMarkup(html: string): boolean {
  for (const tag of html.slice(0, 200_000).match(/<meta\b[^>]{0,500}>/gi) ?? []) {
    if (/\bname\s*=\s*["']?tdm-reservation["'\s>/]/i.test(tag) && /\bcontent\s*=\s*["']?\s*1\s*["'\s>/]/i.test(tag)) return true
  }
  return false
}

/** The site's own list, `/.well-known/tdmrep.json`: the first location that fits the path decides. */
export function reservedBySite(text: string, path: string): boolean {
  let list: unknown
  try {
    list = JSON.parse(text)
  } catch {
    return false
  }
  if (!Array.isArray(list)) return false
  for (const e of list as { location?: unknown; 'tdm-reservation'?: unknown }[]) {
    if (e && typeof e.location === 'string' && pathMatches(e.location, path)) return Number(e['tdm-reservation']) === 1
  }
  return false
}

export type ReservationCode = 'ROBOTS_DISALLOWED' | 'TDM_RESERVED'

/** Asks each site once per run. */
export function reservations(policy: FetchPolicy = DEFAULT_FETCH_POLICY, deps: FetchDeps = {}): (url: string) => Promise<ReservationCode | null> {
  const small = { ...policy, maxBytes: 512 * 1024 }
  const text = async (url: string): Promise<string | null> => {
    try {
      return new TextDecoder('utf-8').decode((await safeFetch(url, small, deps)).bytes)
    } catch (e) {
      if (e instanceof FetchRefused && e.code !== 'ABORTED') return null
      throw e
    }
  }
  const sites = new Map<string, Promise<{ rules: Rule[]; tdm: string | null }>>()
  return async (raw) => {
    const url = new URL(raw)
    let site = sites.get(url.origin)
    if (!site) {
      site = Promise.all([text(`${url.origin}/robots.txt`), text(`${url.origin}/.well-known/tdmrep.json`)]).then(([robots, tdm]) => ({ rules: robots ? robotsRules(robots, policy.userAgent) : [], tdm }))
      sites.set(url.origin, site)
    }
    const { rules, tdm } = await site
    const path = url.pathname + url.search
    if (!robotsAllow(rules, path)) return 'ROBOTS_DISALLOWED'
    return tdm && reservedBySite(tdm, path) ? 'TDM_RESERVED' : null
  }
}
