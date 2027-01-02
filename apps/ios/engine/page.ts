/**
 * The house editor in a page nobody sees: what `apps/house-editor/src/program.ts` is over pipes, here over one call in
 * (`houseEditor(line)`) and one message out. The same engine, the same protocol, one JSON object a line.
 */
import { HouseEditorEngine, type EditReply, type EditRequest } from '@buildapp/editing'

declare const PROGRAM: string
const send = (line: unknown): void => (globalThis as any).webkit.messageHandlers.line.postMessage(JSON.stringify(line))
const engine = new HouseEditorEngine(PROGRAM)

;(globalThis as any).houseEditor = (line: string): void => {
  let id = -1
  let reply: EditReply
  try {
    const request = JSON.parse(line) as EditRequest
    if (Number.isInteger(request?.id)) id = request.id
    reply = engine.handle(request)
  } catch (error) {
    console.error(error)
    reply = { id, ok: false, refusal: { code: 'INTERNAL' } }
  }
  send(reply)
}
send({ ready: true, protocol: 1 })
