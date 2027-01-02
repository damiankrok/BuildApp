// The engine's few file calls, asked of the app around the page: a prompt is the one question a page can wait on.
const ask = (...question) => {
  const answer = globalThis.prompt(JSON.stringify(question))
  if (typeof answer !== 'string' || answer[0] !== '+') throw new Error(answer ? answer.slice(1) : 'no answer')
  return answer.slice(1)
}
export const existsSync = (path) => ask('has', path) === '1'
export const readFileSync = (path, encoding) => encoding ? ask('read', path) : Uint8Array.from(atob(ask('bytes', path)), (c) => c.charCodeAt(0))
export const writeFileSync = (path, text) => void ask('write', path, String(text))
export const mkdirSync = (path) => void ask('folder', path)
export const renameSync = (from, to) => void ask('move', from, to)
export const rmSync = (path) => void ask('drop', path)
