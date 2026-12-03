/**
 * v3.54.21 — the ROOF SYSTEM solver. Stage R (v3.62.0): it lives in `@buildapp/model` (`roof-system.ts`), where the
 * delivered rule that joins a model's roofs uses it too; re-exported here so every caller keeps its import.
 */
export { ROOF_SYSTEM_VERSION, ROOF_SYSTEM_TOLERANCES, solveRoofSystem, roofSystemTopAt, pointInPoly } from '@buildapp/model'
export type { RoofRegionKind, RoofRegion, RoofPlaneKey, DrainSide, SolvedPlane, RoofCreaseKind, SolvedCrease, SolvedFreeEdge, RoofRelationKind, RoofRelation, RoofAdjustment, RoofViolation, SolvedRegion, RoofSystemSolution } from '@buildapp/model'
