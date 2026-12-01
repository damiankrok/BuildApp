# v3.55.5 stage H: Marcówki through the analyzer with the live API

One run of the house runner (`research/source-to-model/v35419/run.ts`) on the current tree, in the host's transport configuration. The configuration:
- the metric read and the outline by Opus;
- the sketches and the review by Sonnet;
- strict tools and a 5-minute prompt cache;
- 2 geometry rounds.

The facts of the run:
- **Page:** https://www.archon.pl/projekty-domow/projekt-dom-w-marcowkach-ge-m2fa281446a8ca. Its 20 drawings were fetched into a byte cache outside the repository.
- **Spend:** 0.753992 USD over 12 requests, booked in a ledger outside the repository with an 8 USD ceiling.
- **Duration:** 1729 s.
- **Key:** from the OWNER, read into the process environment only.

## Result

- **Outcome:** COMPLETED. The plan scale is 2.642489 cm/px (STRONG, CONFIRMED); 2 masses.
- **Measured:**
  - outline 12.05 × 13.591 m;
  - levels 0 / 3.06 m (heights 3.06 and 4.89 m);
  - ridge 7.95 m, eaves 4.636 m;
  - 22 openings, 12 walls.

  On these properties the run reaches the sealed v35423 model's figures.
- **Quality:** RECOGNIZABLE_PARTIAL. The review was completed. Two differences stay open, both MINOR finishes with no applicable proposal (NEEDS_EVIDENCE):
  - the front gable field clad in timber above the lower panel;
  - the dark panel round the side door and window.

  The delivered owner model carries both, from the elevations through the appearance consumer and the stage C rules.
- **Corrections:** 25 proposals, 4 committed (one opening update, three finish regions). By status: DUPLICATE 7, NEEDS_EVIDENCE 6, REJECTED_BY_SOURCE 5, COMMITTED 4, NO_EFFECT 3.
- **Not delivered:** the run reports NO_CHANGE, the same model byte for byte. The sketch channel kept patches that could not be delivered, because the base did not rebuild byte for byte. This is a pipeline defect, named here and not fixed in this stage. Because of it, the run's result is not yet a model better than v35423.

## What this means for stage H

The pipeline reaches the same massing, levels and openings from the page on its own. It does not yet deliver its finishes and its kept corrections. So the showcase stays the delivered owner model, passed through the general rules. The next work is:
1. the replay-rebuild mismatch that drops the kept patches;
2. SET_FINISH evidence for the gable field and the side panel.

The run's model and scene stay in the scratchpad. Pictures are never committed.
