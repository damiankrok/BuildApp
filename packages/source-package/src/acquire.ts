/**
 * Acquisition — the ONE authoritative path from a URL to a sealed
 * SourcePackage.
 *
 * Every consumer (CLI, benchmark, browser debug surface) reads the package
 * this function produces. None of them scrapes, none of them chooses a
 * resolution, none of them classifies a role. That is the whole point: when
 * two consumers disagreed about a building it was because each had silently
 * picked a different copy of the same drawing, and nothing recorded which.
 *
 * The order of the steps is load-bearing:
 *
 *   discover (generous, dumb)
 *     -> fetch and DECODE every candidate
 *       -> group into logical assets
 *         -> select within each group, on measured pixels
 *           -> classify roles
 *             -> seal with a content hash
 *
 * Selection happens AFTER measurement, so a choice is never made on a URL's
 * shape. A candidate that fails is recorded as a failure, never dropped: a
 * hole with a reason is worth more than a quietly substituted thumbnail, and
 * a 404 on a conventional address is positive evidence that no larger copy is
 * published.
 */
import { round6, stableId } from '@buildapp/source-common'
import type { Checkpoint } from '@buildapp/source-common'
import { CHANNEL_TRUST, type DiscoveredCandidate } from './discovery.js'
import { DecodeFailed, mediaTypeOfFormat, probeImage, startDecoders } from './image.js'
import { DEFAULT_FETCH_POLICY, FetchRefused, isTransientFetchFailure, safeFetch, type FetchDeps, type FetchPolicy } from './net.js'
import { reservations, reservedByMarkup } from './reservation.js'
import { mergeRoleClaims, normalizeRoles, type RoleClaim } from './roles.js'
import { SOURCE_PACKAGE_SCHEMA, SOURCE_PACKAGE_SCHEMA_VERSION, SOURCE_PACKAGE_SCHEMA_VERSION_WITH_DOCUMENTS, SourcePackageSchema, type AcquisitionFailure, type SourceAsset, type SourceDocument, type SourcePackage, type SourceVariant } from './schema.js'
import { aspectOf, pixelArea, sameShape, selectionOrder, selectionReason } from './variants.js'
import { sourcePackageContentHash } from './hash.js'
import type { DocumentClaim, SourceAdapter, SourceClassification } from './adapter.js'
import { routeSourceAcquisition } from './router.js'
import { logicalSourceUrl } from './logical-url.js'
import type { SourceRoute } from './router.js'
import { sha256Bytes } from '@buildapp/source-common'

export type AcquireOptions = {
  /** Read nothing a publisher keeps from programs: `robots.txt` and TDMRep (`reservation.ts`). The app turns it on. */
  honourReservations?: boolean
  /** An opt-in small window for downloads. Failures, variants and hashes stay in discovery order. */
  assetConcurrency?: 1 | 2 | 3
  policy?: FetchPolicy
  deps?: FetchDeps
  /** Try each adapter's resolution convention for a larger copy. On by default: it is how a publisher's originals are found. */
  probeResolutionCandidates?: boolean
  /** Bytes for addresses already on disk, so an acquisition can replay offline. */
  cache?: SourceByteCache
  /** Refuse to touch the network; every byte must come from the cache. */
  offline?: boolean
  /** Told which strategy read the page, for a log or a trace. Never part of the package. */
  onRoute?: (route: Extract<SourceRoute, { kind: 'SPECIALIST' | 'GENERIC' }>) => void
  /** Told at each address fetched, with how many there are; may throw the run's cancellation. Write-only. */
  checkpoint?: Checkpoint
}

/** The caller's options, and what this one run has learnt of the sites it reads. */
type RunOptions = AcquireOptions & { reserved?: ReturnType<typeof reservations> }

/** Somewhere fetched bytes live, addressed by URL. */
export type SourceByteCache = {
  /** `url` is where the bytes were finally served from, when a redirect moved them and the cache recorded it. */
  get: (url: string) => Promise<{ bytes: Uint8Array; mediaType: string; url?: string } | null>
  put: (url: string, bytes: Uint8Array, mediaType: string, finalUrl?: string) => Promise<void>
}

type Measured = {
  candidate: DiscoveredCandidate
  variant: SourceVariant
}

export async function acquireSourcePackage(requestedUrl: string, adapters: readonly SourceAdapter[], options: RunOptions = {}): Promise<SourcePackage> {
  const policy = options.policy ?? DEFAULT_FETCH_POLICY
  const failures: AcquisitionFailure[] = []
  if (options.honourReservations && !options.offline) options = { ...options, reserved: reservations(policy, options.deps) }
  await startDecoders()

  // --- the page -----------------------------------------------------------
  const page = await fetchBytes(requestedUrl, policy, options, 'PAGE', failures)
  if (!page && RESERVED.has(failures[failures.length - 1]?.code)) throw new SourceAcquisitionError(`the publisher keeps the page from programs`, failures, 'SOURCE_RESERVED')
  if (!page) throw new SourceAcquisitionError(`the page could not be fetched: ${failures[failures.length - 1]?.message ?? 'unknown'}`, failures, 'PAGE_NOT_FETCHED')
  const html = new TextDecoder('utf-8').decode(page.bytes)
  const pageUrl = page.url
  if (options.honourReservations && reservedByMarkup(html)) throw new SourceAcquisitionError(`the publisher keeps the page from programs`, [{ stage: 'PAGE', target: pageUrl, code: 'TDM_RESERVED', message: 'reserved in its markup' }], 'SOURCE_RESERVED')
  // What the page IS, whichever spelling reached it: the name every hash and id below uses.
  const logical = logicalSourceUrl(pageUrl, html)

  const ctx = {
    url: pageUrl,
    html,
    fetchText: async (url: string): Promise<string | null> => {
      const r = await fetchBytes(url, policy, options, 'DISCOVERY', failures)
      return r ? new TextDecoder('utf-8').decode(r.bytes) : null
    },
  }

  // --- the route: a specialist by address, else a generic reading of the page, else a typed answer ---
  const route = routeSourceAcquisition(ctx, adapters)
  if (route.kind === 'NO_ADAPTER') throw new SourceAcquisitionError(`no adapter understands ${pageUrl}`, failures, 'NO_ADAPTER')
  if (route.kind === 'UNSUPPORTED_CONTENT') {
    const why = route.classification.evidence.map((e) => e.detail).join('; ')
    throw new SourceAcquisitionError(
      route.code === 'SOURCE_NOT_PROJECT' ? `the page at ${pageUrl} was not recognised as a house project page${why ? ` (${why})` : ''}` : `the page at ${pageUrl} needs a browser to render before its project content exists${why ? ` (${why})` : ''}`,
      failures,
      route.code,
      route.classification,
    )
  }
  const adapter = route.adapter
  options.onRoute?.(route)

  const identity = adapter.identify(ctx)
  const published = safely(() => adapter.parsePublished(ctx), { facts: [], specifications: [], rooms: [] }, failures, 'FACTS', pageUrl)

  // --- discovery ----------------------------------------------------------
  // The adapter resolves links against the address it was served from; what the
  // package RECORDS as the exposing document is the page's logical name, so a
  // tracking parameter does not reappear in every asset's provenance.
  let candidates = (await adapter.discover(ctx)).map((c) => (c.exposedBy === pageUrl ? { ...c, exposedBy: logical.url } : c))
  if (options.probeResolutionCandidates !== false) {
    const known = new Set(candidates.map((c) => c.url))
    const guesses: DiscoveredCandidate[] = []
    for (const c of candidates) {
      for (const guess of adapter.resolutionCandidates(c.url)) {
        if (known.has(guess)) continue
        known.add(guess)
        // the guess inherits the identity of the copy it was derived from: the publisher's
        // original often has no descriptive name of its own
        guesses.push({ url: guess, channel: 'VARIANT_CONVENTION', exposedBy: c.url, locator: 'resolution-convention', caption: c.caption, groupKey: c.groupKey })
      }
    }
    candidates = [...candidates, ...guesses]
  }

  // Fetch in a deterministic, PRIORITISED order so a budget cut removes the least
  // trustworthy candidates rather than whichever sorted last alphabetically.
  const ordered = [...candidates].sort((a, b) => CHANNEL_TRUST[b.channel] - CHANNEL_TRUST[a.channel] || a.url.localeCompare(b.url) || a.locator.localeCompare(b.locator))
  const budget = ordered.slice(0, policy.maxAssets)
  for (const dropped of ordered.slice(policy.maxAssets)) {
    failures.push({ stage: 'ASSET_FETCH', target: dropped.url, code: 'BUDGET_EXCEEDED', message: `beyond the ${policy.maxAssets} asset budget; ${dropped.channel} candidates are fetched in trust order` })
  }

  // --- fetch and decode ---------------------------------------------------
  const measured: Measured[] = []
  const byUrl = new Map<string, SourceVariant>()
  const width = options.assetConcurrency === 3 ? 3 : options.assetConcurrency === 2 ? 2 : 1
  const read = async (candidate: DiscoveredCandidate): Promise<SourceVariant | null> => {
    const fetched = await fetchBytes(candidate.url, policy, options, 'ASSET_FETCH', failures, claimOf(adapter, candidate))
    if (!fetched) return null
    const probe = probeImage(fetched.bytes)
    if (!probe) {
      failures.push({ stage: 'DECODE', target: candidate.url, code: 'UNSUPPORTED_FORMAT', message: `${fetched.bytes.length} bytes served as ${fetched.mediaType} are not an image this layer can measure` })
      return null
    }
    const byteHash = sha256Bytes(fetched.bytes)
    const declared = candidate.declaredWidth !== undefined || candidate.declaredHeight !== undefined ? { width: candidate.declaredWidth, height: candidate.declaredHeight } : undefined
    // The page's claim is recorded and then set aside. On the live benchmark an elevation is
    // served with height="213" and really is 256 pixels tall: believing the markup mis-scales
    // every measurement taken off that drawing, and does so silently.
    const declaredMismatch =
      declared !== undefined && ((declared.width !== undefined && declared.width !== probe.size.width) || (declared.height !== undefined && declared.height !== probe.size.height))
    const variant: SourceVariant = {
      id: stableId('var', candidate.url.split('/').pop() ?? 'asset', { byteHash }),
      url: candidate.url,
      discoveredVia: `${candidate.channel}:${candidate.locator}@${candidate.exposedBy}`,
      mediaType: mediaTypeOfFormat(probe.format),
      byteLength: fetched.bytes.length,
      byteHash,
      decoded: probe.size,
      declared,
      declaredMismatch,
      aspect: aspectOf(probe.size.width, probe.size.height),
    }
    return variant
  }
  // Release the full-resolution bytes inside read(). Only small metadata survives the batch.
  // Wait for outstanding writes even on cancellation before the phone deletes this job's cache.
  for (let first = 0; first < budget.length; first += width) {
    options.checkpoint?.tick({ done: first, total: budget.length, counters: { fetched: byUrl.size, notFetched: failures.length } })
    const batch = budget.slice(first, first + width)
    const pending = new Map<string, Promise<SourceVariant | null>>()
    for (const candidate of batch) {
      if (!byUrl.has(candidate.url) && !pending.has(candidate.url)) pending.set(candidate.url, read(candidate))
    }
    const results = await Promise.allSettled(pending.values())
    for (const result of results) {
      if (result.status === 'rejected') throw result.reason
      if (result.value) byUrl.set(result.value.url, result.value)
    }
    for (const candidate of batch) {
      const variant = byUrl.get(candidate.url)
      if (variant) measured.push({ candidate, variant })
    }
  }

  // --- group into logical assets -----------------------------------------
  const assets = buildAssets(measured, adapter, failures)

  // --- technical documents (005C): recorded, the drawings among them fetched and hashed, none parsed ---
  const claims = adapter.documents ? safely(() => (adapter.documents as (c: typeof ctx) => DocumentClaim[])(ctx), [] as DocumentClaim[], failures, 'FACTS', pageUrl) : []
  const documents = await acquireDocuments(claims, policy, options)

  const draft: Omit<SourcePackage, 'contentHash'> = {
    schema: SOURCE_PACKAGE_SCHEMA,
    schemaVersion: documents.length > 0 ? SOURCE_PACKAGE_SCHEMA_VERSION_WITH_DOCUMENTS : SOURCE_PACKAGE_SCHEMA_VERSION,
    id: stableId('src', identity.externalId ?? new URL(logical.url).hostname, { canonicalUrl: logical.url }),
    canonicalUrl: logical.url,
    requestedUrl: requestedUrl === logical.url ? undefined : requestedUrl,
    fetchedUrl: pageUrl === logical.url ? undefined : pageUrl,
    pageHash: sha256Bytes(page.bytes),
    project: identity,
    adapter: { id: adapter.id, version: adapter.version },
    assets,
    publishedFacts: published.facts,
    publishedSpecifications: published.specifications,
    publishedRooms: published.rooms,
    failures: failures.slice().sort((a, b) => a.stage.localeCompare(b.stage) || a.target.localeCompare(b.target) || a.code.localeCompare(b.code)),
    ...(documents.length > 0 ? { documents } : {}),
  }
  const pkg: SourcePackage = { ...draft, contentHash: sourcePackageContentHash(draft) }
  return SourcePackageSchema.parse(pkg)
}

/**
 * Group measured candidates into logical assets, then select within each.
 *
 * The reference copy of a group is its highest-TRUST member, not its largest:
 * the page's own element is where the descriptive name and the caption live,
 * so it defines what the asset is and what shape it is. A candidate whose
 * aspect ratio disagrees with the reference is a different CROP, and becomes
 * its own asset with the disagreement recorded — measuring a crop as though it
 * were the whole drawing puts every coordinate in the wrong place.
 */
function buildAssets(measured: readonly Measured[], adapter: SourceAdapter, failures: AcquisitionFailure[]): SourceAsset[] {
  // claims per URL, merged across every channel that exposed it
  const claimsByUrl = new Map<string, RoleClaim[]>()
  const bestCandidateByUrl = new Map<string, DiscoveredCandidate>()
  for (const m of measured) {
    const list = claimsByUrl.get(m.variant.url) ?? []
    list.push(...adapter.roleClaims(m.candidate))
    claimsByUrl.set(m.variant.url, list)
    const prev = bestCandidateByUrl.get(m.variant.url)
    if (!prev || CHANNEL_TRUST[m.candidate.channel] > CHANNEL_TRUST[prev.channel]) bestCandidateByUrl.set(m.variant.url, m.candidate)
  }

  // Structural grouping by union-find. Three rules link two addresses into one logical
  // asset, and none of them is filename resemblance:
  //   - the adapter's own key (a publisher's resolution convention, an anchor that wraps an image)
  //   - a candidate's discovery-time group key
  //   - BYTE-IDENTICAL content: one copy published at two addresses is one asset, not two.
  //     The publisher serves the same original both by convention (`…-<pageHash>__11264.jpg`)
  //     and under its own undescribed name (`…-<otherHash>__11264.jpg`); without this rule
  //     every elevation appears twice, once described and once anonymous.
  const parent = new Map<string, string>()
  const find = (x: string): string => {
    let r = x
    while (parent.get(r) !== undefined && parent.get(r) !== r) r = parent.get(r)!
    let c = x
    while (parent.get(c) !== undefined && parent.get(c) !== c) {
      const next = parent.get(c)!
      parent.set(c, r)
      c = next
    }
    return r
  }
  const union = (a: string, b: string): void => {
    parent.set(a, parent.get(a) ?? a)
    parent.set(b, parent.get(b) ?? b)
    const ra = find(a)
    const rb = find(b)
    if (ra !== rb) parent.set(ra < rb ? rb : ra, ra < rb ? ra : rb)
  }
  const urls = [...new Set(measured.map((m) => m.variant.url))].sort()
  for (const u of urls) parent.set(u, u)
  const byKey = new Map<string, string>()
  for (const m of measured) {
    const key = (adapter.groupKey ? adapter.groupKey(m.candidate) : undefined) ?? m.candidate.groupKey
    if (key === undefined) continue
    const first = byKey.get(key)
    if (first === undefined) byKey.set(key, m.variant.url)
    else union(first, m.variant.url)
  }
  const byBytes = new Map<string, string>()
  for (const m of [...measured].sort((a, b) => a.variant.url.localeCompare(b.variant.url))) {
    const first = byBytes.get(m.variant.byteHash)
    if (first === undefined) byBytes.set(m.variant.byteHash, m.variant.url)
    else union(first, m.variant.url)
  }
  const groups = new Map<string, { urls: string[] }>()
  for (const u of urls) {
    const root = find(u)
    const g = groups.get(root) ?? { urls: [] }
    g.urls.push(u)
    groups.set(root, g)
  }

  const out: SourceAsset[] = []
  for (const [key, group] of [...groups.entries()].sort((a, b) => a[0].localeCompare(b[0]))) {
    const all = group.urls.map((u) => byUrlOf(measured, u)).filter((v): v is SourceVariant => v !== null)
    if (all.length === 0) continue
    // one copy published at two addresses is one variant: keep the highest-trust address for it
    const variants: SourceVariant[] = []
    for (const v of all) {
      const twin = variants.find((x) => x.byteHash === v.byteHash)
      if (!twin) {
        variants.push(v)
        continue
      }
      // `target` names the address that was DROPPED, so a consumer filtering
      // failures by target is looking at the copy that is no longer in the
      // package rather than at the one that survived.
      const replace = trustOf(bestCandidateByUrl, v) > trustOf(bestCandidateByUrl, twin)
      if (replace) variants[variants.indexOf(twin)] = v
      const dropped = replace ? twin : v
      const keptVariant = replace ? v : twin
      failures.push({ stage: 'ROLE', target: dropped.url, code: 'BYTE_IDENTICAL', message: `byte-identical to ${keptVariant.url}: one copy published at two addresses, counted once` })
    }
    // the reference: highest channel trust, then most pixels, then byte hash
    const reference = [...variants].sort((a, b) => trustOf(bestCandidateByUrl, b) - trustOf(bestCandidateByUrl, a) || pixelArea(b) - pixelArea(a) || a.byteHash.localeCompare(b.byteHash))[0]
    const kept: SourceVariant[] = []
    const rejected: SourceVariant[] = []
    for (const v of variants) {
      if (v.byteHash === reference.byteHash || sameShape(v.aspect, reference.aspect)) kept.push(v)
      else rejected.push(v)
    }
    const claims = kept.flatMap((v) => claimsByUrl.get(v.url) ?? [])
    out.push(makeAsset(key, kept, claims, bestCandidateByUrl))
    for (const v of rejected) {
      failures.push({
        stage: 'ROLE',
        target: v.url,
        code: 'DIFFERENT_CROP',
        message: `aspect ${v.aspect} against the reference copy's ${reference.aspect}: a different crop, not a larger copy of the same drawing; kept as its own asset`,
      })
      out.push(makeAsset(`${key}#crop-${v.byteHash.slice(0, 8)}`, [v], claimsByUrl.get(v.url) ?? [], bestCandidateByUrl))
    }
  }
  return out.sort((a, b) => a.id.localeCompare(b.id))
}

const byUrlOf = (measured: readonly Measured[], url: string): SourceVariant | null => measured.find((m) => m.variant.url === url)?.variant ?? null
const trustOf = (best: Map<string, DiscoveredCandidate>, v: SourceVariant): number => {
  const c = best.get(v.url)
  return c ? CHANNEL_TRUST[c.channel] : 0
}

function makeAsset(key: string, variants: readonly SourceVariant[], claims: readonly RoleClaim[], best: Map<string, DiscoveredCandidate>): SourceAsset {
  const ordered = selectionOrder(variants)
  const merged = mergeRoleClaims(claims)
  const roles = normalizeRoles(merged.roles)
  const caption = ordered.map((v) => best.get(v.url)?.caption).find((c) => c !== undefined && c !== '')
  return {
    id: stableId('asset', captionSlugOf(caption, ordered[0].url), { key, byteHashes: ordered.map((v) => v.byteHash).sort() }),
    caption,
    roles,
    roleEvidence: merged.evidence,
    variants: [...ordered],
    selectedVariantId: ordered[0].id,
    selectionReason: selectionReason(ordered),
  }
}

const captionSlugOf = (caption: string | undefined, url: string): string => caption ?? (url.split('/').pop() ?? 'asset').replace(/-[0-9a-f]{16,}__\d+\.[a-z0-9]+$/i, '')

// ---------------------------------------------------------------------------

const RESERVED: ReadonlySet<string | undefined> = new Set(['ROBOTS_DISALLOWED', 'TDM_RESERVED'])

/** Why an acquisition produced no package at all. Everything else is a package with failures in it. */
export type SourceAcquisitionErrorCode =
  /** The page itself could not be fetched; `failures` carries the fetch refusal or status. */
  | 'PAGE_NOT_FETCHED'
  /** Its publisher keeps the page from programs (`robots.txt`, TDMRep). */
  | 'SOURCE_RESERVED'
  /** No specialist recognises the address and no generic adapter is registered. */
  | 'NO_ADAPTER'
  /** The generic adapter inspected the page and found no house project on it. */
  | 'SOURCE_NOT_PROJECT'
  /** The page's content is built by scripts in a browser; the fetched markup carries no project. */
  | 'SOURCE_REQUIRES_RENDERING'

export class SourceAcquisitionError extends Error {
  constructor(
    message: string,
    readonly failures: readonly AcquisitionFailure[],
    readonly code: SourceAcquisitionErrorCode = 'PAGE_NOT_FETCHED',
    /** The generic adapter's verdict, when one was reached. */
    readonly classification?: SourceClassification,
  ) {
    super(message)
    this.name = 'SourceAcquisitionError'
  }
}

/** What a candidate address claimed to be before it was fetched: recorded on its failure. */
function claimOf(adapter: SourceAdapter, candidate: DiscoveredCandidate): NonNullable<AcquisitionFailure['claim']> {
  const { roles } = mergeRoleClaims(adapter.roleClaims(candidate))
  return {
    channel: candidate.channel,
    ...(roles.document !== 'UNKNOWN' ? { document: roles.document } : {}),
    ...(roles.storey !== 'UNKNOWN' ? { storey: roles.storey } : {}),
    ...(roles.annotation !== 'UNKNOWN' ? { annotation: roles.annotation } : {}),
  }
}

const pause = (ms: number): Promise<void> => (ms > 0 ? new Promise((resolve) => setTimeout(resolve, ms)) : Promise.resolve())

/**
 * Fetch one address, or record why not.
 *
 * A transient failure (a timeout, a dropped connection, 408/425/429/5xx) is
 * tried once more after a short pause: on a phone a single stalled response
 * used to remove a plan copy for the rest of the run. A definite answer (a
 * 404 on a guessed address) is evidence and is not retried. A cancelled run
 * is not a failure of this address: the abort propagates.
 */
/** How many technical documents one acquisition fetches. */
export const DOCUMENT_BUDGET = 4

/**
 * What a technical document may be served as. Only these: a document is fetched
 * to be hashed, and a page that answers a PDF link with HTML or an image has not
 * served the document it named.
 */
export const DOCUMENT_MEDIA_TYPES: readonly string[] = [
  'application/pdf',
  'application/x-pdf',
  'application/acad',
  'application/x-acad',
  'application/autocad_dwg',
  'application/dwg',
  'application/x-dwg',
  'image/vnd.dwg',
  'image/x-dwg',
  'application/dxf',
  'application/x-dxf',
  'image/vnd.dxf',
  'image/x-dxf',
  'application/octet-stream',
]

/** The kinds of document a package records: the house's own technical documents. A brochure, a price list or the site's terms are not. */
export const RECORDED_DOCUMENT_KINDS: readonly SourceDocument['kind'][] = ['OUTLINE', 'DRAWING_SET', 'ENERGY_CERTIFICATE', 'COST_ESTIMATE']
/** At most this many document records in one package. */
export const MAX_DOCUMENT_RECORDS = 16

/**
 * Do the bytes open the way their format's files open? A PDF says `%PDF-` within its first kilobyte, a DWG starts
 * with its release code (`AC10…`), a DXF with its first group code and `SECTION` (or the binary DXF sentinel). A
 * login page served as `application/pdf` does not, and is not the document the link named.
 */
export function documentSignatureMatches(format: SourceDocument['format'], bytes: Uint8Array): boolean {
  const head = String.fromCharCode(...bytes.subarray(0, 1024))
  if (format === 'PDF') return head.includes('%PDF-')
  if (format === 'DWG') return /^AC10\d\d/.test(head)
  return /^AutoCAD Binary DXF/.test(head) || /^\s*0\s*\r?\n\s*SECTION\b/.test(head)
}

/**
 * The page's technical documents (005C). The house's own (`RECORDED_DOCUMENT_KINDS`, at most
 * `MAX_DOCUMENT_RECORDS`) are recorded with what their words claim; an OUTLINE or a DRAWING_SET is fetched under the
 * acquisition's own safety policy (the same host checks, redirect limits and size cap) with a document-only media
 * allowlist — checked again on bytes a cache returns — and kept only when its bytes open as its format does. Its
 * bytes are hashed — never decoded, never parsed, never measured. The rest are recorded as not fetched, with why.
 * A document fetch that fails is the document's own record, not the package's failure list: the drawings the
 * package is built from are unaffected by it.
 */
async function acquireDocuments(claims: readonly DocumentClaim[], policy: FetchPolicy, options: RunOptions): Promise<SourceDocument[]> {
  const out: SourceDocument[] = []
  const docPolicy: FetchPolicy = { ...policy, allowedMediaTypes: DOCUMENT_MEDIA_TYPES }
  let fetchedCount = 0
  const recorded = [...claims].filter((c) => RECORDED_DOCUMENT_KINDS.includes(c.kind)).sort((a, b) => (a.url < b.url ? -1 : a.url > b.url ? 1 : 0))
  for (const claim of recorded.slice(0, MAX_DOCUMENT_RECORDS)) {
    const base: SourceDocument = {
      url: claim.url,
      format: claim.format,
      kind: claim.kind,
      variant: claim.variant,
      ...(claim.statedScale ? { statedScale: claim.statedScale } : {}),
      ...(claim.words ? { caption: claim.words.slice(0, 240) } : {}),
      status: 'NOT_FETCHED',
    }
    if (claim.kind !== 'OUTLINE' && claim.kind !== 'DRAWING_SET') {
      out.push({ ...base, code: 'NOT_A_DRAWING' })
      continue
    }
    if (fetchedCount >= DOCUMENT_BUDGET) {
      out.push({ ...base, code: 'BUDGET_EXCEEDED' })
      continue
    }
    fetchedCount += 1
    options.checkpoint?.tick({ counters: { documents: fetchedCount } })
    const lost: AcquisitionFailure[] = []
    const got = await fetchBytes(claim.url, docPolicy, options, 'ASSET_FETCH', lost)
    if (!got) {
      out.push({ ...base, code: lost[0]?.code ?? 'NOT_FETCHED' })
      continue
    }
    // the allowlist again: a cache holds what any stage fetched, a crawled page included
    if (!DOCUMENT_MEDIA_TYPES.some((t) => got.mediaType.startsWith(t))) {
      out.push({ ...base, code: 'MEDIA_TYPE_NOT_ALLOWED' })
      continue
    }
    if (!documentSignatureMatches(claim.format, got.bytes)) {
      out.push({ ...base, code: 'SIGNATURE_MISMATCH' })
      continue
    }
    out.push({ ...base, status: 'FETCHED', mediaType: got.mediaType, byteLength: got.bytes.length, byteHash: sha256Bytes(got.bytes) })
  }
  return out
}

async function fetchBytes(
  url: string,
  policy: FetchPolicy,
  options: RunOptions,
  stage: AcquisitionFailure['stage'],
  failures: AcquisitionFailure[],
  claim?: AcquisitionFailure['claim'],
): Promise<{ url: string; bytes: Uint8Array; mediaType: string } | null> {
  const cached = options.cache ? await options.cache.get(url) : null
  // the cache remembers where a redirect led, so a replay names the page as the live run did
  if (cached) return { url: cached.url ?? url, bytes: cached.bytes, mediaType: cached.mediaType }
  const fail = (code: string, message: string, attempts?: number, status?: number): null => {
    failures.push({ stage, target: url, code, message, ...(attempts !== undefined && attempts > 1 ? { attempts } : {}), ...(status !== undefined ? { status } : {}), ...(claim ? { claim } : {}) })
    return null
  }
  if (options.offline) return fail('OFFLINE_CACHE_MISS', 'offline acquisition and this address is not in the cache')
  // an address that is no address is refused below, by the fetch itself
  const kept = options.reserved && URL.canParse(url) ? await options.reserved(url) : null
  if (kept) return fail(kept, 'the publisher keeps this address from programs')
  let fetched: Awaited<ReturnType<typeof safeFetch>> | undefined
  for (let attempt = 1; ; attempt++) {
    try {
      fetched = await safeFetch(url, policy, options.deps)
      break
    } catch (e) {
      if (!(e instanceof FetchRefused)) return fail('NETWORK', (e as Error).message, attempt)
      if (e.code === 'ABORTED') throw e
      if (attempt >= 2 || !isTransientFetchFailure(e)) return fail(e.code, e.message, attempt, e.status)
      await pause(policy.retryDelayMs)
    }
  }
  if (options.reserved) {
    const moved = fetched.url === url ? null : await options.reserved(fetched.url)
    if (moved || fetched.reserved) return fail(moved ?? 'TDM_RESERVED', 'the publisher keeps this address from programs')
  }
  if (options.cache) {
    try {
      await options.cache.put(url, fetched.bytes, fetched.mediaType, fetched.url === url ? undefined : fetched.url)
    } catch (e) {
      // The bytes arrived but cannot be kept, and every later stage reads them from the
      // cache: the address is lost, and the reason is the disk, not the network.
      return fail('CACHE_WRITE_FAILED', (e as Error).message)
    }
  }
  return { url: fetched.url, bytes: fetched.bytes, mediaType: fetched.mediaType }
}

function safely<T>(fn: () => T, fallback: T, failures: AcquisitionFailure[], stage: AcquisitionFailure['stage'], target: string): T {
  try {
    return fn()
  } catch (e) {
    failures.push({ stage, target, code: e instanceof DecodeFailed ? e.code : 'ADAPTER_ERROR', message: (e as Error).message })
    return fallback
  }
}

export { round6 }
