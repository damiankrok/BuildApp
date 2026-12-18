// Stations are public airports, never the user's position.
export const stations = {
  EPWA: ['Warszawa', 52.17, 20.97],
  EPKK: ['Kraków', 50.08, 19.78],
  EPGD: ['Gdańsk', 54.38, 18.47],
  EPWR: ['Wrocław', 51.1, 16.89],
  EPPO: ['Poznań', 52.42, 16.83],
  EPKT: ['Katowice', 50.47, 19.08],
  EPLL: ['Łódź', 51.72, 19.4],
  EPLB: ['Lublin', 51.24, 22.71],
  EPRZ: ['Rzeszów', 50.11, 22.02],
  EPSC: ['Szczecin', 53.58, 14.9],
  EPBY: ['Bydgoszcz', 53.1, 17.98],
  EPSY: ['Olsztyn', 53.48, 20.94],
  EPZG: ['Zielona Góra', 52.14, 15.8],
  EPRA: ['Radom', 51.39, 21.21],
  EPMO: ['Modlin', 52.45, 20.65],
}
const rad = Math.PI / 180
export function closest(lat, lon) {
  let nearest = null,
    limit = 100
  for (const [code, [, y, x]] of Object.entries(stations)) {
    const h =
      Math.sin(((y - lat) * rad) / 2) ** 2 +
      Math.cos(lat * rad) * Math.cos(y * rad) * Math.sin(((x - lon) * rad) / 2) ** 2
    const distance = 12742 * Math.asin(Math.sqrt(h))
    if (distance < limit) {
      nearest = code
      limit = distance
    }
  }
  return nearest
}
// Time-only mode uses the local clock. With an airport, approximate the
// altitude of the sun at that station. UTC avoids DST discontinuities.
export function lightAt(date, code) {
  if (!code) {
    const hour = date.getHours() + date.getMinutes() / 60
    return hour >= 7 && hour < 18 ? 'day' : hour >= 20 || hour < 5 ? 'night' : 'dusk'
  }
  const [, lat, lon] = stations[code]
  const day = (date - Date.UTC(date.getUTCFullYear(), 0, 1)) / 86400000
  const gamma = ((2 * Math.PI) / 365) * (day - 0.5)
  const dec =
    0.006918 -
    0.399912 * Math.cos(gamma) +
    0.070257 * Math.sin(gamma) -
    0.006758 * Math.cos(2 * gamma) +
    0.000907 * Math.sin(2 * gamma) -
    0.002697 * Math.cos(3 * gamma) +
    0.00148 * Math.sin(3 * gamma)
  const eq =
    229.18 *
    (0.000075 +
      0.001868 * Math.cos(gamma) -
      0.032077 * Math.sin(gamma) -
      0.014615 * Math.cos(2 * gamma) -
      0.040849 * Math.sin(2 * gamma))
  const angle = ((day % 1) * 360 + lon + eq / 4 - 180) * rad
  const height =
    Math.asin(Math.sin(lat * rad) * Math.sin(dec) + Math.cos(lat * rad) * Math.cos(dec) * Math.cos(angle)) /
    rad
  return height > 6 ? 'day' : height < -6 ? 'night' : 'dusk'
}
export const lifetime = 120 * 60000
export function observation(raw, code, now = Date.now()) {
  const data = raw
    .trim()
    .match(
      /^(\d{4})\/(\d\d)\/(\d\d) (\d\d):(\d\d)\s+(?:(?:METAR|SPECI) )?([A-Z]{4}) (\d\d)(\d\d)(\d\d)Z\s+([^\r\n]+)/,
    )
  if (!data || data[6] !== code || !Object.hasOwn(stations, code)) return null
  const time = Date.UTC(+data[1], data[2] - 1, +data[3], +data[4], +data[5])
  if (
    data[3] + data[4] + data[5] !== data[7] + data[8] + data[9] ||
    now - time > lifetime ||
    time > now + 5 * 60000
  )
    return null
  const tokens = data[10].split(/\b(?:TEMPO|BECMG|RMK|PROB\d\d|NOSIG)\b/)[0].split(/\s+/)
  const has = (re) => tokens.some((t) => re.test(t))
  let weather
  if (has(/^[-+]?(?:SH|TS|FZ|DR|BL)?(?:RA|DZ)?(?:SN|SG|PL|GS|GR)/)) weather = 'snow'
  else if (has(/^[-+]?(?:SH|TS|FZ)?(?:RA|DZ)/)) weather = 'rain'
  else if (has(/^(?:FZ|MI|BC|PR)?(?:BR|FG|HZ)$/)) weather = 'fog'
  else if (has(/^(?:BKN|OVC|VV|TS)/)) weather = 'cloud'
  else if (has(/^(?:FEW|SCT|CAVOK|NSC|SKC|CLR|NCD)/)) weather = 'clear'
  return weather ? { time, weather } : null
}
