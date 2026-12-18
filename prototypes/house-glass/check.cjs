// Usage: node prototypes/house-glass/check.cjs /path/to/index.html
const { chromium } = require('playwright')
const fs = require('node:fs')
const assert = require('node:assert/strict')
const html = fs.readFileSync(process.argv[2], 'utf8')
;(async () => {
  const b = await chromium.launch({
    executablePath: process.env.CHROMIUM || '/usr/bin/chromium',
    args: [
      '--disable-dev-shm-usage',
      '--enable-unsafe-swiftshader',
      '--use-gl=angle',
      '--use-angle=swiftshader',
    ],
  })
  try {
    const page = await b.newPage({ viewport: { width: 360, height: 720 }, reducedMotion: 'reduce' })
    const issues = [],
      requests = []
    page.on('console', (e) => {
      if (e.type() === 'error') issues.push(e.text())
    })
    page.on('pageerror', (e) => issues.push(e.message))
    page.setDefaultTimeout(5000)
    await page.route('https://appassets.androidplatform.net/**', (route) => {
      const pathname = new URL(route.request().url()).pathname
      if (pathname === '/index.html') return route.fulfill({ contentType: 'text/html', body: html })
      requests.push(pathname)
      const iso = new Date().toISOString()
      const stamp = iso.slice(0, 16).replaceAll('-', '/').replace('T', ' ')
      const time = iso.slice(8, 10) + iso.slice(11, 13) + iso.slice(14, 16)
      return route.fulfill({
        contentType: 'text/plain',
        body: stamp + '\nEPWA ' + time + 'Z 18003KT 4000 RA OVC020',
      })
    })
    const go = (a) =>
      page
        .locator('[data-go="' + a + '"]')
        .first()
        .click()
    const text = async (selector) =>
      (await page.locator(selector).first().innerText()).replaceAll(/\s/g, '')
    await page.goto('https://appassets.androidplatform.net/index.html')
    await page.locator('canvas').waitFor()
    await go('looks')
    await go('mode-clay')
    await go('mode-model')
    await go('mode-film')
    await go('dismiss')
    await go('weather')
    for (const w of ['rain', 'fog', 'snow', 'cloud', 'clear']) {
      await go('sky-' + w)
      assert.equal(await page.locator('main').getAttribute('data-sky'), w)
    }
    assert.deepEqual(requests, [])
    await page.evaluate(() =>
      Object.defineProperty(navigator, 'geolocation', {
        configurable: true,
        value: { getCurrentPosition: (_, fail) => fail() },
      }),
    )
    await go('locate')
    assert.match(await text('.note'), /niedostępna/)
    await page.evaluate(() =>
      Object.defineProperty(navigator, 'geolocation', {
        value: { getCurrentPosition: (ok) => ok({ coords: { latitude: 52.22, longitude: 21.02 } }) },
      }),
    )
    await go('locate')
    await page.waitForSelector('main[data-sky=rain]')
    assert.deepEqual(requests, ['/metar/EPWA.TXT'])
    await page.selectOption('#station', '')
    await go('dismiss')
    await go('stats')
    assert.match(await text('.headline'), /326880zł/)
    for (const l of [1, 2]) {
      await go('level-' + l)
      await page.locator('.pin').first().waitFor()
      const n = l === 1 ? 7 : 6
      assert.equal(await page.locator('.pin').count(), n)
      await go('room-0')
      for (let j = 0; j < n; j++) {
        await page.locator('.callout').first().waitFor()
        assert.equal(await page.locator('.callout').count(), 3)
        assert.equal(await text('.headline>strong'), 2460 + 575 * j + 'zł')
        const fits = await page.evaluate(() => {
          const rect = (s) => document.querySelector(s).getBoundingClientRect()
          const boxes = [...document.querySelectorAll('.callout')].map((e) => e.getBoundingClientRect())
          return boxes.every(
            (r, i) =>
              r.top > rect('#top').bottom &&
              r.bottom < rect('#bottom').top &&
              r.left >= 0 &&
              r.right <= innerWidth &&
              boxes.every(
                (b, k) =>
                  k === i ||
                  b.left >= r.right ||
                  b.right <= r.left ||
                  b.top >= r.bottom ||
                  b.bottom <= r.top,
              ),
          )
        })
        assert.ok(fits, 'Etykiety ' + l + '/' + j)
        await go('next')
      }
    }
    await go('level-1')
    await go('room-4')
    await go('entry-0')
    await go('add-0')
    await page.fill('#amount', '24,19')
    await page.locator('[type=submit]').click()
    assert.equal(await text('.headline>strong'), '4784,19zł')
    await go('entry-0')
    await go('edit-0')
    await page.fill('#amount', '250')
    await page.locator('[type=submit]').click()
    assert.equal(await text('.headline>strong'), '5010zł')
    await go('level-0')
    assert.match(await text('.headline'), /327130zł/)
    await go('exit')
    await go('fit')
    await go('add')
    await page.fill('#amount', '9999999,99')
    await page.selectOption('#category', '2')
    await page.locator('[type=submit]').click()
    await page.locator('.callout').first().waitFor()
    assert.equal(await page.locator('.origin svg>path[stroke-width]:not([stroke-width="1.25"])').count(), 3)
    assert.equal(
      await page
        .locator('.origin svg>path')
        .evaluateAll(
          (nodes) =>
            nodes.filter((n) => n.getAttribute('d').includes(' A') && n.getTotalLength() > 100).length,
        ),
      1,
    )
    await go('exit')
    await page.emulateMedia({ reducedMotion: 'no-preference' })
    await page.mouse.move(110, 220)
    await page.mouse.down()
    await page.mouse.move(246, 274, { steps: 5 })
    await page.mouse.up()
    await page.mouse.wheel(0, -140)
    await go('fit')
    await go('stats')
    await go('level-2')
    await go('level-1')
    await go('room-4')
    await page.locator('.callout').first().waitFor()
    assert.equal(await text('.title button:nth-child(2)'), 'Salonz kuchnią'.replace(' ', ''))
    assert.deepEqual(issues, [])
    console.log(
      'OK: 13 rooms, 3 styles, 5 weather presets, denied and granted geolocation, cost add/edit and totals.',
    )
  } finally {
    await b.close()
  }
})().catch((err) => {
  console.error(err)
  process.exitCode = 1
})
