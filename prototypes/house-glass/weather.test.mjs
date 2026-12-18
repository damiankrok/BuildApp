import test from 'node:test'
import assert from 'node:assert/strict'
import { closest, observation, lightAt, lifetime } from './weather.mjs'

const now = Date.UTC(2026, 1, 1, 12)
const message = (sky) => '2026/02/01 12:00\nEPWA 011200Z 09012KT ' + sky + ' 02/M01 Q1000'
for (const [raw, expected] of [
  ['CAVOK TEMPO 3000 TSRA', 'clear'],
  ['1000 -SHRA BR OVC080', 'rain'],
  ['9999 +TSRA SCT006', 'rain'],
  ['0800 FZFG NSC', 'fog'],
  ['9999 BKN070', 'cloud'],
  ['1000 RASN BKN010', 'snow'],
  ['-SN FZFG', 'snow'],
  ['FZRA BKN003', 'rain'],
  ['9999 NSC BECMG 2000 SN', 'clear'],
]) {
  test(raw, () =>
    assert.deepEqual(observation(message(raw), 'EPWA', now), { time: now, weather: expected }),
  )
}
test('reject stale, future, malformed or wrong station observations', () => {
  const text = message('CAVOK')
  assert.equal(observation(text, 'EPWA', now + lifetime + 1), null)
  assert.equal(observation(text, 'EPWA', now - 360000), null)
  assert.equal(observation(text, 'EPPO', now), null)
  assert.equal(observation(text.replace('011200Z', '111200Z'), 'EPWA', now), null)
  assert.equal(observation(message('NIL'), 'EPWA', now), null)
  assert.equal(observation('<html>login</html>', 'EPWA', now), null)
})
test('only pick nearby stations', () => {
  assert.equal(closest(52.22, 21.02), 'EPWA')
  assert.equal(closest(50.06, 19.94), 'EPKK')
  assert.equal(closest(0, 0), null)
})
test('local phone clock without geolocation', () => {
  assert.deepEqual(
    [3, 5, 12, 19, 21].map((hour) => lightAt(new Date(2026, 5, 1, hour))),
    ['night', 'dusk', 'day', 'dusk', 'night'],
  )
})
test('Warsaw winter and summer daylight differ at 16 UTC', () => {
  assert.equal(lightAt(new Date('2026-06-20T16:00:00Z'), 'EPWA'), 'day')
  assert.equal(lightAt(new Date('2026-12-20T16:00:00Z'), 'EPWA'), 'night')
})
