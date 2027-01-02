// The engine's few file calls, asked of the app around the page: a prompt is the one question a page can wait on.
const ask = (...question) => {
  const answer = globalThis.prompt(JSON.stringify(question))
  if (typeof answer !== 'string' || answer[0] !== '+') throw new Error(answer ? answer.slice(1) : 'no answer')
  return answer.slice(1)
}
export const existsSync = (path) => ask('has', path) === '1'
export const readFileSync = (path, encoding) => encoding ? ask('read', path) : Uint8Array.from(atob(ask('bytes', path)), (c) => c.charCodeAt(0))
// How much one question may hold is the browser's affair: asked once, and a file goes over in pieces of that.
let piece = 0
const room = () => {
  try { return ask('room', 'x'.repeat(1 << 18)) === String(1 << 18) ? 1 << 18 : 1500 } catch { return 1500 }
}
export const writeFileSync = (path, data) => {
  const text = String(data)
  if (text.length > 1500) piece ||= room()
  let at = 0
  do {
    let end = Math.min(text.length, at + (piece || 1500))
    if (end < text.length && (text.charCodeAt(end - 1) & 0xfc00) === 0xd800) end--
    ask(at === 0 ? 'write' : 'more', path, text.slice(at, end))
    at = end
  } while (at < text.length)
}
export const mkdirSync = (path) => void ask('folder', path)
export const renameSync = (from, to) => void ask('move', from, to)
export const rmSync = (path) => void ask('drop', path)
