# House editing (1418)

OWNER, 2026-12-22: the analyzer builds the house more or less; the owner finishes it — the length of every wall, walls
added and taken away, windows, every edge, dormers added, moved and resized, terraces, timber frames, the colour and
material of a wall, columns, a longer roof: everything that can be edited, the way the fence already is.

## Shape

```
finger → HouseEditor (Kotlin, edit/) → embedded Node, one process per editing session
       → packages/editing: Edit → BuildingCommands → validated model → compileBuilding → scene bundle
       → the renderer swaps the house in place
```

- **One truth.** The accepted semantic model changes; the scene is derived from it. The app holds no rule about walls or
  roofs and never edits a mesh.
- **The source stays.** The delivered model is never overwritten. The owner's edits are a log beside it (`edits.json`:
  schema, the base model's id and hash, the edits in order). Model and scene are what replaying the log gives. An
  analysed house keeps its evidence; what the owner set is `USER_CONFIRMED` (`setEvidence`), and only an edit may say so.
- **The engine describes, the app draws.** `INSPECT` answers with parameters, limits, handles on the house, actions and
  what may be added there (`packages/editing/src/protocol.ts`). A new editable element needs no new screen.
- **Ids survive.** A moved wall is the same wall: costs, photos, progress and room names hang on ids. A split keeps the
  id on the longer piece. New ids never reuse a removed one.
- **What stands on a thing goes with it.** Pushing an exterior wall stretches its neighbours, and moves the slabs, rooms,
  roof edges, partitions' ends, openings and finishes that belong to it, or the edit is refused with a reason. A house is
  never left open, crossed or without the wall under its roof.
- **The owner's word is last.** The general delivery rules (heads aligned, colours unified, lights made alike) are for
  what the analyzer read. After an edit only rules that finish geometry may run, never one that undoes the edit.
- **Refuse in words the owner understands**: a code of `vocabulary.json`, the object it concerns, and the limit when
  there is one.

## Files of one house

`files/edits/<scene key>/`: `edits.json` (truth), `model.json`, `scene.json` (derived; opened without the engine at start).

Beside each shipped scene the app carries `scenes/<scene key>.model.json`: the accepted model in its canonical bytes
(`serializeModel`), written by `npm run mobile:export-scenes` (`-- --models` for these alone). It is the whole input of
`OPEN`: the room table the app shows beside a house lives in `scenes/index.json`, not in the scene, so an edited house
keeps it by keeping its key. The scene compiled from an unedited `<key>.model.json` is the shipped scene, byte for byte.

`edits.json`:

```json
{ "schema": "buildapp.house-edits", "schemaVersion": 1,
  "base": { "modelId": "…", "sha256": "of the model file the edits were made on" },
  "engine": "sha256 of the program that derived model.json and scene.json",
  "nextSerial": 8, "revision": 11,
  "steps": [ { "serial": 1, "edit": { "type": "SET", "target": "…", "values": { "push": 0.5 } } },
             { "serial": 7, "edit": { "type": "RESET" } } ] }
```

- It is written first, whole (temporary file, then rename). `scene.json` and `model.json` follow; when nothing is edited
  they are removed and the shipped scene stands.
- `serial` numbers every edit ever made on the house and is never given twice; the ids of what an edit makes carry it
  (`wall-e7`), so an id is never reused, and the same log always gives the same bytes.
- RESET is a step like any other, so it can be taken back after the app was closed.
- Another base model or another program: the log is replayed on what is there. A step that no longer applies is passed
  over, kept in the log and reported (`EDITS_SKIPPED`, `count`).
- A log that cannot be read is set aside (`edits.unread-….json`), never deleted.

## Program

`apps/house-editor` (`node build.mjs --out <dir>`): `main.mjs`, `editor.mjs`, `manifest.json`. JSON lines, one request per
line on `--control-fd`, one reply per line on `--events-fd` in the same order; first line `{"ready":true,"protocol":1}`;
it ends when its input ends. `state.scene` is an absolute path inside `work`.

## Words

`packages/editing/src/vocabulary.json` lists every code. Android has a Polish string for each; a test compares the two.
The engine may add a code; it never uses one that is not in the file.
