import { describe, expect, it } from 'vitest'
import { DEFAULT_FETCH_POLICY, SourceAcquisitionError, acquireSourcePackage, archonAdapter, pathMatches, reservedByMarkup, reservedBySite, robotsAllow, robotsRules } from '../src/index.js'
import { PAGE_URL, assetUrl, pngBytes, projectPage, publicResolver, stubFetch, utf8, type StubRoute } from './helpers.js'

const allowed = (robots: string, path: string) => robotsAllow(robotsRules(robots, 'BuildPlan/1.0'), path)

describe('robots.txt', () => {
  it('holds a group for everybody, the longest rule deciding', () => {
    const r = 'User-agent: *\nDisallow: /private/\nAllow: /private/open\nDisallow: /*?sort=\nDisallow: /*.pdf$ # files'
    expect(allowed(r, '/project/a')).toBe(true)
    expect(allowed(r, '/private/a')).toBe(false)
    expect(allowed(r, '/private/open/a')).toBe(true)
    expect(allowed(r, '/list?sort=1')).toBe(false)
    expect(allowed(r, '/a.pdf')).toBe(false)
    expect(allowed(r, '/a.pdf?x')).toBe(true)
  })
  it('prefers a group of its own; another program’s says nothing', () => {
    const r = 'User-agent: GPTBot\nUser-agent: Other\nDisallow: /\n\nUser-agent: buildplan\nDisallow: /x\n\nUser-agent: *\nDisallow: /y'
    expect(allowed(r, '/x')).toBe(false)
    expect(allowed(r, '/y')).toBe(true)
    expect(allowed('User-agent: GPTBot\nDisallow: /', '/y')).toBe(true)
    expect(allowed('User-agent: *\nDisallow:', '/y')).toBe(true)
  })
  it('a hostile pattern costs no time', () => {
    const t = Date.now()
    expect(pathMatches('/' + '*a'.repeat(3000) + '$', '/' + 'a'.repeat(2000) + 'b')).toBe(false)
    expect(Date.now() - t).toBeLessThan(500)
  })
})

it('reads a reservation in the markup and in the site’s list', () => {
  expect(reservedByMarkup('<head><meta content="1" name="tdm-reservation"></head>')).toBe(true)
  expect(reservedByMarkup('<meta name="tdm-reservation" content="0"><p>tdm-reservation 1')).toBe(false)
  expect(reservedBySite('[{"location":"/open/*","tdm-reservation":0},{"location":"/*","tdm-reservation":1}]', '/open/a')).toBe(false)
  expect(reservedBySite('[{"location":"/*","tdm-reservation":1}]', '/a')).toBe(true)
  expect(reservedBySite('<html>', '/a')).toBe(false)
})

describe('an acquisition that honours reservations', () => {
  const origin = new URL(PAGE_URL).origin
  const image = assetUrl('rzut-parteru', 1)
  const run = async (more: Record<string, StubRoute>, honourReservations = true) => {
    const net = stubFetch({ [PAGE_URL]: { bytes: utf8(projectPage(`<img src="${image}" alt="Rzut parteru">`)), mediaType: 'text/html' }, [image]: { bytes: pngBytes(900, 700), mediaType: 'image/png' }, ...more })
    const got = await acquireSourcePackage(PAGE_URL, [archonAdapter], { policy: DEFAULT_FETCH_POLICY, deps: { fetchImpl: net.fetchImpl, resolve: publicResolver }, probeResolutionCandidates: false, honourReservations }).catch((e: unknown) => e)
    return { got, urls: net.calls.map((c) => c.url) }
  }
  const text = (body: string): StubRoute => ({ bytes: utf8(body), mediaType: 'text/plain' })

  it('reads a page nobody keeps, asking each site once', async () => {
    const { got, urls } = await run({})
    expect(got).not.toBeInstanceOf(Error)
    expect(urls.filter((u) => u === `${origin}/robots.txt`)).toHaveLength(1)
    expect(urls).toContain(PAGE_URL)
  })
  it('does not ask for a page that robots.txt or the site’s list keeps', async () => {
    for (const more of [{ [`${origin}/robots.txt`]: text('User-agent: *\nDisallow: /') }, { [`${origin}/.well-known/tdmrep.json`]: text('[{"location":"/*","tdm-reservation":1}]') }]) {
      const { got, urls } = await run(more)
      expect((got as SourceAcquisitionError).code).toBe('SOURCE_RESERVED')
      expect(urls).not.toContain(PAGE_URL)
    }
  })
  it('stops at a page that reserves itself, before any picture', async () => {
    const { got, urls } = await run({ [PAGE_URL]: { bytes: utf8(projectPage(`<meta name="tdm-reservation" content="1"><img src="${image}">`)), mediaType: 'text/html' } })
    expect((got as SourceAcquisitionError).code).toBe('SOURCE_RESERVED')
    expect(urls).not.toContain(image)
  })
  it('leaves out only the pictures that are kept', async () => {
    const { got, urls } = await run({ [`${new URL(image).origin}/robots.txt`]: text('User-agent: *\nDisallow: /images/') })
    expect(got).not.toBeInstanceOf(Error)
    expect(urls).not.toContain(image)
    expect((got as { failures: { code: string }[] }).failures.map((f) => f.code)).toContain('ROBOTS_DISALLOWED')
  })
  it('is not asked for: the old behaviour, no extra request', async () => {
    expect((await run({ [`${origin}/robots.txt`]: text('User-agent: *\nDisallow: /') }, false)).urls).not.toContain(`${origin}/robots.txt`)
  })
})
