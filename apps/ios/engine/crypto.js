// SHA-256 as node:crypto gives it, for the names of derived files: the page's own digest cannot be waited on.
const K = new Uint32Array(64)
const H = new Uint32Array(8)
for (let n = 2, i = 0; i < 64; n++) {
  let prime = true
  for (let d = 2; d * d <= n; d++) if (n % d === 0) { prime = false; break }
  if (!prime) continue
  const part = (x) => Math.floor((x - Math.floor(x)) * 2 ** 32)
  if (i < 8) H[i] = part(Math.sqrt(n))
  K[i++] = part(Math.cbrt(n))
}
const utf8 = new TextEncoder()
export const createHash = (kind) => {
  if (kind !== 'sha256') throw new Error(`no ${kind} here`)
  const h = H.slice()
  const w = new Uint32Array(64)
  const held = new Uint8Array(64)
  let n = 0
  let length = 0
  const block = (b, at) => {
    for (let i = 0; i < 16; i++) w[i] = (b[at + 4 * i] << 24) | (b[at + 4 * i + 1] << 16) | (b[at + 4 * i + 2] << 8) | b[at + 4 * i + 3]
    for (let i = 16; i < 64; i++) {
      const x = w[i - 15]
      const y = w[i - 2]
      w[i] = (w[i - 16] + w[i - 7] + (((x >>> 7) | (x << 25)) ^ ((x >>> 18) | (x << 14)) ^ (x >>> 3)) + (((y >>> 17) | (y << 15)) ^ ((y >>> 19) | (y << 13)) ^ (y >>> 10))) | 0
    }
    let [a, b1, c, d, e, f, g, z] = h
    for (let i = 0; i < 64; i++) {
      const s = (z + (((e >>> 6) | (e << 26)) ^ ((e >>> 11) | (e << 21)) ^ ((e >>> 25) | (e << 7))) + ((e & f) ^ (~e & g)) + K[i] + w[i]) | 0
      const t = ((((a >>> 2) | (a << 30)) ^ ((a >>> 13) | (a << 19)) ^ ((a >>> 22) | (a << 10))) + ((a & b1) ^ (a & c) ^ (b1 & c))) | 0
      z = g; g = f; f = e; e = (d + s) | 0; d = c; c = b1; b1 = a; a = (s + t) | 0
    }
    h[0] += a; h[1] += b1; h[2] += c; h[3] += d; h[4] += e; h[5] += f; h[6] += g; h[7] += z
  }
  const hash = {
    update(data) {
      const b = typeof data === 'string' ? utf8.encode(data) : new Uint8Array(data.buffer ?? data, data.byteOffset ?? 0, data.byteLength)
      length += b.length
      let at = 0
      while (at < b.length) {
        if (n === 0 && b.length - at >= 64) { block(b, at); at += 64; continue }
        const take = Math.min(64 - n, b.length - at)
        held.set(b.subarray(at, at + take), n)
        n += take; at += take
        if (n === 64) { block(held, 0); n = 0 }
      }
      return hash
    },
    digest(as) {
      const end = new Uint8Array(n < 56 ? 64 : 128)
      end.set(held.subarray(0, n)); end[n] = 0x80
      const view = new DataView(end.buffer)
      view.setUint32(end.length - 8, Math.floor(length / 2 ** 29)); view.setUint32(end.length - 4, (length * 8) >>> 0)
      for (let at = 0; at < end.length; at += 64) block(end, at)
      if (as !== 'hex') throw new Error('hex only')
      return Array.from(h, (x) => x.toString(16).padStart(8, '0')).join('')
    },
  }
  return hash
}
