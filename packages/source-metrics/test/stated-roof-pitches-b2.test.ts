/** Stage B2: every pitch the roof's own line prints, in order; other lines and implausible angles are not pitches. */
import { describe, expect, it } from 'vitest'
import { statedRoofPitches } from '../src/specifications.js'

describe('B2 statedRoofPitches', () => {
  it('reads a main and a lower pitch from the roof line', () => {
    expect(statedRoofPitches([{ key: 'roof', label: 'dach', text: 'dach dwuspadowy z okapami, nachylenie 42 st. , 24 st. , więźba drewniana' }])).toEqual([42, 24])
  })
  it('one pitch is one pitch; a repeat is not a second roof', () => {
    expect(statedRoofPitches([{ key: 'roof', label: 'dach', text: 'dach kopertowy, nachylenie 38 st., kąt 38°' }])).toEqual([38])
  })
  it('reads nothing off another body\'s line or from an angle no roof has', () => {
    expect(statedRoofPitches([{ key: 'garage', label: 'garaż', text: 'dach garażu 15 st.' }])).toEqual([])
    expect(statedRoofPitches([{ key: 'roof', label: 'dach', text: 'dach płaski, spadek 2°' }])).toEqual([])
  })
})
