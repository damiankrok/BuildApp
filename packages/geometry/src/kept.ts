/**
 * What the compiler worked out for a record is kept with the record (1439). While a house is edited it is compiled again
 * at every move of a finger, and all but a few of its things are as they were: those are not worked out again. An answer
 * is given out again only for the same record under the same circumstances, word for word, so a scene is what it would
 * have been without this. It is read by everyone and changed by nobody.
 */
const answers = new WeakMap<object, Map<string, { on: string; value: unknown }[]>>()
/** The house that stands, the one under the finger and the one before that. */
const KEPT = 3

export function keptFor<T>(of: object, what: string, on: string, make: () => T): T {
  let own = answers.get(of)
  if (!own) answers.set(of, (own = new Map()))
  let list = own.get(what)
  if (!list) own.set(what, (list = []))
  const at = list.findIndex((a) => a.on === on)
  if (at >= 0) {
    const [known] = list.splice(at, 1)
    list.unshift(known)
    return known.value as T
  }
  const value = make()
  list.unshift({ on, value })
  if (list.length > KEPT) list.pop()
  return value
}

const tags = new WeakMap<object, number>()
let next = 1
/** A word that is the same for the same record and for no other. */
export function tagOf(record: object): number {
  const known = tags.get(record)
  if (known !== undefined) return known
  tags.set(record, next)
  return next++
}
export const tagsOf = (records: readonly object[]): string => records.map(tagOf).join(',')
