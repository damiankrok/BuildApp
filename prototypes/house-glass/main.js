import { createScene } from './scene.js'
import { stations, closest, observation, lifetime, lightAt } from './weather.mjs'
import { ic, $, bt, btn, line, drop, arr } from './icons.js'

const levels = ['Cały dom', 'Parter', 'Poddasze']
const names = [
  ['Garaż', 'Pokój', 'Wiatrołap', 'Kotłownia', 'Salon z kuchnią', 'Łazienka', 'Spiżarnia'],
  ['Pokój frontowy', 'Pralnia', 'Korytarz', 'Łazienka', 'Pokój prawy', 'Pokój lewy'],
]
const categories = ['Podłogi', 'Elektryka', 'Malowanie']
const colors = ['#ffad61', '#53d4b0', '#bb9af8']
const modes = { model: 'Model', film: 'Kinowy', clay: 'Makieta' }
const phases = { day: 'Dzień', dusk: 'Zmierzch', night: 'Noc', auto: 'Telefon' }
const conditions = { clear: 'Pogodnie', cloud: 'Chmury', rain: 'Deszcz', snow: 'Śnieg', fog: 'Mgła' }
const symbols = { day: 'sun', dusk: 'dusk', night: 'moon', auto: 'clock' }
const state = { level: 0, room: -1, period: 'dusk', condition: 'clear', mode: 'film', motion: true }
let statistics = false,
  sheet = '',
  phase = 'dusk',
  sky = 'clear',
  code = '',
  report = null,
  error = '',
  locating = false,
  fetching = false,
  lastFetch = 0,
  request = 0,
  scene
const expenses = []
const fmt = new Intl.NumberFormat('pl-PL', { minimumFractionDigits: 0, maximumFractionDigits: 2 })
const money = (n) => fmt.format(n).replace(/^(\d)(\d{3})(?=,|$)/, '$1 $2') + ' zł'
const roomValues = (i, l = state.level) =>
  [1200 + i * 310, 800 + i * 190, 460 + i * 75].map(
    (n, c) =>
      n +
      expenses.reduce((sum, e) => sum + (e.room === i && e.level === l && e.cat === c ? e.amount : 0), 0),
  )
const sum = (arr) => arr.reduce((a, b) => a + b, 0)
const total = (l = state.level, i = state.room) =>
  i >= 0
    ? sum(roomValues(i, l))
    : [326880, 120795, 65585][l] + sum(expenses.filter((e) => !l || e.level === l).map((e) => e.amount))
const percent = (n, t) =>
  n * 2000 < t
    ? '&lt;0,1%'
    : n !== t && n * 2000 > t * 1999
      ? '&gt;99,9%'
      : fmt.format(Math.round((n * 1000) / t) / 10) + '%'
const choice = (action, label, on) => bt(action, label, on ? 'picked' : '')
const iconWeather = () => (state.condition === 'clear' ? symbols[state.period] : state.condition)
const badge = () =>
  code
    ? report
      ? stations[code][0]
      : fetching
        ? 'Pomiar…'
        : 'Brak danych'
    : state.condition === 'clear'
      ? phases[state.period]
      : conditions[state.condition]
function home() {
  return (
    '<header id="top">' +
    bt(
      'looks',
      '<img alt="" src="' +
        BRAND +
        '"><span><strong>Marcówki ' +
        drop +
        '</strong><small>' +
        modes[state.mode] +
        ' · Demo</small></span>',
      'brand',
      'Marcówki · wygląd domu',
    ) +
    '<div class="tools">' +
    (state.mode === 'film'
      ? bt(
          'weather',
          ic(iconWeather()) + '<span>' + badge() + '</span>',
          'glass weather',
          'Pogoda i pora dnia',
        )
      : '') +
    btn('fit', 'fit', 'Wyśrodkuj dom', 'glass') +
    '</div></header>' +
    '<section class="bottom" id="bottom"><div class="glass home">' +
    bt(
      'stats',
      '<span><small>Wydano · przykład</small><strong>' + money(total(0, -1)) + '</strong></span>' + arr,
      'spent',
    ) +
    bt('add', ic('plus') + 'Dodaj koszt', 'primary') +
    '<div class="homeNav">' +
    bt('levels', ic('layers') + 'Widok') +
    bt('stats', ic('chart') + 'Statystyki') +
    '</div></div></section>'
  )
}
function breakdown(title, amount, action) {
  const body = '<span>' + title + '</span><b>' + money(amount) + '</b>' + (action ? arr : '')
  return action ? bt(action, body, 'line') : '<div class="line">' + body + '</div>'
}
function stats() {
  const { level: l, room: i } = state,
    room = i >= 0,
    t = total()
  const top =
    '<header id="top" class="stats">' +
    btn('back', room || l ? 'back' : 'close', room || l ? 'Wróć' : 'Zamknij statystyki', 'glass') +
    '<div class="glass tabs">' +
    levels.map((n, j) => choice('level-' + j, n, l === j)).join('') +
    '</div></header>'
  let body = ''
  if (room) {
    body =
      '<div class="title">' +
      btn('prev', 'left', 'Poprzedni pokój') +
      bt('rooms', names[l - 1][i] + drop) +
      btn('next', 'right', 'Następny pokój') +
      '</div>' +
      '<div class="headline"><small>Wydano · przykład</small><strong>' +
      money(t) +
      '</strong></div>' +
      roomValues(i)
        .map((v, j) =>
          bt(
            'entry-' + j,
            '<i style="background:' +
              colors[j] +
              '"></i><span>' +
              categories[j] +
              '</span><small>' +
              percent(v, t) +
              '</small><b>' +
              money(v) +
              '</b>' +
              arr,
            'line cost',
          ),
        )
        .join('')
  } else {
    const shared = [140500, 91500, 42200][l]
    body =
      '<div class="headline"><div><small>Dane przykładowe</small><strong>' +
      levels[l] +
      '</strong></div><strong>' +
      money(t) +
      '</strong></div>' +
      '<div class="split"><i style="width:' +
      (100 * shared) / t +
      '%"></i></div>' +
      breakdown(l ? 'Wspólne dla piętra' : 'Wspólne dla domu', shared, 'shared') +
      (l
        ? breakdown(names[l - 1].length + ' pomieszczeń', t - shared, 'rooms')
        : breakdown('Parter', total(1, -1), 'level-1') + breakdown('Poddasze', total(2, -1), 'level-2'))
  }
  return (
    top +
    '<section class="bottom" id="bottom">' +
    (l && !room ? '<div class="tip">Dotknij podłogi lub wybierz pokój z listy</div>' : '') +
    '<div class="glass info">' +
    body +
    '<footer>' +
    bt(
      room ? 'rooms' : l ? 'level-0' : 'levels',
      ic(room ? 'list' : 'layers') + (room ? 'Pokoje' : l ? 'Cały dom' : 'Widok'),
    ) +
    bt('add', ic('plus') + 'Dodaj koszt') +
    btn('exit', 'home', 'Wróć do domu') +
    '</footer></div></section>'
  )
}
function project(points, done) {
  if (!done || !statistics || !state.level) {
    $('pins').replaceChildren()
    return
  }
  const i = state.room,
    w = $('canvas').clientWidth
  if (i < 0) {
    const pins = points.map(([x, y], j) => {
      const tight = points.some(([x1, y1], k) => k !== j && Math.abs(x1 - x) < 72 && Math.abs(y1 - y) < 37)
      const txt = money(total(state.level, j))
      return (
        '<div class="pin" style="left:' +
        x +
        'px;top:' +
        y +
        'px">' +
        bt(
          'room-' + j,
          '<span>' + (tight ? '' : txt) + '</span>',
          tight ? 'dot' : '',
          names[state.level - 1][j] + ' · ' + txt,
        ) +
        '</div>'
      )
    })
    $('pins').innerHTML = pins.join('')
    return
  }
  const [x, y] = points[i],
    values = roomValues(i),
    t = sum(values)
  const r = Math.min(
    w * 0.144,
    ($('bottom').getBoundingClientRect().top - $('top').getBoundingClientRect().bottom) * 0.168,
    70,
  )
  // Centre the largest category on the right so labels never share a slot.
  const lead = values.indexOf(Math.max(...values))
  let cursor = (-Math.PI * values[lead]) / t,
    ring = '',
    leaders = '',
    labels = ''
  const size = Math.max(42, r)
  for (let slot = 0; slot < 3; slot++) {
    const j = (lead + slot) % 3,
      v = values[j]
    const a = cursor + (Math.PI * v) / t,
      b = cursor + (2 * Math.PI * v) / t
    const gap = Math.min(0.015, (b - cursor) * 0.06)
    const p = (k) => [Math.cos(k) * size, Math.sin(k) * size]
    ring +=
      '<path d="M' +
      p(cursor + gap) +
      ' A' +
      size +
      ',' +
      size +
      ' 0 ' +
      (b - cursor - 2 * gap > Math.PI ? 1 : 0) +
      ' 1 ' +
      p(b - gap) +
      '" fill="none" stroke="' +
      colors[j] +
      '" stroke-width="' +
      size * 0.39 +
      '"/>'
    const sign = Math.cos(a) >= 0 ? 1 : -1
    const start = p(a).map((v) => v * 1.12)
    const dx = sign * Math.min(w / 2 - 48, size * 1.52 + 17)
    const dy = (slot === 0 ? 0.38 : slot === 1 ? 0.93 : -1.19) * size
    leaders +=
      '<path d="M' +
      start +
      ' L' +
      [start[0] * 1.17, start[1] * 1.17] +
      ' H' +
      dx +
      ' V' +
      dy +
      '" stroke="#253b3e" stroke-width="1.25" fill="none"/><circle cx="' +
      start[0] +
      '" cy="' +
      start[1] +
      '" r="3" fill="' +
      colors[j] +
      '" stroke="#173438"/>'
    labels +=
      '<div class="callout" style="left:' +
      dx +
      'px;top:' +
      dy +
      'px">' +
      bt('entry-' + j, '<b>' + percent(v, t) + '</b>' + categories[j]) +
      '</div>'
    cursor = b
  }
  $('pins').innerHTML =
    '<div class="origin" style="left:' +
    x +
    'px;top:' +
    y +
    'px"><svg width="1" height="1" overflow="visible">' +
    ring +
    leaders +
    '</svg>' +
    labels +
    '</div>'
}
function bounds() {
  const top = $('top').getBoundingClientRect().bottom
  const frame =
    !statistics && ['looks', 'weather'].includes(sheet) ? document.querySelector('.sheet') : null
  const bottom = (frame || $('bottom')).getBoundingClientRect().top
  return { top, bottom }
}
function render(animate = false) {
  const film = state.mode === 'film' && !state.level
  const stage = $('stage')
  stage.dataset.phase = film ? state.period : state.level ? 'plan' : 'day'
  stage.dataset.sky = film ? state.condition : 'clear'
  stage.classList.toggle('dark', film && state.period !== 'day')
  $('ui').innerHTML = statistics ? stats() : home()
  $('pins').replaceChildren()
  scene.setView(state, bounds(), animate)
}
const help = (t) => '<p>' + t + '</p>'
function weatherSheet() {
  const stationOptions = Object.entries(stations)
    .sort((a, b) => a[1][0].localeCompare(b[1][0], 'pl'))
    .map(
      ([id, [label]]) =>
        '<option value="' + id + '" ' + (id === code ? 'selected' : '') + '>' + label + '</option>',
    )
    .join('')
  const status =
    error ||
    (locating
      ? 'Szukam stacji…'
      : fetching
        ? 'Pobieram obserwację…'
        : report
          ? stations[code][0] +
            ' · ' +
            conditions[report.weather] +
            ' · pomiar ' +
            new Date(report.time).toLocaleTimeString('pl-PL', { hour: '2-digit', minute: '2-digit' })
          : 'Wybierz stację, żeby włączyć aktualną pogodę.')
  return (
    '<h3>Światło</h3><div class="choices">' +
    Object.entries(phases)
      .map(([k, v]) => choice('time-' + k, ic(symbols[k]) + v, phase === k))
      .join('') +
    '</div>' +
    '<h3>Podgląd pogody</h3><div class="choices">' +
    Object.entries(conditions)
      .map(([k, v]) => choice('sky-' + k, ic(k === 'clear' ? 'sun' : k) + v, !code && sky === k))
      .join('') +
    '</div>' +
    '<h3>Pogoda ze stacji · Polska</h3><div class="actions"><select id="station" aria-label="Stacja w Polsce"><option value="">Bez stacji</option>' +
    stationOptions +
    '</select>' +
    bt('locate', ic('locate') + 'W pobliżu', 'primary') +
    '</div>' +
    '<div class="note" role="status">' +
    status +
    '</div>' +
    help(
      '„Telefon” korzysta z zegara. Lokalizacja tylko raz wybiera stację do 100 km. Wysyłamy jedynie kod stacji do NOAA.',
    )
  )
}
function sheetBody() {
  const { level: l, room: i } = state
  if (sheet === 'weather') return ['Pogoda i pora dnia', weatherSheet()]
  if (sheet === 'looks')
    return [
      'Wygląd domu',
      '<div class="choices modes">' +
        Object.entries(modes)
          .map(([k, v]) =>
            choice(
              'mode-' + k,
              ic(k === 'model' ? 'home' : k === 'film' ? 'moon' : 'layers') + v,
              state.mode === k,
            ),
          )
          .join('') +
        '</div>' +
        (state.mode === 'film'
          ? line('weather', iconWeather(), 'Pogoda i pora dnia', '<small>' + badge() + '</small>')
          : '') +
        line(
          'motion',
          'settings',
          'Ruch w tle',
          '<i class="toggle ' + (state.motion ? 'on' : '') + '"></i>',
          false,
        ) +
        line('levels', 'layers', 'Kondygnacje') +
        help('Model pokazowy Marcówek. Zmiany w tym prototypie znikną po jego zamknięciu.'),
    ]
  if (sheet === 'levels')
    return [
      'Widok domu',
      levels
        .map((n, j) => line('level-' + j, j ? 'layers' : 'home', n, l === j ? ic('check') : '', false))
        .join('') + help('Wybierz kondygnację, a potem dotknij podłogi pokoju, żeby zobaczyć jego koszty.'),
    ]
  if (sheet === 'rooms')
    return [
      levels[l] + ' · pomieszczenia',
      names[l - 1].map((n, j) => line('room-' + j, j === i ? 'check' : '', n, money(total(l, j)))).join(''),
    ]
  if (sheet === 'shared') {
    const values = l ? (l === 1 ? [58600, 32900] : [26800, 15400]) : [71800, 54200, 14500]
    const labels = l ? ['Ściany', 'Okna, drzwi i brama'] : ['Dach', 'Stan zero i fundamenty', 'Projekt']
    return [
      'Wspólne koszty',
      values.map((v, j) => breakdown(labels[j], v)).join('') +
        help(
          'Te kwoty dotyczą ' +
            (l ? 'całej kondygnacji' : 'całego domu') +
            ' i nie są przypisane do pojedynczych pokoi.',
        ),
    ]
  }
  if (sheet.startsWith('entry-')) {
    const c = +sheet.slice(-1),
      items = expenses
        .map((e, j) => ({ ...e, j }))
        .filter((e) => e.cat === c && e.level === l && e.room === i)
    const base = roomValues(i)[c] - sum(items.map((e) => e.amount))
    return [
      categories[c],
      help(names[l - 1][i] + ' · ' + levels[l]) +
        breakdown('Wpis przykładowy', base) +
        items.map((e) => breakdown('Twój wpis', e.amount, 'edit-' + e.j)).join('') +
        bt('add-' + c, ic('plus') + 'Dodaj koszt', 'primary wide'),
    ]
  }
  const edit = sheet.startsWith('edit'),
    expense = edit ? expenses[+sheet.split('-')[1]] : null,
    cat = expense?.cat ?? Number(sheet.split('-')[1] || 0)
  const options = names
    .map(
      (row, k) =>
        '<optgroup label="' +
        levels[k + 1] +
        '">' +
        row
          .map(
            (n, j) =>
              '<option value="' +
              (k + 1) +
              '-' +
              j +
              '" ' +
              ((expense?.level ?? (l || 1)) === k + 1 && (expense?.room ?? (i >= 0 ? i : 4)) === j
                ? 'selected'
                : '') +
              '>' +
              n +
              '</option>',
          )
          .join('') +
        '</optgroup>',
    )
    .join('')
  return [
    edit ? 'Edytuj koszt' : 'Dodaj koszt',
    '<form id="cost"><label>Kwota w zł<input id="amount" inputmode="decimal" maxlength="10" placeholder="0,00" required value="' +
      (expense ? expense.amount.toFixed(2).replace('.', ',') : '') +
      '"></label><label>Pomieszczenie<select id="where">' +
      options +
      '</select></label><label>Kategoria<select id="category">' +
      categories
        .map((n, j) => '<option value="' + j + '" ' + (j === cat ? 'selected' : '') + '>' + n + '</option>')
        .join('') +
      '</select></label>' +
      help('Wpis próbny zostanie tylko do zamknięcia prototypu.') +
      '<button type="submit" class="primary wide">Zapisz koszt</button></form>',
  ]
}

function modal(next) {
  sheet = next
  $('stage').classList.toggle('preview', !statistics && ['looks', 'weather'].includes(sheet))
  $('ui').inert = $('pins').inert = !!sheet
  if (!sheet) {
    $('modal').replaceChildren()
    scene.reframe(bounds())
    return
  }
  const [title, content] = sheetBody()
  $('modal').innerHTML =
    '<div class="veil"></div><section role="dialog" aria-modal="true" aria-label="' +
    title +
    '" class="glass sheet"><div class="handle"></div><div class="headline"><strong>' +
    title +
    '</strong>' +
    btn('dismiss', 'close', 'Zamknij') +
    '</div>' +
    content +
    '</section>'
  scene.reframe(bounds())
}
function navigate(l, i = -1, statsView = true) {
  if (sheet) modal('')
  state.level = l
  state.room = i
  statistics = statsView
  render(true)
}
function back() {
  if (sheet) modal('')
  else if (statistics) state.room >= 0 ? navigate(state.level) : navigate(0, -1, state.level > 0)
  else return false
  return true
}
window.backFromScene = back
document.addEventListener('keydown', (e) => {
  if (e.key === 'Escape') back()
})
document.addEventListener('click', (e) => {
  if (e.target.classList.contains('veil')) return modal('')
  const a = e.target.closest('button')?.dataset.go
  if (!a) return
  const [action, value] = a.split('-')
  switch (action) {
    case 'back':
      return back()
    case 'dismiss':
      return modal('')
    case 'exit':
      return navigate(0, -1, false)
    case 'stats':
      return navigate(0)
    case 'fit':
      return scene.fit(bounds())
    case 'level':
      return navigate(+value, -1, !!+value || statistics)
    case 'room':
      return navigate(state.level, +value)
    case 'prev':
    case 'next': {
      const n = names[state.level - 1].length
      return navigate(state.level, (state.room + (a === 'prev' ? -1 : 1) + n) % n)
    }
    case 'mode':
      state.mode = value
      refresh()
      tick()
      return
    case 'motion':
      state.motion = !state.motion
      render()
      return modal('looks')
    case 'sky':
      sky = value
      selectStation('')
      return
    case 'time':
      phase = value
      return refresh()
    case 'locate':
      return locate()
    default:
      return modal(a)
  }
})
document.addEventListener('submit', (e) => {
  e.preventDefault()
  const str = $('amount').value.trim().replace(',', '.')
  if (!/^\d{1,7}(?:\.\d{1,2})?$/.test(str) || +str <= 0) {
    $('amount').setCustomValidity('Wpisz kwotę od 0,01 do 9 999 999,99 zł.')
    $('amount').reportValidity()
    $('amount').oninput = () => $('amount').setCustomValidity('')
    return
  }
  const [l, i] = $('where').value.split('-').map(Number)
  const idx = sheet.startsWith('edit-') ? +sheet.split('-')[1] : expenses.length
  expenses[idx] = { level: l, room: i, cat: +$('category').value, amount: +str }
  navigate(l, i)
})
document.addEventListener('change', (e) => {
  if (e.target.id === 'station') selectStation(e.target.value)
})
function refresh() {
  if (report && Date.now() - report.time > lifetime) {
    report = null
    error = 'Pomiar jest nieaktualny. Widok bez danych o pogodzie.'
  }
  state.period = phase === 'auto' ? lightAt(new Date(), code) : phase
  state.condition = code ? report?.weather || 'cloud' : sky
  render()
  if (sheet === 'weather' || sheet === 'looks') modal(sheet)
}
async function loadReport() {
  const id = ++request
  fetching = true
  error = ''
  lastFetch = Date.now()
  refresh()
  const controller = new AbortController(),
    timeout = setTimeout(() => controller.abort(), 9000)
  try {
    const response = await fetch('/metar/' + code + '.TXT', {
      signal: controller.signal,
      cache: 'no-store',
      credentials: 'same-origin',
    })
    if (!response.ok) throw Error()
    const raw = await response.text()
    if (id !== request) return
    report = observation(raw, code)
    if (!report) error = 'Brak aktualnego pomiaru. Widok bez danych o pogodzie.'
  } catch {
    if (id !== request) return
    error = report
      ? 'Brak połączenia. Pokazuję poprzedni pomiar.'
      : 'Nie udało się pobrać pogody. Wybierz podgląd ręczny.'
  } finally {
    clearTimeout(timeout)
    if (id === request) {
      fetching = false
      refresh()
    }
  }
}
function selectStation(next) {
  request++
  locating = false
  error = ''
  code = next
  report = null
  fetching = false
  if (code) {
    phase = 'auto'
    loadReport()
  } else refresh()
}
function locationResponse(lat, lon) {
  if (!locating) return
  locating = false
  const next = lat == null ? null : closest(lat, lon)
  if (next) return selectStation(next)
  error =
    lat == null
      ? 'Lokalizacja niedostępna. Wybierz miasto z listy.'
      : 'Brak stacji w promieniu 100 km. Wybierz miasto z listy.'
  refresh()
}
window.locationResponse = locationResponse
function locate() {
  if (locating) return
  locating = true
  error = ''
  refresh()
  if (window.Phone) return window.Phone.locate()
  if (navigator.geolocation)
    navigator.geolocation.getCurrentPosition(
      (p) => locationResponse(p.coords.latitude, p.coords.longitude),
      () => locationResponse(null),
      { enableHighAccuracy: false, timeout: 12000, maximumAge: 900000 },
    )
  else locationResponse(null)
}
function tick() {
  if (document.hidden || state.mode !== 'film') return
  if (code && !fetching && Date.now() - lastFetch >= 20 * 60000) return loadReport()
  if (
    (phase === 'auto' && state.period !== lightAt(new Date(), code)) ||
    (report && Date.now() - report.time > lifetime)
  )
    refresh()
}
document.addEventListener('visibilitychange', tick)
setInterval(tick, 60000)
try {
  scene = createScene($('canvas'), project, (i) => navigate(state.level, i))
  render()
  document.fonts.ready.then(() => render())
  window.addEventListener('resize', () => render())
} catch (e) {
  $('status').textContent = 'Nie można uruchomić sceny 3D. Włącz WebGL 2 lub zaktualizuj przeglądarkę.'
  console.error(e)
}
