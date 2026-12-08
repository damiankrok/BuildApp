/**
 * K1: a house's published room table, as the phone receives it beside a scene — the targets an owner charges a cost
 * to. It comes from the project page's own table (the source package's `publishedRooms`: storey, index, label, area),
 * never from the 3D model: a model room's id is position-derived and moves when the model is regenerated, while the
 * table's storey and number stay. The key is `<STOREY>#<index>` (e.g. `GROUND#4`).
 *
 * Nothing here names a house; the registry (scripts/scenes.ts) says which table belongs to which scene.
 */

export const ROOM_TABLE_SCHEMA = 'buildapp.published-room-table'
export const ROOM_TABLE_VERSION = 1

export type RoomTableRow = { storey: string; index: number; label: string; area: number }

export type SceneRoomTableRoom = { key: string; storey: string; index: number; label: string; areaM2: number }

export type SceneRoomTable = {
  schema: typeof ROOM_TABLE_SCHEMA
  schemaVersion: typeof ROOM_TABLE_VERSION
  /** Where the table was read: a page address and when, as text. */
  source: string
  rooms: SceneRoomTableRoom[]
}

const STOREY_ORDER = ['BASEMENT', 'GROUND', 'UPPER', 'ATTIC'] as const

/** The table in a fixed order (storey from the ground up, then the page's numbering), each row checked. */
export function roomTableOf(source: string, rows: readonly RoomTableRow[]): SceneRoomTable {
  if (source.trim() === '') throw new Error('a room table names its source')
  if (rows.length === 0) throw new Error('a room table has at least one room')
  const rank = (storey: string): number => {
    const i = (STOREY_ORDER as readonly string[]).indexOf(storey)
    if (i < 0) throw new Error(`room table: storey ${storey} is not one a house is divided into`)
    return i
  }
  const rooms = rows.map((r) => {
    if (!Number.isInteger(r.index) || r.index <= 0) throw new Error(`room table: ${r.storey} index ${r.index} is not a positive whole number`)
    if (r.label.trim() === '') throw new Error(`room table: ${r.storey}#${r.index} has no name`)
    if (!Number.isFinite(r.area) || r.area <= 0) throw new Error(`room table: ${r.storey}#${r.index} area ${r.area} is not a positive number`)
    rank(r.storey)
    return { key: `${r.storey}#${r.index}`, storey: r.storey, index: r.index, label: r.label.trim(), areaM2: r.area }
  })
  const keys = new Set<string>()
  for (const r of rooms) {
    if (keys.has(r.key)) throw new Error(`room table: ${r.key} appears twice`)
    keys.add(r.key)
  }
  rooms.sort((a, b) => rank(a.storey) - rank(b.storey) || a.index - b.index)
  return { schema: ROOM_TABLE_SCHEMA, schemaVersion: ROOM_TABLE_VERSION, source: source.trim(), rooms }
}
