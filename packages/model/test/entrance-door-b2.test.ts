/**
 * Stage B2 (A2 audit: ENTRANCE_DOOR on every exterior door, 4.6 and 5.6 m "doors" on an attic): an entrance door stands on
 * the ground storey and is a door's width; above it, or wider, an exterior door is a BALCONY_DOOR. A stated entrance stays.
 */
import { describe, expect, it } from 'vitest'
import { doorModule, ENTRANCE_DOOR_MAX_WIDTH } from '../src/joinery.js'
import type { Door } from '../src/schema.js'

const door = (usage?: Door['usage']): Door => ({ id: 'd', openingId: 'o', ...(usage ? { usage } : {}) }) as unknown as Door

describe('B2 entrance door', () => {
  it('a hinged exterior door of the ground storey is the entrance', () => {
    expect(doorModule(door(), true, { aboveGroundM: 0, widthM: 1.0 }).module.type).toBe('ENTRANCE_DOOR')
  })
  it('an exterior door on the attic opens onto a balcony', () => {
    const r = doorModule(door(), true, { aboveGroundM: 2.9, widthM: 0.9 })
    expect(r.module.type).toBe('BALCONY_DOOR')
    expect(r.because).toContain('above the ground storey')
  })
  it('an exterior "door" wider than an entrance with sidelights is glazing to the floor', () => {
    expect(doorModule(door(), true, { aboveGroundM: 0, widthM: ENTRANCE_DOOR_MAX_WIDTH + 0.4 }).module.type).toBe('BALCONY_DOOR')
  })
  it('a stated entrance, a garage door and an interior door keep their modules', () => {
    expect(doorModule(door('ENTRANCE'), true, { aboveGroundM: 2.9, widthM: 3 }).module.type).toBe('ENTRANCE_DOOR')
    expect(doorModule(door('GARAGE'), true, { aboveGroundM: 0, widthM: 3 }).module.type).toBe('GARAGE_SECTIONAL')
    expect(doorModule(door(), false, { aboveGroundM: 2.9, widthM: 0.9 }).module.type).toBe('INTERIOR_DOOR')
  })
  it('without the storey known, the earlier rule stands', () => {
    expect(doorModule(door(), true).module.type).toBe('ENTRANCE_DOOR')
  })
})
