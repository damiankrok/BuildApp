"""BuildPlan brand mark — the OWNER's logo rebuilt as named vector layers.

One source: this file writes the SVG (to look at, side by side with the OWNER's picture) and the Kotlin
layer table the app draws and animates. Coordinates are the OWNER's 1254 px picture; the house box is
cropped later. Every layer is a separate element so each can move on its own.
"""
import json, math, os, random, sys
HERE = os.path.dirname(os.path.abspath(__file__))

# --- roof geometry measured on the OWNER's picture -------------------------------------------------
def L(a, b):  # y = a x + b
    return (a, b)
OUT_L, OUT_R = L(-0.8582, 772.35), L(0.8929, -332.18)
IN_L, IN_R = L(-0.8582, 855.65), L(0.8929, -246.7)
GLOW_L, GLOW_R = L(-0.8582, 911.0), L(0.8929, -190.0)
GLASS_L, GLASS_R = L(-0.8582, 950.4), L(0.8929, -137.3)
def meet(l, r):
    x = (l[1] - r[1]) / (r[0] - l[0]); return (x, l[0] * x + l[1])
def y(l, x): return l[0] * x + l[1]
RIDGE_C = meet(L(-0.8582, 813.97), L(0.8929, -289.7))      # roof centre line
EAVE_LC = (250.0, -0.8582 * 250 + 813.97)
EAVE_RC = (996.0, 0.8929 * 996 - 289.7)
ROOF_W = 64.0
IN_APEX = meet(IN_L, IN_R); GLOW_APEX = meet(GLOW_L, GLOW_R); GLASS_APEX = meet(GLASS_L, GLASS_R)

WALL_X0, WALL_X1, WALL_BOT, WALL_R = 296.0, 948.0, 922.0, 18.0
OPEN_X0, OPEN_X1, OPEN_BOT = 352.0, 893.0, 797.0
WOOD_X0 = 742.0
PANE_L = (376.0, 532.0); PANE_R = (553.0, 717.0); PANE_BOT = 771.0
TRACK = (342.0, 826.0, 912.0, 885.0); FILL = (354.0, 835.0, 760.0, 877.0)
CHIM = (790.0, 288.0, 910.0, 330.0 + 230.0); SLOT = (825.0, 322.0, 885.0)

def f(v): return f"{v:.1f}".rstrip('0').rstrip('.')
def poly(pts, close=True):
    s = "M" + " L".join(f"{f(x)},{f(y)}" for x, y in pts)
    return s + (" Z" if close else "")
def rrect(x0, y0, x1, y1, r):
    return (f"M{f(x0+r)},{f(y0)} H{f(x1-r)} Q{f(x1)},{f(y0)} {f(x1)},{f(y0+r)} V{f(y1-r)} Q{f(x1)},{f(y1)} {f(x1-r)},{f(y1)} "
            f"H{f(x0+r)} Q{f(x0)},{f(y1)} {f(x0)},{f(y1-r)} V{f(y0+r)} Q{f(x0)},{f(y0)} {f(x0+r)},{f(y0)} Z")
def capsule(x0, y0, x1, y1): return rrect(x0, y0, x1, y1, (y1 - y0) / 2)

# --- layers --------------------------------------------------------------------------------------
# Each layer: id, d (path), fill (colour or gradient ref) or stroke, extras. Order = paint order.
layers = []
def layer(id, d, **kw): layers.append(dict(id=id, d=d, **kw))

G = {  # gradients: id -> (kind, x1,y1,x2,y2, stops)
    'white': ('linear', 0, 260, 0, 925, [(0, '#FFFFFF'), (0.55, '#F1F3F7'), (1, '#D5DAE3')]),
    'roofWhite': ('linear', 0, 235, 0, 640, [(0, '#FFFFFF'), (1, '#E4E7EE')]),
    'soffit': ('linear', 0, 320, 0, 640, [(0, '#7C4520'), (0.6, '#A8642E'), (1, '#C27B3B')]),
    'frame': ('linear', 0, 380, 0, 797, [(0, '#0C1A2C'), (1, '#0A1626')]),
    'glass': ('linear', 0, 420, 0, 770, [(0, '#2E6EB3'), (0.55, '#3474B6'), (1, '#5B8EC2')]),
    'wood': ('linear', 742, 0, 893, 0, [(0, '#C26C2C'), (0.45, '#DE8D47'), (1, '#B5622A')]),
    'track': ('linear', 0, 826, 0, 885, [(0, '#0E1724'), (1, '#27364A')]),
    'barFill': ('linear', 354, 0, 760, 0, [(0, '#FF9A00'), (0.5, '#FFB000'), (1, '#FFCC10')]),
    'barShine': ('linear', 0, 836, 0, 876, [(0, '#FFE7A0'), (0.5, '#FFFFFF00'), (1, '#FFFFFF00')]),
}

# shadow under the house (presentation only)
layer('houseShadow', f"M{f(WALL_X0+8)},{f(WALL_BOT+10)} L{f(WALL_X1-8)},{f(WALL_BOT+10)}", stroke='#000000', strokeWidth=38, opacity=0.5, blur=16, cap='round')

# chimney (stands behind the roof; drawn down to the wall so the roofless house keeps it whole)
cx0, cy0, cx1, _ = CHIM
chim_bot = y(IN_R, cx1) + 10
layer('chimney', f"M{f(cx0+10)},{f(cy0)} H{f(cx1-10)} Q{f(cx1)},{f(cy0)} {f(cx1)},{f(cy0+10)} V{f(chim_bot)} H{f(cx0)} V{f(cy0+10)} Q{f(cx0)},{f(cy0)} {f(cx0+10)},{f(cy0)} Z", fill='url(white)')
layer('chimneySlot', f"M{f(SLOT[0])},{f(SLOT[1])} H{f(SLOT[2])} V{f(chim_bot)} H{f(SLOT[0])} Z", fill='#0B1626')

# walls: the pentagon under the roof centre line, minus the gable opening and the bar slot
wall_top_l = (WALL_X0, y(L(-0.8582, 813.97), WALL_X0)); wall_top_r = (WALL_X1, y(L(0.8929, -289.7), WALL_X1))
outer = (f"M{f(wall_top_l[0])},{f(wall_top_l[1])} L{f(RIDGE_C[0])},{f(RIDGE_C[1])} L{f(wall_top_r[0])},{f(wall_top_r[1])} "
         f"V{f(WALL_BOT-WALL_R)} Q{f(WALL_X1)},{f(WALL_BOT)} {f(WALL_X1-WALL_R)},{f(WALL_BOT)} H{f(WALL_X0+WALL_R)} "
         f"Q{f(WALL_X0)},{f(WALL_BOT)} {f(WALL_X0)},{f(WALL_BOT-WALL_R)} Z")
opening = poly([(OPEN_X0, y(IN_L, OPEN_X0)), IN_APEX, (OPEN_X1, y(IN_R, OPEN_X1)), (OPEN_X1, OPEN_BOT), (OPEN_X0, OPEN_BOT)])
slot = capsule(TRACK[0] - 4, TRACK[1] - 4, TRACK[2] + 4, TRACK[3] + 4)
layer('walls', outer + " " + opening + " " + slot, fill='url(white)', evenOdd=True)
# the walls' bevel: a soft grey line just inside the outer edge and round the openings
layer('wallsBevel', opening + " " + slot, stroke='#AEB6C4', strokeWidth=5, opacity=0.55, blur=2)

# gable inside the opening
layer('soffit', poly([(OPEN_X0, y(IN_L, OPEN_X0) - 2), IN_APEX, (OPEN_X1, y(IN_R, OPEN_X1) - 2), (OPEN_X1, y(GLOW_R, OPEN_X1)), GLOW_APEX, (OPEN_X0, y(GLOW_L, OPEN_X0))]), fill='url(soffit)')
layer('frame', poly([(OPEN_X0, y(GLOW_L, OPEN_X0)), GLOW_APEX, (WOOD_X0, y(GLOW_R, WOOD_X0)), (WOOD_X0, OPEN_BOT), (OPEN_X0, OPEN_BOT)]), fill='url(frame)')
pl = poly([(PANE_L[0], y(GLASS_L, PANE_L[0])), (PANE_L[1], y(GLASS_L, PANE_L[1])), (PANE_L[1], PANE_BOT), (PANE_L[0], PANE_BOT)])
pr_pts = [(PANE_R[0], y(GLASS_L, PANE_R[0]))]
if PANE_R[0] < GLASS_APEX[0] < PANE_R[1]: pr_pts.append(GLASS_APEX)
pr_pts += [(PANE_R[1], y(GLASS_R, PANE_R[1])), (PANE_R[1], PANE_BOT), (PANE_R[0], PANE_BOT)]
pr = poly(pr_pts)
layer('glass', pl + " " + pr, fill='url(glass)')

# trees: crowns of small circles, seeded, behind the glass bottom (clipped to the panes)
random.seed(7)
# trees: traced from the OWNER's picture (trace_trees.py) — numbers only, the picture stays outside the repository
TREE_POLYS = json.load(open(os.path.join(HERE, 'trees.json')))
trees = " ".join(poly([(x, min(yv, PANE_BOT + 2)) for x, yv in p]) for p in TREE_POLYS)
layer('trees', trees, fill='#1A3E66', evenOdd=True, clip='glass')
layer('paneRim', pl + " " + pr, stroke='#9CC0E6', strokeWidth=2.5, opacity=0.55, clip='glass')
# reflections: one broad band and one thin streak across both panes
layer('reflection', poly([(372, 700), (718, 470), (718, 520), (372, 752)]) + " " + poly([(372, 655), (718, 425), (718, 438), (372, 668)]), fill='#FFFFFF', opacity=0.13, clip='glass')

layer('woodPanel', poly([(WOOD_X0 + 2, y(GLOW_R, WOOD_X0 + 2)), (OPEN_X1, y(GLOW_R, OPEN_X1)), (OPEN_X1, OPEN_BOT), (WOOD_X0 + 2, OPEN_BOT)]), fill='url(wood)')
planks = " ".join(f"M{f(x)},{f(y(GLOW_R, x))} V{f(OPEN_BOT)}" for x in [764, 786, 808, 830, 852, 873])
layer('woodPlanks', planks, stroke='#5E2E0E', strokeWidth=3, opacity=0.7)
layer('woodShine', " ".join(f"M{f(x+3)},{f(y(GLOW_R, x+3))} V{f(OPEN_BOT)}" for x in [764, 786, 808, 830, 852, 873]), stroke='#F2A867', strokeWidth=1.6, opacity=0.6)
layer('mullion', f"M{f(PANE_L[1]+10.5)},{f(y(GLASS_L, PANE_L[1]))} V{f(PANE_BOT)}", stroke='#0C1A2C', strokeWidth=22)

# the warm light under the roof
glow_line = poly([(OPEN_X0 + 6, y(GLOW_L, OPEN_X0 + 6)), GLOW_APEX, (OPEN_X1 - 6, y(GLOW_R, OPEN_X1 - 6))], close=False)
layer('eaveGlow', glow_line, stroke='#FFA51F', strokeWidth=16, opacity=0.85, blur=10, cap='round')
layer('eaveLine', glow_line, stroke='#FFD685', strokeWidth=4.5, cap='round')

# the bar
layer('barTrack', capsule(*TRACK), fill='url(track)')
layer('barGlow', f"M{f(FILL[0]+20)},{f((FILL[1]+FILL[3])/2)} H{f(FILL[2]-20)}", stroke='#FF8C00', strokeWidth=46, opacity=0.75, blur=12, cap='round')
layer('barFill', capsule(*FILL), fill='url(barFill)')
layer('barRim', capsule(*FILL), stroke='#FFE8B0', strokeWidth=3, opacity=0.8)
layer('barShine', capsule(FILL[0] + 10, FILL[1] + 5, FILL[2] - 10, FILL[1] + 17), fill='#FFF3C4', opacity=0.35)

# the roof: one stroke on its centre line — the element the animation lifts and bends
roof_line = poly([EAVE_LC, RIDGE_C, EAVE_RC], close=False)
layer('roofShadow', poly([(EAVE_LC[0], EAVE_LC[1] + 12), (RIDGE_C[0], RIDGE_C[1] + 12), (EAVE_RC[0], EAVE_RC[1] + 12)], close=False), stroke='#000000', strokeWidth=ROOF_W, opacity=0.35, blur=14, cap='round')
layer('roof', roof_line, stroke='url(roofWhite)', strokeWidth=ROOF_W, cap='round')
layer('roofShade', poly([(EAVE_LC[0], EAVE_LC[1] + 22), (RIDGE_C[0], RIDGE_C[1] + 22), (EAVE_RC[0], EAVE_RC[1] + 22)], close=False), stroke='#C8CEDA', strokeWidth=12, opacity=0.5, cap='round', blur=4)

GEOM = dict(eaveL=EAVE_LC, ridge=RIDGE_C, eaveR=EAVE_RC, roofWidth=ROOF_W,
            box=(200.0, 200.0, 1060.0, 1000.0))

def svg():
    out = ['<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1254 1254">', '<defs>']
    for gid, (kind, x1, y1, x2, y2, stops) in G.items():
        out.append(f'<linearGradient id="{gid}" gradientUnits="userSpaceOnUse" x1="{x1}" y1="{y1}" x2="{x2}" y2="{y2}">' +
                   "".join(f'<stop offset="{o}" stop-color="{c[:7]}" stop-opacity="{int(c[7:9],16)/255 if len(c)>7 else 1}"/>' for o, c in stops) + '</linearGradient>')
    blurs = sorted({l['blur'] for l in layers if l.get('blur')})
    for b in blurs:
        out.append(f'<filter id="blur{b}" x="-30%" y="-60%" width="160%" height="220%"><feGaussianBlur stdDeviation="{b}"/></filter>')
    out.append(f'<clipPath id="clip-glass"><path d="{next(l["d"] for l in layers if l["id"]=="glass")}"/></clipPath>')
    out.append('</defs>')
    for l in layers:
        paint = lambda v: f'url(#{v[4:-1]})' if v.startswith('url(') else v
        a = [f'id="{l["id"]}"', f'd="{l["d"]}"']
        if 'fill' in l: a.append(f'fill="{paint(l["fill"])}"')
        else: a.append('fill="none"')
        if 'stroke' in l:
            a += [f'stroke="{paint(l["stroke"])}"', f'stroke-width="{l["strokeWidth"]}"', 'stroke-linejoin="round"', f'stroke-linecap="{l.get("cap","butt")}"']
        if l.get('evenOdd'): a.append('fill-rule="evenodd"')
        if 'opacity' in l: a.append(f'opacity="{l["opacity"]}"')
        if l.get('blur'): a.append(f'filter="url(#blur{l["blur"]})"')
        if l.get('clip'): a.append(f'clip-path="url(#clip-{l["clip"]})"')
        out.append('<path ' + " ".join(a) + '/>')
    out.append('</svg>')
    return "\n".join(out)

if __name__ == '__main__':
    open(sys.argv[1] if len(sys.argv) > 1 else 'logo.svg', 'w').write(svg())
    json.dump(dict(layers=layers, gradients=G, geom=GEOM), open(os.path.join(HERE, 'layers.json'), 'w'), indent=1)
    print(len(layers), 'layers', 'ridge', RIDGE_C)
