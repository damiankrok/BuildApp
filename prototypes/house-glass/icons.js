const icons = {
  down: 'm6 9 6 6 6-6',
  right: 'm9 6 6 6-6 6',
  back: 'M21 12H3m8-8-8 8 8 8',
  close: 'M5 5l14 14M19 5 5 19',
  plus: 'M4 12h16M12 4v16',
  check: 'm4 12 5 5L20 6',
  fit: 'M4 9V4h5m6 0h5v5m0 6v5h-5m-6 0H4v-5',
  layers: 'm2 8 10-5 10 5-10 5zM2 12l10 5 10-5M2 16l10 5 10-5',
  chart: 'M11 3a9 9 0 1 0 10 10H11zM15 2v7h7a9 9 0 0 0-7-7z',
  bars: 'M4 20v-6m7 6V4m7 16V9',
  list: 'M8 5h13M8 12h13M8 19h13M3 5h.3M3 12h.3M3 19h.3',
  scan: 'M3 9V5q0-2 2-2h4M15 3h4q2 0 2 2v4M3 15v4q0 2 2 2h4m6 0h4q2 0 2-2v-4M2 12h20M8 8h8M8 16h6',
  home: 'M2 11 12 2l10 9M5 9v12h14V9M10 21v-7h4v7',
  receipt: 'M5 22V2l3 2 4-2 4 2 3-2v20l-3-2-4 2-4-2-3 2M8 9h8M8 13h8',
  sun: 'M17 12a5 5 0 1 1-10 0 5 5 0 1 1 10 0M12 1v2m0 18v2M1 12h2m18 0h2M4 4l1.5 1.5M20 20l-1.5-1.5M4 20l1.5-1.5M20 4l-1.5 1.5',
  settings:
    'M3 7h3m5 0h10M3 17h10m5 0h3M11 7a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M18 17a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0',
  pin: 'M19 10q0 4-7 12Q5 14 5 10a7 7 0 1 1 14 0M14 10a2 2 0 1 1-4 0 2 2 0 1 1 4 0',
  tag: 'M3 3h9l10 10-9 9L3 12zM9 8a1 1 0 1 1-2 0 1 1 0 1 1 2 0',
  date: 'M4 5h16v16H4zM8 3v4m8-4v4M4 10h16',
  eye: 'M2 12q10-15 20 0-10 15-20 0M15 12a3 3 0 1 1-6 0 3 3 0 1 1 6 0',
  clock: 'M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0M12 7v5l4 2',
  edit: 'M4 20h4L21 7l-4-4L4 16v4M14 6l4 4',
  left: 'm15 6-6 6 6 6',
  grid: 'M3 3h18v18H3zM3 12h18M12 3v18',
}
function ic(k, t = '') {
  return (
    '<svg class="ico ' +
    t +
    '" aria-hidden="true" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.85" stroke-linecap="round" stroke-linejoin="round"><path d="' +
    icons[k] +
    '"/></svg>'
  )
}
const $ = (id) => document.getElementById(id),
  bt = (a, t, c = '', alt = '') =>
    '<button data-go="' +
    a +
    '" class="' +
    c +
    '" ' +
    (alt ? 'aria-label="' + alt + '"' : '') +
    '>' +
    t +
    '</button>',
  btn = (a, k, alt, c = '') => bt(a, ic(k), 'touch round ' + c, alt),
  arr = ic('right', 'mini'),
  drop = ic('down', 'mini')
const line = (a, k, n, end = '', chev = true) =>
  bt(a, (k ? ic(k) : '') + '<span>' + n + '</span>' + end + (chev ? arr : ''), 'line')

Object.assign(icons, {
  moon: 'M20 15a9 9 0 0 1-11-11A9 9 0 1 0 20 15Z',
  dusk: 'M1 17h22M5 21h14M6 17a6 6 0 0 1 12 0M12 3v4M3 8l2 2m16-2-2 2',
  cloud: 'M6 18a4.5 4.5 0 0 1-1-9 7 7 0 0 1 13.6 1A4 4 0 1 1 18 18H6Z',
  rain: 'M4 15a4 4 0 0 1 1-7 7 7 0 0 1 13.6 1A4 4 0 0 1 20 16M8 14l-2 6m7-5-2 6m7-7-2 6',
  snow: 'M12 2v20M3 7l18 10M3 17 21 7M9 4l3 3 3-3M9 20l3-3 3 3M5 5l1 4-4 1M22 14l-4 1 1 4M2 14l4 1-1 4M19 5l-1 4 4 1',
  fog: 'M2 6h13m4 0h3M3 12h3m4 0h11M2 18h14m4 0h2',
  locate: 'M3 10 21 3l-7 18-3-8-8-3Z',
})
export { ic, $, bt, btn, arr, drop, line }
