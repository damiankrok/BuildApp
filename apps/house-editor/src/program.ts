/**
 * The house editor as a program: one JSON request per line on `--control-fd` (stdin without it), one JSON reply per line
 * on `--events-fd` (stdout without it), each carrying its request's `id`, in the order asked. The first line out is
 * `{"ready":true,"protocol":1}`. It lives until its input ends; a request it cannot answer is answered `INTERNAL`.
 *
 *   --program <hash>   which build this is (the manifest's hash of the bundle): the derived files of another build are
 *                      derived again at OPEN
 */
import { writeSync } from 'node:fs'
import { Socket } from 'node:net'
import { HouseEditorEngine, type EditReply, type EditRequest } from '@buildapp/editing'

export const PROTOCOL = 1

const PAUSE = new Int32Array(new SharedArrayBuffer(4))

/** Whole lines to the app's descriptor, which stays the app's: closing it is how the app learns the program is over. */
function sinkOf(fd: number | null): (line: unknown) => void {
  if (fd === null) return (line) => void process.stdout.write(`${JSON.stringify(line)}\n`)
  return (line) => {
    const bytes = Buffer.from(`${JSON.stringify(line)}\n`, 'utf8')
    let at = 0
    while (at < bytes.length) {
      try {
        at += writeSync(fd, bytes, at, bytes.length - at)
      } catch (error) {
        if ((error as NodeJS.ErrnoException).code !== 'EAGAIN') throw error
        Atomics.wait(PAUSE, 0, 0, 2)
      }
    }
  }
}

const argument = (argv: readonly string[], name: string): string | undefined => {
  const i = argv.indexOf(name)
  return i >= 0 ? argv[i + 1] : undefined
}

const descriptor = (argv: readonly string[], name: string): number | null => {
  const text = argument(argv, name)
  if (text === undefined) return null
  const fd = Number(text)
  if (!Number.isInteger(fd) || fd < 0) throw new Error(`${name} takes a file descriptor, not ${text}`)
  return fd
}

/** Runs until the input ends; 0 then, 2 when the arguments cannot be used, 3 when a pipe breaks. */
export async function runProgram(argv: readonly string[]): Promise<number> {
  let emit: (line: unknown) => void
  let input: NodeJS.ReadableStream
  try {
    emit = sinkOf(descriptor(argv, '--events-fd'))
    const control = descriptor(argv, '--control-fd')
    input = control === null ? process.stdin : new Socket({ fd: control, readable: true, writable: false })
  } catch (error) {
    process.stderr.write(`house editor: ${String(error)}\n`)
    return 2
  }
  const engine = new HouseEditorEngine(argument(argv, '--program') ?? 'source')
  emit({ ready: true, protocol: PROTOCOL })

  const answer = (line: string): void => {
    if (line.trim() === '') return
    let id = -1
    let reply: EditReply
    try {
      const request = JSON.parse(line) as EditRequest
      if (Number.isInteger(request?.id)) id = request.id
      reply = engine.handle(request)
    } catch (error) {
      process.stderr.write(`house editor: ${(error as Error)?.stack ?? String(error)}\n`)
      reply = { id, ok: false, refusal: { code: 'INTERNAL' } }
    }
    emit(reply)
  }

  return await new Promise<number>((resolve) => {
    // lines are cut on bytes: a character split between two chunks is whole again once its line is
    let rest: Buffer = Buffer.alloc(0)
    let over = false
    const finish = (code: number): void => {
      if (over) return
      over = true
      resolve(code)
    }
    input.on('data', (chunk: Buffer | string) => {
      rest = Buffer.concat([rest, typeof chunk === 'string' ? Buffer.from(chunk, 'utf8') : chunk])
      try {
        for (let end = rest.indexOf(10); end >= 0; end = rest.indexOf(10)) {
          const line = rest.subarray(0, end).toString('utf8')
          rest = rest.subarray(end + 1)
          answer(line)
        }
      } catch (error) {
        // the app is gone: nobody to answer
        process.stderr.write(`house editor: ${String(error)}\n`)
        finish(3)
      }
    })
    input.on('end', () => {
      try {
        if (rest.length > 0) answer(rest.toString('utf8'))
        finish(0)
      } catch {
        finish(3)
      }
    })
    input.on('error', (error) => {
      process.stderr.write(`house editor: ${String(error)}\n`)
      finish(3)
    })
  })
}
