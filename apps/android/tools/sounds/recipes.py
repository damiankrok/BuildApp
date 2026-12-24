"""Every sound of the app, one function each. A recipe takes a random source and returns samples; asked again it gives a variant."""
from synth import *


# --- roof ----------------------------------------------------------------------------------------------------------

# Five notes that never quarrel, whichever fall together: a roof or a deck under a wave is many of them at once.
FIVE = 2 ** (np.array([0, 2, 4, 7, 9]) / 12)


def note(rng, base, octaves=2):
    """One of the five, a little out of tune, as nothing on a building site is in tune."""
    return base * rng.choice(FIVE) * 2.0 ** rng.integers(0, octaves) * 2 ** rng.uniform(-.018, .018)


def clay(rng, hard=1.0, f=None):
    """One fired tile let down on its neighbour: a round, warm knock with a short ring after it, as a flower pot gives."""
    f = f or note(rng, 660)
    return modal(rng, 0.30, [(f, near(rng, 170, .2), 1.0), (f * near(rng, 2.03, .01), near(rng, 95, .2), .34 * hard), (f * near(rng, 2.92, .015), near(rng, 55, .2), .16 * hard),
                             (f * .502, near(rng, 80, .2), .42)], ms=near(rng, 1.5 / hard, .15), grit=.035 * hard, grit_hz=(900, 3200), grit_ms=5)


def moments(rng, count, span):
    """[count] moments within [span], the first at once: a sound answers when it is called."""
    t = np.sort(rng.random(count))
    return (t - t[0]) * span


def tiles(rng, count=4, span=0.19, hard=1.0):
    """A few tiles lifted and let down as the crest passes under them, each heard for itself."""
    out = blank(span + .34)
    for i, t in enumerate(moments(rng, count, span)):
        put(out, clay(rng, hard), t, 1 if i == 0 else rng.uniform(.35, .8))
    hush = noise(rng, len(out), band(500, 1800)) * smooth([(0, 0), (.25, 1), (.6, .4), (1, 0)], len(out))
    return outdoors(rng, out + .012 * hush, .16, .24)


def tiles_snow(rng):
    """The same under snow: the clay barely gets through, the snow creaks and shifts."""
    out = filtered(tiles(rng, 3, .16, .7), low(900, 2)) * .9
    n = len(out)
    crunch = grains(rng, n / SR, 900, (500, 2200), (.8, 3), 2.2, lambda u: np.sin(np.pi * u) ** .7)
    return out + .55 * crunch / (np.max(np.abs(crunch)) + 1e-9)


def tiles_wet(rng):
    out = tiles(rng, 4, .17, .85)
    for _ in range(9):
        put(out, bubble(rng, np.exp(rng.uniform(np.log(700), np.log(2600))), rng.uniform(8, 26)), rng.uniform(.03, .26), rng.uniform(.03, .16))
    spray = noise(rng, len(out), band(1500, 6000)) * smooth([(0, 0), (.35, 1), (1, 0)], len(out))
    return out + .05 * spray


def tile_laid(rng):
    """Tiles arriving on their battens: two round knocks, the wood under them answering."""
    out = blank(.5)
    f = note(rng, 590, 1)
    for t, g, up in ((0, 1, 1), (rng.uniform(.09, .13), .62, rng.choice([1.122, 1.26, 1.498]))):
        put(out, clay(rng, .85, f * up), t, g)
        put(out, wood(rng, near(rng, 330, .08), .4, .22), t + .003, .38 * g)
    return outdoors(rng, out, .14, .22)


def slump(rng):
    """Snow let go by the roof: a soft, wide landing with crumbs after it."""
    d = .95
    n = seconds(d)
    body = sweep(rng, d, [(0, 520), (.3, 380), (1, 300)], .9, [(0, 0), (.1, .5), (.26, 1), (.45, .4), (1, 0)], -.6)
    crumbs = grains(rng, d, 700, (450, 2000), (1, 4), 1.8, lambda u: np.exp(-((u - .32) / .22) ** 2))
    return body + .5 * crumbs / np.max(np.abs(crumbs)) * 2


def splash(rng):
    """Water thrown off the roof comes down on the ground."""
    d = .7
    out = grains(rng, d, 1500, (900, 4200), (.5, 2.2), 1.7, lambda u: np.exp(-((u - .28) / .2) ** 2))
    out /= np.max(np.abs(out))
    for _ in range(46):
        put(out, bubble(rng, np.exp(rng.uniform(np.log(600), np.log(2800))), rng.uniform(10, 34)), abs(rng.normal(.24, .11)), rng.uniform(.04, .28))
    return out + .10 * noise(rng, len(out), band(1200, 5000)) * smooth([(0, 0), (.3, 1), (.6, .3), (1, 0)], len(out))


# --- building ------------------------------------------------------------------------------------------------------

def wood(rng, f=420, hard=1.0, dur=.2):
    """A bar struck across: a free beam's own ratios, dying fast in soft wood."""
    f = near(rng, f, .08)
    return modal(rng, dur, [(f, near(rng, 75, .2), 1), (f * 2.76, near(rng, 42, .2), .55 * hard), (f * 5.4, near(rng, 24, .2), .28 * hard), (f * 1.52, near(rng, 50, .2), .35)],
                 ms=near(rng, .9 / hard, .2), grit=.12 * hard, grit_hz=(700, 3600), grit_ms=6)


def timber(rng):
    """A rafter set in its seat, then two taps."""
    out = blank(.42)
    put(out, wood(rng, 270, .6, .26), 0, 1)
    put(out, wood(rng, 510, 1, .16), rng.uniform(.10, .13), .55)
    put(out, wood(rng, 545, 1, .16), rng.uniform(.21, .25), .45)
    return outdoors(rng, out, .12, .2)


def batten(rng):
    out = blank(.24)
    put(out, wood(rng, 620, .9, .16), 0, 1)
    put(out, wood(rng, 860, .8, .12), rng.uniform(.05, .08), .4)
    return outdoors(rng, out, .1, .15)


def board(rng):
    """A decking board let down flat: a slap with air under it, and a rub along its neighbour."""
    out = blank(.32)
    put(out, wood(rng, 235, .55, .24), .02, 1)
    put(out, wood(rng, 690, .8, .12), .035, .3)
    rub = noise(rng, len(out), band(500, 2600)) * smooth([(0, 0), (.12, .8), (.3, .5), (.55, 0), (1, 0)], len(out))
    return outdoors(rng, out + .09 * rub, .1, .16)


def block(rng):
    """A block set on its bed of mortar: a deep, soft knock, the tap of the trowel's handle, and the mortar giving."""
    out = blank(.52)
    f = near(rng, 300, .07)
    put(out, modal(rng, .34, [(f, 120, 1), (f * 1.51, 85, .5), (f * 2.38, 48, .22), (f * 3.6, 26, .08)], ms=3.4, grit=.05, grit_hz=(350, 1300), grit_ms=16), 0, 1)
    tap = note(rng, 520, 1)
    put(out, modal(rng, .2, [(tap, 75, 1), (tap * 2.7, 34, .22)], ms=1.8, grit=.03), rng.uniform(.15, .19), .34)
    give = noise(rng, seconds(.3), band(380, 1500, 2, 2, -3)) * smooth([(0, 0), (.12, 1), (.45, .35), (1, 0)], seconds(.3))
    put(out, give, .015, .035)
    return outdoors(rng, out, .15, .24)


def slab(rng):
    """Something heavy laid down: a low, long breath of stone on a bed of sand."""
    out = blank(.7)
    f = near(rng, 262, .05)
    put(out, modal(rng, .5, [(f, 190, 1), (f * 1.5, 130, .5), (f * 2.25, 70, .2)], ms=5, grit=.05, grit_hz=(300, 1100), grit_ms=30), 0, 1)
    sand = noise(rng, seconds(.42), band(500, 2000, 2, 2, -4)) * smooth([(0, 0), (.08, 1), (.35, .4), (1, 0)], seconds(.42))
    put(out, sand, .01, .035)
    return outdoors(rng, out, .16, .28)


def boards(rng):
    """A deck's boards rising and falling under a wave: three or four of them, as bars of wood sound."""
    out = blank(.55)
    for i, t in enumerate(moments(rng, 3 + int(rng.integers(0, 2)), .2)):
        f = note(rng, 330)
        put(out, modal(rng, .3, [(f, near(rng, 150, .2), 1), (f * 2.76, near(rng, 60, .2), .22), (f * 5.4, near(rng, 26, .2), .07)], ms=2.0, grit=.03, grit_hz=(500, 2200)), t, 1 if i == 0 else rng.uniform(.35, .75))
    return outdoors(rng, out, .15, .22)


def digging(rng):
    """Two bites of a bucket: a blade into gravelly ground, then the load falling."""
    d = 1.0
    out = blank(d)
    for at in (0.0, .42):
        cut = sweep(rng, .26, [(0, 700), (.5, 1300), (1, 900)], .7, [(0, 0), (.2, .7), (.7, 1), (1, 0)], -.4)
        put(out, cut, at, .22)
        fall = grains(rng, .42, 2200, (300, 1700), (.7, 4.5), 1.5, lambda u: np.exp(-((u - .3) / .24) ** 2))
        put(out, fall / np.max(np.abs(fall)), at + .15, .9)
    thud = modal(rng, .2, [(210, 70, 1), (340, 50, .6)], ms=4)
    put(out, thud, .30, .35); put(out, thud, .72, .3)
    return outdoors(rng, out, .08, .2)


def filling(rng):
    """Earth pushed back against a wall."""
    d = .95
    fall = grains(rng, d, 3000, (260, 1500), (.8, 4.5), 1.6, lambda u: np.sin(np.pi * min(1, u * 1.15)) ** .8)
    out = fall / np.max(np.abs(fall))
    for at in (.2, .5, .72):
        put(out, modal(rng, .18, [(195, 70, 1), (310, 45, .6)], ms=5), at, .4)
    return outdoors(rng, out, .08, .2)


def pouring(rng):
    """Concrete down a chute: a thick slurry, stones knocking in it."""
    d = .95
    n = seconds(d)
    env = smooth([(0, 0), (.18, 1), (.65, .9), (1, 0)], n)
    body = noise(rng, n, band(240, 900, 2, 2, -3)) * (0.55 + .45 * drift(rng, n, 9))
    out = .30 * body * env
    for _ in range(90):
        put(out, bubble(rng, np.exp(rng.uniform(np.log(260), np.log(900))), rng.uniform(16, 48), rng.uniform(-.1, .5)), rng.uniform(0, .8), rng.uniform(.05, .3) ** 1.3)
    stones = grains(rng, d, 420, (700, 2300), (.6, 2), 1.5, lambda u: np.sin(np.pi * u))
    return outdoors(rng, out + .35 * stones / np.max(np.abs(stones)), .08, .2)


def plaster(rng):
    """A steel trowel across wet plaster, once and back."""
    out = blank(.95)
    for at, up in ((0, 1), (.45, -1)):
        c = [(0, 1500), (.5, 2100), (1, 2500)] if up > 0 else [(0, 2300), (.5, 1900), (1, 1400)]
        put(out, sweep(rng, .42, c, .55, [(0, 0), (.2, .8), (.7, 1), (1, 0)], -.3), at, .5)
    drag = grains(rng, .9, 1400, (900, 3400), (.3, 1.1), 2.6, lambda u: .3 + .7 * abs(np.sin(TAU * u)))
    put(out, drag / np.max(np.abs(drag)), 0, .22)
    put(out, modal(rng, .3, [(1720, 150, 1), (2890, 110, .6)], ms=.8), .40, .06)
    return outdoors(rng, out, .08, .18)


def lawn(rng):
    """Turf rolled out."""
    d = 1.0
    blades = grains(rng, d, 2600, (1500, 5200), (.3, 1.2), 2.4, lambda u: np.sin(np.pi * u))
    earth = grains(rng, d, 900, (260, 1000), (1, 4), 1.9, lambda u: np.sin(np.pi * u))
    return blades / np.max(np.abs(blades)) * .5 + .6 * earth / np.max(np.abs(earth))


def pane(rng):
    """A window set in its opening: the frame's knock and the glass answering."""
    out = blank(.4)
    put(out, wood(rng, 330, .6, .2), .01, 1)
    put(out, modal(rng, .34, [(1180, 170, 1), (1930, 130, .5), (2840, 90, .22)], ms=1.0), .012, .13)
    put(out, wood(rng, 540, .7, .12), .09, .35)
    return outdoors(rng, out, .12, .18)


def rail(rng):
    """Light metal set down: a fence post, a baluster, a flashing."""
    out = blank(.42)
    f = near(rng, 560, .1)
    put(out, modal(rng, .4, [(f, 150, 1), (f * 2.13, 120, .55), (f * 3.4, 80, .3), (f * 5.1, 50, .12)], ms=1.0, grit=.10, grit_ms=5), .01, 1)
    return outdoors(rng, out, .1, .16)


# --- the house's own things ----------------------------------------------------------------------------------------
# Each is as long as the leaf takes to travel (0.9 s, the gate 1.65 s): the last knock falls when the leaf arrives.

def handle(rng, f=1250):
    """A lever: the spring gives, the latch slips."""
    out = blank(.13)
    put(out, modal(rng, .08, [(f, 26, 1), (f * 1.9, 18, .6), (f * .42, 34, .8)], ms=.8, grit=.25, grit_ms=4), 0, .7)
    put(out, modal(rng, .08, [(f * .82, 32, 1), (f * 1.6, 20, .5), (f * .36, 40, 1)], ms=1, grit=.2, grit_ms=5), .055, 1)
    return out


def latch(rng):
    """A leaf that is open or shut at once: only the end of it is heard."""
    out = blank(.2)
    put(out, modal(rng, .16, [(225, 60, 1), (400, 40, .6), (740, 22, .25)], ms=3, grit=.2, grit_hz=(400, 2200), grit_ms=12), 0, .7)
    put(out, handle(rng, 1050), .02, .5)
    return outdoors(rng, out, .1, .15)


def swing(rng, level=1.0, hz=620):
    """The air a leaf moves."""
    return sweep(rng, .74, [(0, hz * .7), (.45, hz), (1, hz * .65)], .8, [(0, 0), (.45, 1), (1, 0)], -.5) * level


def window_open(rng):
    out = blank(1.02)
    put(out, handle(rng), .0, .55)
    put(out, sweep(rng, .10, [(0, 1100), (1, 700)], .7, [(0, 0), (.25, 1), (1, 0)]), .13, .10)  # the gasket lets go
    put(out, swing(rng), .16, .055)
    put(out, wood(rng, 300, .4, .14), .88, .10)
    return outdoors(rng, out, .08, .14)


def window_close(rng):
    out = blank(1.12)
    put(out, swing(rng), .04, .055)
    put(out, modal(rng, .2, [(235, 60, 1), (410, 42, .6), (760, 24, .25)], ms=3.2, grit=.2, grit_hz=(400, 2200), grit_ms=14), .80, .85)
    put(out, handle(rng), .93, .5)
    return outdoors(rng, out, .08, .14)


def door_open(rng):
    out = blank(1.02)
    put(out, handle(rng, 980), .0, .8)
    put(out, swing(rng, 1, 460), .14, .08)
    put(out, modal(rng, .16, [(220, 60, 1), (390, 40, .5)], ms=4), .87, .16)
    return outdoors(rng, out, .12, .2)


def door_close(rng):
    out = blank(1.15)
    put(out, swing(rng, 1, 460), .03, .08)
    put(out, modal(rng, .26, [(205, 85, 1), (335, 60, .8), (590, 36, .35), (1010, 20, .12)], ms=2.6, grit=.22, grit_hz=(400, 2400), grit_ms=16), .80, 1)
    put(out, handle(rng, 900), .815, .42)
    return outdoors(rng, out, .14, .22)


def motor(rng, d, hz):
    """A small electric drive behind a panel."""
    n = seconds(d)
    t = np.arange(n) / SR
    f = hz * smooth([(0, .55), (.10, 1), (.88, 1), (1, .6)], n)
    ph = TAU * np.cumsum(f) / SR
    x = sum(a * np.sin(k * ph + rng.uniform(0, TAU)) for k, a in ((2, 1), (3, .5), (4, .7), (6, .35), (8, .25), (11, .12)))
    x *= 1 + .18 * np.sin(TAU * 23 * t)
    return x * smooth([(0, 0), (.08, 1), (.9, .9), (1, 0)], n) / 2.2


def garage(rng, opening=True):
    d = 1.0
    out = blank(d + .15)
    put(out, motor(rng, d - .06, 118), .0, .13)
    # Each section turns the corner of the track in its turn, on two rollers.
    for i in range(5):
        at = .10 + .155 * i + rng.uniform(-.012, .012)
        put(out, modal(rng, .2, [(near(rng, 310, .1), 70, 1), (near(rng, 720, .1), 46, .5), (near(rng, 1400, .1), 26, .25)], ms=1.6, grit=.2, grit_ms=8), at, .45 if opening else .38)
        put(out, modal(rng, .12, [(near(rng, 520, .1), 40, 1), (near(rng, 1160, .1), 24, .4)], ms=1.4), at + .05, .22)
    roll = noise(rng, seconds(d - .1), band(350, 1500)) * smooth([(0, 0), (.15, 1), (.85, 1), (1, 0)], seconds(d - .1))
    put(out, roll, .03, .07)
    end = [(200, 100, 1), (330, 70, .7), (640, 40, .3)] if not opening else [(260, 60, 1), (540, 40, .5)]
    put(out, modal(rng, .22, end, ms=3, grit=.2, grit_hz=(400, 2000), grit_ms=14), .90, .9 if not opening else .4)
    return outdoors(rng, out, .12, .2)


def gate(rng, opening=True):
    """The car gate on its rail: wheels, slats humming along, a soft stop against the post."""
    d = 1.62
    out = blank(d + .3)
    put(out, motor(rng, d, 122), 0, .11)
    n = seconds(d)
    env = smooth([(0, 0), (.2, .9), (.5, 1), (.8, .9), (1, 0)], n)
    roll = noise(rng, n, band(300, 1400, 2, 2, -2)) * (.6 + .4 * drift(rng, n, 14)) * env
    put(out, roll, 0, .06)
    way, at = 0.0, 0.0
    while at < d - .08:  # a joint in the rail under each wheel: closer together while it runs fast
        u = at / d
        put(out, modal(rng, .12, [(near(rng, 430, .12), 44, 1), (near(rng, 990, .1), 26, .35)], ms=1.8), at, .14 * np.sin(np.pi * u) + .04)
        at += .075 / (0.35 + np.sin(np.pi * max(u, .05)))
    stop = modal(rng, .4, [(240, 110, 1), (505, 140, .6), (1130, 110, .28), (1790, 70, .12)], ms=2.2, grit=.12, grit_ms=8)
    put(out, stop, d - .05, .55 if opening else .8)
    return outdoors(rng, out, .12, .22)


def wicket(rng, opening=True):
    """The garden gate: a latch and a light aluminium leaf."""
    out = blank(1.2)
    def ring(a):
        return modal(rng, .42, [(near(rng, 465, .05), 170, 1), (near(rng, 1080, .05), 130, .45), (near(rng, 1760, .05), 80, .18)], ms=1.6, grit=.15, grit_ms=6) * a
    put(out, handle(rng, 1150), 0 if opening else .84, .7)
    put(out, swing(rng, 1, 700), .10, .035)
    put(out, ring(.25 if opening else .85), .86 if opening else .80)
    return outdoors(rng, out, .1, .18)


# --- the garden ----------------------------------------------------------------------------------------------------

def rustle(rng, d=.5, rate=1500, bright=1.0):
    """Leaves against leaves, in two or three strokes."""
    peaks = np.array([.14, .42, .72]) + rng.uniform(-.06, .08, 3)
    x = grains(rng, d, rate, (1300 * bright, 4800 * bright), (.3, 1.6), 1.9, lambda u: sum(np.exp(-((u - p) / .11) ** 2) for p in peaks) / 1.4)
    air = noise(rng, len(x), band(1500, 5200, 2, 2, -3)) * np.convolve(np.abs(x), np.hanning(801) / 400, 'same')
    return x / (np.max(np.abs(x)) + 1e-9) + .8 * air / (np.max(np.abs(air)) + 1e-9)


def plant_lift(rng):
    out = blank(.62)
    root = grains(rng, .3, 1500, (300, 1400), (.8, 4), 1.6, lambda u: np.exp(-((u - .3) / .25) ** 2))
    put(out, root / np.max(np.abs(root)), 0, .5)
    put(out, rustle(rng, .5), .08, .45)
    return out


def plant_down(rng):
    out = blank(.72)
    put(out, modal(rng, .2, [(235, 65, .8), (340, 50, .9), (560, 26, .4)], ms=5, grit=.4, grit_hz=(300, 1500), grit_ms=26), .02, .9)
    put(out, rustle(rng, .5), .03, .40)
    pat = modal(rng, .14, [(260, 40, 1), (420, 28, .5)], ms=5, grit=.4, grit_hz=(300, 1400), grit_ms=18)
    put(out, pat, .33, .4)
    put(out, pat, .47, .28)
    return out


def plant_gone(rng):
    out = blank(.8)
    put(out, rustle(rng, .55, 2000), 0, .5)
    soil = grains(rng, .5, 1600, (260, 1300), (.8, 4), 1.6, lambda u: np.exp(-((u - .25) / .25) ** 2))
    put(out, soil / np.max(np.abs(soil)), .2, .55)
    return out


def ratchet(rng):
    """A fence corner moved a step."""
    return modal(rng, .07, [(near(rng, 760, .06), 26, 1), (near(rng, 1560, .06), 16, .45), (330, 26, .5)], ms=1.0, grit=.12, grit_ms=4)


# --- touches -------------------------------------------------------------------------------------------------------

def felt(rng, hz, decay=120, bright=.22, ms=2.4):
    """A wooden bar under a soft mallet: what every word the interface says is made of."""
    d = decay / 1000 * 1.7
    return modal(rng, d, [(hz, decay, 1), (hz * 3.93, decay * .28, bright), (hz * 2.0, decay * .5, .10)], ms=ms, grit=.03, grit_hz=(500, 2400), grit_ms=8)


def ui_rest(rng):
    return felt(rng, near(rng, 392, .015), 75, .12, 3.2)


def ui_look(rng):
    out = blank(.42)
    put(out, felt(rng, 587.3, 150), 0, .7); put(out, felt(rng, 880, 170), .075, .55)
    return outdoors(rng, out, .12, .25)


def ui_snap(rng):
    out = blank(.09)
    put(out, modal(rng, .06, [(near(rng, 1240, .02), 20, 1), (2480, 12, .4), (560, 24, .6)], ms=.7, grit=.15, grit_ms=3), 0, .6)
    put(out, modal(rng, .06, [(near(rng, 930, .02), 28, 1), (1860, 14, .3), (420, 34, .8)], ms=1.0, grit=.1, grit_ms=3), .017, 1)
    return out


def ui_key(rng):
    f = near(rng, 690, .05)
    return modal(rng, .06, [(f, 24, 1), (f * 2.3, 12, .35), (f * .5, 26, .5)], ms=1.3, grit=.12, grit_hz=(900, 3600), grit_ms=5)


def ui_saved(rng):
    out = blank(.62)
    put(out, felt(rng, 392, 190), 0, .7); put(out, felt(rng, 587.3, 210), .095, .7); put(out, felt(rng, 784, 240), .19, .5)
    return outdoors(rng, out, .14, .28)


def ui_undo(rng):
    out = blank(.3)
    put(out, felt(rng, 523.3, 95), 0, .6); put(out, felt(rng, 392, 120), .07, .7)
    return outdoors(rng, out, .08, .18)


def ui_refused(rng):
    out = blank(.3)
    put(out, felt(rng, 311, 70, .08, 4), 0, .8); put(out, felt(rng, 277, 90, .08, 4), .11, .8)
    return out


def ui_switch(rng):
    return modal(rng, .08, [(near(rng, 820, .03), 32, 1), (1700, 16, .3), (410, 36, .6)], ms=1.4, grit=.08, grit_ms=4)


# --- the world: loops ----------------------------------------------------------------------------------------------

def bed_wind(rng):
    """Wind through a garden: three bands that swell each at its own time, and leaves that answer the strongest."""
    n = seconds(18)
    out = np.zeros(n)
    main = drift(rng, n, 3)
    for lo, hi, waves, a in ((180, 380, 4, 1.0), (300, 700, 6, .7), (560, 1300, 7, .30)):
        out += a * noise(rng, n, band(lo, hi, 2, 2)) * (.14 + .86 * (.55 * main + .45 * drift(rng, n, waves)))
    leaves = noise(rng, n, band(1400, 4600, 2, 2, -4)) * main ** 2 * drift(rng, n, 11, .7)
    return out + .12 * leaves


def bed_edge(rng):
    """Up at the rim: thinner and higher, whistling a little over the rock."""
    n = seconds(16)
    out = noise(rng, n, band(480, 2300, 2, 2, -3)) * (.25 + .75 * drift(rng, n, 5))
    for hz, waves, a in ((640, 3, .42), (900, 4, .36), (1240, 4, .25), (1650, 5, .13)):
        out += a * noise(rng, n, lambda f, c=hz: np.exp(-(np.log2(np.maximum(f, 1) / c) / .32) ** 2)) * drift(rng, n, waves) ** 2
    return out


def drop(rng, hz, ms):
    """A raindrop on a leaf or a tile: a tick with a little body."""
    k = seconds(ms / 1000 * 2)
    t = np.arange(k) / SR
    return np.sin(TAU * hz * t * (1 - .12 * t / (ms / 1000))) * np.exp(-t * 5000 / ms) * np.minimum(1, t * SR / 7)


def bed_rain(rng):
    """Rain close by, on tiles and leaves."""
    n = seconds(14)
    out = .11 * noise(rng, n, band(900, 5200, 2, 2, -3)) * drift(rng, n, 9, .25)
    for _ in range(14 * 210):
        size = min((1 - rng.random()) ** (-1 / 2.3), 7) / 7
        put(out, drop(rng, np.exp(rng.uniform(np.log(650), np.log(3800))) * (1.1 - .4 * size), rng.uniform(2, 8)), rng.random() * 14, size * 1.6, True)
    for _ in range(14 * 7):  # the odd one into a gutter or a puddle
        put(out, bubble(rng, np.exp(rng.uniform(np.log(560), np.log(1700))), rng.uniform(14, 34)), rng.random() * 14, rng.uniform(.10, .42), True)
    return out


def bed_shower(rng):
    """All the rain farther off: a hiss with no drops in it."""
    n = seconds(12)
    return noise(rng, n, band(700, 5600, 2, 2, -4.2)) * drift(rng, n, 7, .22) + .25 * noise(rng, n, band(230, 700)) * drift(rng, n, 5, .4)


def bed_falls(rng):
    """Water falling into cloud: broad and even, a churning in it."""
    n = seconds(12)
    out = noise(rng, n, band(220, 2600, 2, 2, -3.6)) * drift(rng, n, 40, .30) * drift(rng, n, 9, .2)
    out += .35 * noise(rng, n, band(1800, 5200, 2, 2, -4)) * drift(rng, n, 60, .55)
    for _ in range(12 * 30):
        put(out, bubble(rng, np.exp(rng.uniform(np.log(260), np.log(900))), rng.uniform(20, 60)), rng.random() * 12, rng.uniform(.05, .4), True)
    return out


def bed_crickets(rng):
    """A summer night: a tree cricket near by, two field crickets farther off, and a meadow behind them."""
    d = 16.0
    n = seconds(d)
    t = np.arange(n) / SR
    out = np.zeros(n)

    def chirper(hz, pulses, rate, every, gain, wob):
        """[pulses] strokes of the wing at [rate] a second, a rest, again; the rests are not all alike."""
        count = int(round(d / every))
        for c in range(count):
            start = (c + rng.uniform(-.13, .13)) * d / count
            f = hz * rng.uniform(1 - wob, 1 + wob)
            for p in range(pulses):
                k = seconds(.72 / rate)
                tt = np.arange(k) / SR
                x = np.sin(TAU * f * tt * (1 - .012 * tt * rate)) * np.sin(np.pi * np.arange(k) / k) ** 1.4
                put(out, x, (start + p / rate) % d, gain * (0.55 + .45 * min(1, p / 2)), True)
    chirper(2780, 9, 27, 1.23, .34, .004)
    chirper(3520, 4, 24, .80, .16, .005)
    chirper(3270, 5, 25, .97, .13, .005)
    chirper(3890, 3, 23, .67, .07, .006)
    # The meadow: hundreds of them, none to be told apart.
    far = np.zeros(n)
    for hz, r in ((2650, 41), (2980, 47), (3240, 53), (3610, 59)):
        far += noise(rng, n, lambda f, c=hz: np.exp(-((f - c) / 55) ** 2)) * (.5 + .5 * np.sin(TAU * round(r * d) / d * t)) * drift(rng, n, 6, .4)
    return out + .035 * far


# --- the world: voices ---------------------------------------------------------------------------------------------

def bird(rng, out, dark=5200, wet=.22):
    """Heard across a garden, not in the ear."""
    return outdoors(rng, filtered(out, low(dark, 1)), wet, .42, 3200, (.017, .038, .066), .4)


def great_tit(rng):
    """Bogatka: a two-note see-saw."""
    hi, lo = near(rng, 4350, .04), near(rng, 3300, .04)
    out = blank(2.4)
    at = 0.02
    for _ in range(rng.integers(3, 6)):
        put(out, whistle([(0, hi * .97), (.5, hi), (1, hi * .98)], .10), at, .7)
        put(out, whistle([(0, lo * 1.02), (1, lo)], .15), at + .13, 1)
        at += near(rng, .36, .03)
    return bird(rng, out[:seconds(at + .1)])


def chaffinch(rng):
    """Zięba: a run downhill that ends in a flourish."""
    out = blank(2.6)
    at, f, m = .02, near(rng, 4300, .07), int(rng.integers(10, 15))
    for i in range(m):
        k = i / m
        step = .115 - .035 * k
        c = f * (1 - .36 * k)
        put(out, whistle([(0, c * 1.12), (.5, c * .92), (1, c * .84)], step * .72), at, .45 + .55 * k)
        at += step
    put(out, whistle([(0, 2900), (.35, 4100), (.7, 2700), (1, 2500)], .19), at + .03, 1)
    put(out, whistle([(0, 2600), (1, 3500)], .09), at + .24, .6)
    return bird(rng, out[:seconds(at + .42)])


def blackbird(rng):
    """Kos: a few low fluted notes drawn into each other, then a scratchy afterthought."""
    out = blank(3.2)
    at = .02
    scale = np.array([1480, 1660, 1870, 1980, 2220, 2490])
    f = rng.choice(scale)
    for i in range(rng.integers(4, 7)):
        g = rng.choice(scale)
        d = rng.uniform(.16, .36)
        put(out, whistle([(0, f), (.25, f * 1.01), (.6, g), (1, g * rng.uniform(.94, 1.05))], d, ((0, 0), (.15, 1), (.75, .85), (1, 0)), (1, .10, .03)), at, rng.uniform(.7, 1))
        at += d + rng.uniform(.01, .09)
        f = g
    for _ in range(rng.integers(3, 7)):
        a, b = rng.uniform(3000, 5200, 2)
        put(out, whistle([(0, a), (1, b)], rng.uniform(.03, .07)), at, rng.uniform(.12, .28))
        at += rng.uniform(.05, .09)
    return bird(rng, out[:seconds(at + .1)], 4600, .28)


def sparrow(rng):
    """Wróbel: chirps, none quite like the last."""
    out = blank(1.9)
    at = .02
    for _ in range(rng.integers(3, 6)):
        c = near(rng, 3300, .12)
        put(out, whistle([(0, c * .85), (.35, c * 1.25), (1, c * .78)], rng.uniform(.07, .12), ((0, 0), (.2, 1), (.6, .7), (1, 0)), (1, .28, .10)), at, rng.uniform(.55, 1))
        at += rng.uniform(.19, .40)
    return bird(rng, out[:seconds(at)])


def swallow(rng):
    """Jaskółka: a hurried twitter thrown down in passing."""
    out = blank(1.7)
    at = .02
    for i in range(rng.integers(7, 12)):
        a = rng.uniform(2700, 4600)
        d = rng.uniform(.035, .08)
        put(out, whistle([(0, a), (.5, a * rng.uniform(.8, 1.35)), (1, a * rng.uniform(.75, 1.1))], d, ((0, 0), (.15, 1), (.7, .8), (1, 0)), (1, .16)), at, rng.uniform(.4, 1))
        at += d + rng.uniform(.012, .05)
    t = np.arange(seconds(.28)) / SR
    buzz = np.sin(TAU * (3300 * t - 1200 * t * t)) * (.5 + .5 * np.sign(np.sin(TAU * 38 * t))) * np.sin(np.pi * t / t[-1])
    put(out, filtered(buzz, low(4200)), at + .02, .4)
    return bird(rng, out[:seconds(at + .36)])


def crow(rng):
    """Wrona: two or three rough calls."""
    out = blank(2.2)
    at = .02
    for _ in range(rng.integers(2, 4)):
        d = near(rng, .32, .12)
        n = seconds(d)
        t = np.arange(n) / SR
        f = near(rng, 455, .04) * smooth([(0, .86), (.25, 1.04), (1, .84)], n) * (1 + .05 * noise(rng, n, low(60)))
        ph = np.cumsum(f) / SR
        saw = 2 * (ph % 1) - 1
        rough = saw * (.72 + .28 * np.sin(TAU * near(rng, 74, .1) * t)) + .25 * rng.standard_normal(n)
        voiced = filtered(rough, lambda q: np.exp(-(np.log2(np.maximum(q, 1) / 1180) / .55) ** 2) + .55 * np.exp(-(np.log2(np.maximum(q, 1) / 1900) / .35) ** 2) + .18 * np.exp(-(np.log2(np.maximum(q, 1) / 520) / .5) ** 2))
        put(out, voiced * smooth([(0, 0), (.12, 1), (.7, .85), (1, 0)], n), at, rng.uniform(.8, 1))
        at += d + rng.uniform(.18, .30)
    return bird(rng, out[:seconds(at)], 3400, .3)


def buzzard(rng):
    """Myszołów: a thin mew falling away, high up."""
    d = near(rng, .95, .1)
    f = near(rng, 2250, .04)
    x = whistle([(0, f * .88), (.10, f * 1.10), (.35, f), (1, f * .66)], d, ((0, 0), (.08, 1), (.35, .8), (1, 0)), (1, .30, .10))
    n = len(x)
    x *= 1 + .12 * noise(rng, n, low(90))
    return bird(rng, x, 3400, .45)


def owl(rng):
    """Puszczyk: a long hoot, a breath, and the wavering one."""
    out = blank(4.2)
    f = near(rng, 760, .04)

    def hoot(d, a, wobble=0.0):
        n = seconds(d)
        t = np.arange(n) / SR
        hz = f * smooth([(0, .93), (.2, 1.03), (.7, 1.0), (1, .90)], n)
        return tone(hz, smooth([(0, 0), (.15, 1), (.8, .8), (1, 0)], n) * (1 - wobble * .5 * (1 + np.sin(TAU * 8.5 * t))), (1, .09, .03)) * a
    put(out, hoot(.62, 1), .02)
    put(out, hoot(.10, .4), 2.0)
    put(out, hoot(1.15, .9, .75), 2.28)
    return bird(rng, out[:seconds(3.7)], 2200, .5)


def tit_winter(rng):
    """Sikory in winter: thin calls and a soft scold."""
    out = blank(1.6)
    at = .02
    for _ in range(rng.integers(2, 4)):
        c = near(rng, 5000, .03)
        put(out, whistle([(0, c * 1.03), (1, c * .97)], .055), at, .6)
        at += rng.uniform(.10, .14)
    at += .06
    for _ in range(rng.integers(4, 7)):
        put(out, whistle([(0, 3100), (.4, 3700), (1, 2900)], .042, harmonics=(1, .3)), at, .5)
        at += .062
    return bird(rng, out[:seconds(at + .05)], 4400)


def wings(rng):
    """A bird leaving a ridge close by: quick strokes that fade."""
    out = blank(.85)
    at, gap = .0, .062
    for i in range(11):
        k = i / 11
        put(out, sweep(rng, .06, [(0, 900), (.4, 640), (1, 420)], .7, [(0, 0), (.3, 1), (1, 0)], -.3), at, .9 * (1 - k) ** 1.2 + .06)
        at += gap * rng.uniform(.93, 1.07)
    return out


# name: recipe, how many variants, loudness (dB in its loudest moment), kind
SHORT = {
    'tiles': (tiles, 6, -20), 'tiles_snow': (tiles_snow, 3, -23), 'tiles_wet': (tiles_wet, 4, -20), 'slump': (slump, 3, -22), 'splash': (splash, 3, -22),
    'tile_laid': (tile_laid, 4, -20), 'timber': (timber, 3, -20), 'batten': (batten, 4, -21), 'board': (board, 4, -20), 'boards': (boards, 5, -21), 'block': (block, 5, -20), 'slab': (slab, 2, -20),
    'digging': (digging, 2, -20), 'filling': (filling, 2, -20), 'pouring': (pouring, 2, -20), 'plaster': (plaster, 2, -22), 'lawn': (lawn, 1, -23), 'pane': (pane, 3, -21), 'rail': (rail, 4, -22),
    'window_open': (window_open, 2, -21), 'window_close': (window_close, 2, -20), 'door_open': (door_open, 2, -21), 'door_close': (door_close, 2, -20),
    'garage_open': (lambda r: garage(r, True), 1, -20), 'garage_close': (lambda r: garage(r, False), 1, -20), 'gate_open': (lambda r: gate(r, True), 1, -21), 'gate_close': (lambda r: gate(r, False), 1, -21),
    'wicket_open': (lambda r: wicket(r, True), 1, -21), 'wicket_close': (lambda r: wicket(r, False), 1, -20),
    'latch': (latch, 2, -21), 'plant_lift': (plant_lift, 2, -22), 'plant_down': (plant_down, 3, -20), 'plant_gone': (plant_gone, 2, -22), 'ratchet': (ratchet, 3, -22),
    'ui_rest': (ui_rest, 2, -23), 'ui_look': (ui_look, 1, -23), 'ui_snap': (ui_snap, 2, -23), 'ui_key': (ui_key, 4, -25), 'ui_saved': (ui_saved, 1, -22), 'ui_undo': (ui_undo, 1, -23), 'ui_refused': (ui_refused, 1, -22),
    'ui_switch': (ui_switch, 2, -24),
}
VOICE = {
    'great_tit': (great_tit, 3), 'chaffinch': (chaffinch, 3), 'blackbird': (blackbird, 4), 'sparrow': (sparrow, 3), 'swallow': (swallow, 3), 'crow': (crow, 3), 'buzzard': (buzzard, 2),
    'owl': (owl, 2), 'tit_winter': (tit_winter, 3), 'wings': (wings, 2),
}
BED = {'wind': bed_wind, 'edge': bed_edge, 'rain': bed_rain, 'shower': bed_shower, 'falls': bed_falls, 'crickets': bed_crickets}
