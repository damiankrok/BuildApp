"""Trace the tree silhouette in the OWNER's picture (the two panes) into vector contours: trees.json.
Only the numbers (polygon points) leave this script; the picture stays outside the repository."""
import json, numpy as np
from PIL import Image
from skimage import measure
im = np.asarray(Image.open('orig.png').convert('RGB')).astype(float)
R = im[..., 0]
out = []
for x0, x1 in [(376, 532), (553, 717)]:
    y0, y1 = 640, 771
    sub = R[y0:y1 + 3, x0 - 2:x1 + 3].copy()
    # below the pane's bottom edge counts as tree, so each contour closes along the bottom
    sub[(y1 - y0 - 1):, :] = 0
    sub[:, :2] = 255; sub[:, -2:] = 255
    for c in measure.find_contours(sub, 45.0):
        if len(c) < 12: continue
        pts = measure.approximate_polygon(c, tolerance=0.45)
        poly = [(float(p[1] + x0 - 2), float(p[0] + y0)) for p in pts]
        area = 0.5 * abs(sum(a[0] * b[1] - b[0] * a[1] for a, b in zip(poly, poly[1:] + poly[:1])))
        if area < 6 or max(p[1] for p in poly) < 740 or min(p[1] for p in poly) < 660: continue
        out.append([(round(x, 2), round(y, 2)) for x, y in poly])
json.dump(out, open('trees.json', 'w'))
print(len(out), 'contours', sum(len(p) for p in out), 'points')
