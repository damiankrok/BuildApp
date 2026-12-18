// Run from the repository root. No network resources at runtime except
// explicitly selected weather reports. Do not copy model files into git.
const fs = require('node:fs'),
  path = require('node:path')
const out = process.argv[2]
if (!out) throw Error('Provide an output .html path')
const android = 'apps/android/',
  file = (s) => fs.readFileSync(s, 'utf8')
const source = JSON.parse(file(android + 'app/scenes/marcowki-c-v35501.scene.json'))
const model = {
  materials: source.materials.map(({ id, color }) => ({ id, color })),
  meshes: source.scene.meshes.map(({ materialId, positions, part, objectId, levelId }) => ({
    materialId,
    positions: positions.map((x) => +x.toFixed(5)),
    part,
    objectId,
    levelId,
  })),
}
const embed = (type, data) => 'data:' + type + ';base64,' + data.toString('base64')
const logo = embed(
  'image/svg+xml',
  Buffer.from(
    file(android + 'design/brand/buildplan-mark.svg').replace('0 0 1254 1254', '192 207 865 786'),
  ),
)
const css =
  ['regular', 'medium', 'semibold']
    .map((font, i) => {
      const src = embed(
        'font/ttf',
        fs.readFileSync(android + 'app/src/main/res/font/barlow_' + font + '.ttf'),
      )
      return '@font-face{font-family:Barlow;font-weight:' + (400 + i * 100) + ';src:url(' + src + ')}'
    })
    .join('') + file(path.join(__dirname, 'style.css'))
const js = require('esbuild').buildSync({
  entryPoints: [path.join(__dirname, 'main.js')],
  bundle: true,
  write: false,
  target: 'chrome100',
  minify: true,
  legalComments: 'inline',
  define: { HOUSE_MODEL: JSON.stringify(model), BRAND: JSON.stringify(logo) },
}).outputFiles[0].text
const license = file('node_modules/three/LICENSE')
fs.writeFileSync(
  out,
  `<!doctype html><html lang="pl"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta name="theme-color" content="#172635"><title>Marcówki · Dom 3D</title><style>${css}</style></head>
<body><main id="stage"><div id="canvas"></div><div id="pins"></div><div id="ui"></div><div id="modal"></div>
<div role="status" id="status"></div></main><!-- ${license} --><script>${js.replace(/<\/script/gi, '<\\/script')}</script></body></html>`,
)
