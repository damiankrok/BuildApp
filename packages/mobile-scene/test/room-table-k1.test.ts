/**
 * K1 (OWNER, costs): the phone's cost targets come from the project page's room table, not the 3D model. The table
 * reaches the phone as one extra field of the shipped house's index entry; no scene's bytes or hash move.
 */
import { existsSync, readFileSync } from 'node:fs'
import { join } from 'node:path'
import { describe, expect, it } from 'vitest'
import { roomTableOf, type SceneRoomTable } from '../src/rooms.js'
import { ASSET_DIR, SCENES } from '../scripts/scenes.js'

describe('roomTableOf', () => {
  it('keys a room by storey and the page number, sorted from the ground up', () => {
    const t = roomTableOf('page', [
      { storey: 'ATTIC', index: 2, label: 'Pokój', area: 10.25 },
      { storey: 'GROUND', index: 4, label: ' Salon + Jadalnia ', area: 29.52 },
      { storey: 'ATTIC', index: 1, label: 'Korytarz', area: 6.17 },
    ])
    expect(t.rooms.map((r) => r.key)).toEqual(['GROUND#4', 'ATTIC#1', 'ATTIC#2'])
    expect(t.rooms[0].label).toBe('Salon + Jadalnia')
    expect(t.rooms[0].areaM2).toBe(29.52)
  })

  it('refuses a duplicate key, an unknown storey, a missing area or source', () => {
    expect(() => roomTableOf('page', [{ storey: 'GROUND', index: 1, label: 'A', area: 1 }, { storey: 'GROUND', index: 1, label: 'B', area: 2 }])).toThrow(/twice/)
    expect(() => roomTableOf('page', [{ storey: 'ROOF', index: 1, label: 'A', area: 1 }])).toThrow(/storey/)
    expect(() => roomTableOf('page', [{ storey: 'GROUND', index: 1, label: 'A', area: 0 }])).toThrow(/area/)
    expect(() => roomTableOf(' ', [{ storey: 'GROUND', index: 1, label: 'A', area: 1 }])).toThrow(/source/)
    expect(() => roomTableOf('page', [])).toThrow(/at least one/)
  })
})

describe('the shipped room tables', () => {
  it('the house in the app carries its project’s 18 rooms (9 ground, 9 attic); no other scene has a table', () => {
    const withTable = SCENES.filter((s) => s.roomTable)
    expect(withTable.map((s) => s.key)).toEqual(['dom-w-mystkowie'])
    const table = withTable[0].roomTable?.() as SceneRoomTable
    expect(table.rooms).toHaveLength(18)
    expect(table.rooms.filter((r) => r.storey === 'GROUND')).toHaveLength(9)
    expect(table.rooms.find((r) => r.key === 'GROUND#4')).toEqual({ key: 'GROUND#4', storey: 'GROUND', index: 4, label: 'Salon + Jadalnia', areaM2: 29.52 })
    expect(table.rooms.find((r) => r.key === 'ATTIC#9')?.label).toBe('Schody')
  })

  it('reaches the app as one extra field of the index entry, and the scene hash stays', () => {
    const indexPath = join(ASSET_DIR, 'index.json')
    if (!existsSync(indexPath)) return
    const index = JSON.parse(readFileSync(indexPath, 'utf8')) as { key: string; contentHash: string; roomTable?: SceneRoomTable }[]
    expect(index.filter((e) => e.roomTable).map((e) => e.key)).toEqual(['dom-w-mystkowie'])
    expect(index.find((e) => e.key === 'marcowki-c-v35501')?.contentHash).toBe('d250a960dec6ed08c4aeb23697fa1f01ea7658ad10f6ff004faab31d4c6e3f49')
    const entry = index.find((e) => e.key === 'dom-w-mystkowie')
    expect(entry?.contentHash).toBe('dc80d67cea16b495ebec8529360c22e9707c47cd88ba9603510220b690ebbdb5')
    expect(entry?.roomTable).toEqual(SCENES.find((s) => s.key === 'dom-w-mystkowie')?.roomTable?.())
  })
})
