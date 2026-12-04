// usage: node render.mjs in.svg out.png [size]
import { createRequire } from 'module'; const { chromium } = createRequire(import.meta.url)('playwright');
import fs from 'fs';
const [,, inp, out, size='1254'] = process.argv;
const svg = fs.readFileSync(inp, 'utf8');
const b = await chromium.launch(); const p = await b.newPage({ viewport: { width: +size, height: +size } });
await p.setContent(`<html><body style="margin:0;background:#0d1a2b">${svg.replace('<svg ', `<svg width="${size}" height="${size}" `)}</body></html>`);
await p.screenshot({ path: out, omitBackground: false }); await b.close();
