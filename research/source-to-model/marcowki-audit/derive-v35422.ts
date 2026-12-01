/**
 * MARCOWKI-AUDIT (2026-12-01, OWNER: "napraw"): the delivered Marcówki model (owner-v35414) with the audit's
 * corrections as ACCEPTED OWNER DECISIONS, each bound to the source picture and box it was read from.
 *
 *   DERIVE_V35422_WRITE=1 npx vite-node research/source-to-model/marcowki-audit/derive-v35422.ts
 *
 * Nothing here is a rule of the analyzer and nothing is guessed: every value below is either measured on the ARCHON
 * page as read on 2026-12-01 05:11 UTC (mean sRGB in a pixel box) or the presence of a feature in a picture, with
 * its status. Geometry (walls, openings, rooms, roof planes, ids) is the v35414 model's, unchanged; the audit report
 * `stage-reports/MARCOWKI_AUDIT_1TO1.md` lists every change and why. The pictures stay outside the repository.
 */
import { createHash } from 'node:crypto'
import { mkdirSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseModel, serializeModel } from '../../../packages/model/src/index.js'
import { sealedOwnerModel } from '../../../packages/mobile-scene/scripts/scenes.js'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '../../..')
const BASE_SHA = 'a66428c88135d1ad2d30678943acd0ea4746d4d2977b96a9b37d16f48759a0f5'
const PAGE = 'https://www.archon.pl/projekty-domow/projekt-dom-w-marcowkach-ge-m2fa281446a8ca'
const READ = 'read 2026-12-01 05:11 UTC'

/** The pictures, by the names the page serves them under (sizes as served). */
const PIC = {
  front: 'elewacja-frontowa-…-b165fc1dadc0b7ef46c3d1d74725aea3__264.jpg (550 × 256)',
  rear: 'elewacja-ogrodowa-…-9b95a143134b5e1afdf79034a2391bd8__267.jpg (550 × 256)',
  sideLeft: 'elewacja-boczna-…-24130d2bfa16ddf40cd1a16f8e154ce2__266.jpg (550 × 256)',
  sideRight: 'elewacja-boczna-…-b72318402d5f7c263303f0bf13597c8b__265.jpg (550 × 256)',
  view1: 'widok-1-…-6965a4a29ffff6828c320d5f7b3bb7c6__289.jpg (800 × 600, render)',
  view2: 'widok-2-…-c275acb47b6ed48a60468842a964ad20__290.jpg (800 × 600, render)',
}

export function deriveV35422() {
  const base = sealedOwnerModel('marcowki-c-v35414', BASE_SHA, 'owner-v35414')
  const m = JSON.parse(serializeModel(base)) as Record<string, any>
  // The same house: the model id stays v35414's, so the owner's saved progress (keyed by it) carries over.
  m.evidenceSources = [
    ...(m.evidenceSources ?? []),
    { id: 'archon-page-20261201', kind: 'DRAWING', label: 'ARCHON project page: elevations, section, plans', uri: PAGE, note: READ },
    { id: 'archon-renders-20261201', kind: 'RENDER', label: 'ARCHON project page: visualisations widok-1, widok-2', uri: PAGE, note: `${READ}; a render settles the presence and character of a feature, never a dimension` },
  ]

  // --- A1: the roof covering runs over the gable frames ----------------------------------------------------------
  const roof = m.roofs.find((r: any) => r.id === 'roof-main')
  roof.edgeMembers.verge.cap = { thickness: 0.05 }
  roof.evidence.properties['edgeMembers.verge.cap'] = 'SOURCE_DERIVED'
  roof.evidence.interpretation += `; the covering runs over both frames to the gable planes — both side elevations draw the roof dark to their ends with no frame above it (${PIC.sideLeft} x 93–465, y 42–130; ${PIC.sideRight}), and both renders show a thin dark edge on the frame's top; the cap's 0.05 m is a display assumption`
  roof.evidence.sourceIds = [...(roof.evidence.sourceIds ?? []), 'archon-page-20261201', 'archon-renders-20261201']

  // --- E1–E3: finishes measured on the elevations (mean sRGB in the box) --------------------------------------------
  const material = (id: string) => m.materials.find((x: any) => x.id === id)
  const setColour = (id: string, color: string, note: string) => Object.assign(material(id), { color, note })
  setColour('mat-roof', '#5a6069', `SOURCE_DERIVED: mean sRGB (90, 96, 105) of the roof covering on ${PIC.sideLeft} boxes 110×40+120+60 and 110×40+330+60, the same on ${PIC.sideRight} box 80×20+330+95; ${READ}; was the reconstruction's default #5a5550`)
  setColour('mat-timber', '#ad8d70', `SOURCE_DERIVED: mean of the timber cladding on ${PIC.front} box 40×70+190+110 (174, 145, 118) and ${PIC.rear} box 25×50+368+185 (172, 137, 107); ${READ}; was the default #b07a4a`)
  setColour('mat-chimney', '#666b70', `SOURCE_DERIVED: mean of the chimney on ${PIC.front} box 12×25+302+48 (106, 111, 116) and ${PIC.rear} box 12×25+265+48 (98, 104, 109); ${READ}; was the default #6d6a66`)
  m.materials.push(
    { id: 'mat-door-dark', name: 'Door leaf, anthracite', color: '#3d3e42', note: `VISUAL_INFERRED: mean (61, 62, 66) of the entrance leaf on ${PIC.view1} box 12×70+300+400, the tone of the garage block on ${PIC.front} box 80×40+300+195 (64, 64, 67); ${READ}` },
    { id: 'mat-deck', name: 'Timber decking', color: '#e3c69b', note: `VISUAL_INFERRED: mean (227, 198, 155) of the garden deck on ${PIC.view2} box 120×14+300+516, in sun; ${READ}` },
  )
  m.materials.sort((a: any, b: any) => (a.id < b.id ? -1 : 1))

  // --- C1: the entrance is a solid anthracite leaf with a narrow glazed sidelight, not a glass door ------------------
  const front = m.doors.find((d: any) => d.id === 'opening-0-front-0-1-leaf')
  front.materialId = 'mat-door-dark'
  front.assembly = { mullionWidth: 0.04, panels: [{ kind: 'LEAF', fraction: 0.7, hinge: 'RIGHT', glazing: 'NONE' }, { kind: 'GLAZED', fraction: 0.3 }] }
  front.evidence = {
    status: 'VISUAL_INFERRED',
    source: PAGE,
    locator: `${PIC.front} x 268–295, y 190–247: an opaque leaf with a long bar handle and a narrow glazed strip on its right; ${PIC.view1} x 297–328, y 390–500: the same, the leaf anthracite`,
    interpretation: 'a solid leaf and a fixed glazed sidelight in the 105/210 opening; the 0.7 / 0.3 split is read off the pictures (TRACE_UNCERTAIN), the opening itself is the plan\'s',
    properties: { assembly: 'VISUAL_INFERRED', materialId: 'VISUAL_INFERRED' },
    sourceIds: ['archon-page-20261201', 'archon-renders-20261201'],
  }

  // --- D1: the garage's garden door is glazed, in a dark frame -------------------------------------------------------
  const rear = m.doors.find((d: any) => d.id === 'opening-0-rear-10-0-leaf')
  rear.materialId = 'mat-door-dark'
  rear.assembly = { mullionWidth: 0.04, panels: [{ kind: 'LEAF', fraction: 1, hinge: 'LEFT', glazing: 'FULL' }] }
  rear.evidence = {
    status: 'SOURCE_DERIVED',
    source: PAGE,
    locator: `${PIC.rear} x 143–166, y 192–243: a glazed leaf in a dark frame, the garden reflected in it`,
    interpretation: 'the 100/210 door from the garage to the garden is fully glazed in an anthracite frame',
    properties: { assembly: 'SOURCE_DERIVED', materialId: 'VISUAL_INFERRED' },
    sourceIds: ['archon-page-20261201'],
  }

  // --- E4: the garden terrace is a timber deck ---------------------------------------------------------------------
  const deck = m.terraces.find((t: any) => t.id === 'terrace-rear-66')
  deck.surface = 'DECK'
  deck.materialId = 'mat-deck'
  deck.evidence.properties = { ...(deck.evidence.properties ?? {}), surface: 'VISUAL_INFERRED', materialId: 'VISUAL_INFERRED' }
  deck.evidence.interpretation += `; a timber deck on ${PIC.view2} (y 505–530), the boards' joints visible`
  deck.evidence.sourceIds = [...(deck.evidence.sourceIds ?? []), 'archon-renders-20261201']

  // The schema is the contract: parse what was written, or fail here.
  return parseModel(JSON.stringify(m))
}

if (process.env.DERIVE_V35422_WRITE === '1') {
  const model = deriveV35422()
  const text = serializeModel(model)
  const out = join(ROOT, 'packages/candidates/src/owner-v35422/marcowki-c-v35422.model.json')
  mkdirSync(dirname(out), { recursive: true })
  writeFileSync(out, text)
  console.log(out, createHash('sha256').update(text).digest('hex'))
}
