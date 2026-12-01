# v3.55.4: a live API check of the perspective readings

One request to the provider's Messages API (2026-12-01), made from a script outside the repository with the OWNER's key. The key is not in the repository, the APK or any log.
- Model: `claude-sonnet-5-5`.
- Usage: 2129 input tokens and 1250 output tokens.
- Input: the two ARCHON perspectives, named by file and sha256 in `packages/mobile-scene/scripts/observations-v3553.ts`. The pictures are not committed.
- The question: ten claims about what the pictures show, each to be judged VISIBLE_TRUE, VISIBLE_FALSE or NOT_VISIBLE, with a box.

This is a check, not a pipeline run (stage H). Nothing here changed the model.

| Claim | Verdict | Picture, box (800×600) | The model's note |
|---|---|---|---|
| C1 front raked glazing: mullion, transom, balcony door | VISIBLE_FALSE | 1, [280, 175, 420, 330] | The triangular glazing has a dark frame with a vertical mullion and some subdivision, but no clear transom at door height, no door leaf and no handle. The balcony door and fixed glass pattern described cannot be seen. |
| C2 garden raked glazings: mullion, transom, balcony door | VISIBLE_FALSE | 2, [210, 180, 560, 330] | Both triangular glazings show vertical mullions and some horizontal division. They are not clear mirror images, and no door leaf under a transom is distinguishable. |
| C3 entrance leaf with a light inside it | VISIBLE_TRUE | 1, [295, 392, 330, 504] | The entrance is a dark leaf with a long vertical bar and a narrow light strip within the same leaf. No sidelight is visible beside it. |
| C4 front balcony: timber soffit | NOT_VISIBLE | 1, [220, 310, 760, 380] | The dark slab edge is the front of the garage/porch roof. The soffit under it is lit warm, but whether it is timber boards cannot be judged. The upper balcony has a glass balustrade, not a dark slab. |
| C5 garden balcony: timber soffit | VISIBLE_TRUE | 2, [192, 328, 592, 372] | The dark balcony slab front has a warm timber-coloured strip beneath it, which suggests a timber soffit. Individual boards are hard to see. |
| C6 front frame lined with timber inside | VISIBLE_TRUE | 1, [92, 105, 442, 285] | The inner faces of the gable frame are lined with light timber boards, including the sloped band and the legs, and the timber continues into the vertical cladding. |
| C7 terrace: timber decking | VISIBLE_TRUE | 2, [135, 508, 495, 538] | The terrace is timber decking. Board joints are faintly visible, and there are clearer boards in the lower-right deck. |
| C8 reveals dark in dark facade | NOT_VISIBLE | 1, [240, 380, 350, 505] | The reveals cannot be resolved well enough to judge their colour. |
| C9 balcony doors turn-tilt | NOT_VISIBLE | 2, [210, 180, 560, 330] | Turn-tilt operation cannot be seen in a still image. |
| C10 rooflights: slim dark flashing | NOT_VISIBLE | 1, [0, 0, 800, 300] | No rooflights are visible on the roof. |

## What follows from it

- **Confirmed:**
  - C3, the glazed entrance leaf;
  - C5, the garden balcony's timber soffit;
  - C6, the timber lining inside the front frame;
  - C7, the timber decking.

  These readings stand.
- **Contradicted at this resolution:** C1 and C2, a balcony door under a transom inside the triangular glazings. The model sees a frame, a mullion and a horizontal division, but cannot distinguish a leaf. The OWNER stated these doors from the pictures (2026-12-01), and the OWNER's reading is kept. The disagreement is recorded here, not resolved.
- **C4:** the model reads the dark slab in picture 1 as the garage/porch roof edge; the soffit under it is lit warm. The front balcony soffit proposal stays and is named uncertain.
- **Cannot be judged from a still picture:** C8, C9 and C10.

## Other features the model lists (text only)

- White rendered gable frame with dark grey roof edge trim (picture 1, box [60, 48, 525, 320])
- Vertical timber slat cladding on the front gable and side wall (picture 1, box [92, 130, 442, 505])
- Dark anthracite garage/porch volume with a flat roof and a sectional garage door (picture 1, box [220, 308, 760, 515])
- Glass balustrade on the front balcony (picture 1, box [222, 270, 442, 330])
- Large sliding glazing with dark frames on the garden terrace (picture 2, box [230, 385, 488, 510])
- Vertical timber slat panels either side of the garden glazing (picture 2, box [210, 370, 580, 500])
- Dark grey recessed gable infill above the garden balcony (picture 2, box [210, 118, 580, 280])
- Chimney with dark cap on the roof ridge (picture 1, box [395, 135, 430, 178])
