"""The instruments the app's sounds are made with: numpy and nothing else. No recording is read anywhere.

Three ways of making a sound, each a model of what happens:
  modal   something is struck and rings at its own few frequencies, each dying at its own rate (clay, wood, metal, glass)
  grains  very many tiny contacts (soil, leaves, rain, a slurry), each a click of its own size and colour
  air     shaped noise whose colour moves (wind, water, a swinging leaf)

Everything that has to loop is made in the frequency domain or placed round a circle, so its end is its beginning.
"""
import numpy as np

SR = 32000
TAU = 2 * np.pi


def seconds(t):
    return int(round(t * SR))


def blank(t):
    return np.zeros(seconds(t))


def lerp(points, n):
    """A line through (share of the way, value) pairs."""
    x, y = zip(*points)
    return np.interp(np.linspace(0, 1, n), x, y)


def smooth(points, n):
    """The same with eased corners: no kink a filter would ring at."""
    a = lerp(points, n)
    w = max(3, n // 40) | 1
    k = np.hanning(w + 2)[1:-1]
    return np.convolve(np.pad(a, w // 2, mode='edge'), k / k.sum(), 'valid')


def spectrum(x, curve):
    """Filter [x] with a gain curve over frequency; zero phase, and periodic when x is."""
    n = len(x)
    f = np.fft.rfftfreq(n, 1 / SR)
    return np.fft.irfft(np.fft.rfft(x) * curve(f), n)


def filtered(x, curve, pad=0.05):
    """As [spectrum] for a sound that does not loop: nothing wraps round into its start."""
    p = seconds(pad)
    return spectrum(np.concatenate([np.zeros(p), x, np.zeros(p)]), curve)[p:p + len(x)]


def band(lo, hi, steep_lo=2, steep_hi=2, tilt=0.0):
    """A band with soft shoulders; tilt in dB an octave inside it."""
    mid = np.sqrt(lo * hi)

    def curve(f):
        g = np.maximum(f, 1e-3)
        a = 1 / np.sqrt(1 + (lo / g) ** (2 * steep_lo)) / np.sqrt(1 + (g / hi) ** (2 * steep_hi))
        return a * (g / mid) ** (tilt / 6.02)
    return curve


def low(hz, steep=2):
    return lambda f: 1 / np.sqrt(1 + (f / hz) ** (2 * steep))


def high(hz, steep=2):
    return lambda f: 1 / np.sqrt(1 + (hz / np.maximum(f, 1e-3)) ** (2 * steep))


def noise(rng, n, curve):
    x = spectrum(rng.standard_normal(n), curve)
    return x / np.sqrt(np.mean(x * x))


def drift(rng, n, waves, depth=1.0):
    """A slow wandering envelope, 0..1, that comes round after n samples; [waves]: about how many swells it has."""
    t = np.arange(n) / n
    k = np.arange(1, int(waves * 2) + 1)
    a = np.exp(-((k - waves) / (waves * 0.8)) ** 2) * rng.uniform(0.4, 1.0, len(k))
    x = sum(a_ * np.sin(TAU * (k_ * t + p)) for a_, k_, p in zip(a, k, rng.random(len(k))))
    x = (x - x.min()) / (x.max() - x.min())
    return 1 - depth + depth * x


def put(out, x, at, gain=1.0, loop=False):
    """Lay x into out at a time in seconds; round the end when it loops."""
    i = seconds(at)
    if loop:
        idx = (i + np.arange(len(x))) % len(out)
        np.add.at(out, idx, x * gain)
        return out
    j = min(len(out), i + len(x))
    if j > max(i, 0):
        out[max(i, 0):j] += x[max(-i, 0):j - i] * gain
    return out


def contact(ms, n):
    """The push of one body on another: half a sine, soft when long."""
    k = max(2, seconds(ms / 1000))
    x = np.zeros(n)
    x[:k] = np.sin(np.pi * np.arange(k) / k)[:n] ** 1.5
    return x


def modal(rng, dur, modes, ms=0.8, grit=0.0, grit_hz=(800, 5000), grit_ms=6.0):
    """Struck: [modes] are (hertz, decay to a thousandth in ms, amplitude); [ms] the length of the blow; [grit] its roughness."""
    n = seconds(dur)
    t = np.arange(n) / SR
    ring = np.zeros(n)
    for hz, t60, amp in modes:
        ring += amp * np.exp(-6.9 * t / (t60 / 1000)) * np.sin(TAU * hz * t + rng.uniform(-0.3, 0.3))
    m = 2 * n
    x = np.fft.irfft(np.fft.rfft(ring, m) * np.fft.rfft(contact(ms, n), m), m)[:n]
    x /= np.max(np.abs(x)) + 1e-9
    if grit:
        g = noise(rng, n, band(*grit_hz)) * np.exp(-t * 1000 / grit_ms)
        x += grit * g / (np.max(np.abs(g)) + 1e-9)
    return x


def near(rng, value, share):
    return value * rng.uniform(1 - share, 1 + share)


def grains(rng, dur, rate, hz=(700, 4000), ms=(0.4, 3.0), heavy=1.6, shape=None, loop=False):
    """Tiny contacts at random moments. [rate] a second at its fullest, [shape](0..1) thins it over time; sizes follow a power law."""
    n = seconds(dur)
    out = np.zeros(n)
    count = rng.poisson(rate * dur)
    for _ in range(count):
        u = rng.random()
        if shape is not None and rng.random() > shape(u):
            continue
        size = min((1 - rng.random()) ** (-1 / heavy), 9) / 9
        f = np.exp(rng.uniform(np.log(hz[0]), np.log(hz[1]))) * (1.15 - 0.5 * size)
        k = max(8, seconds(rng.uniform(*ms) / 1000 * (0.7 + size) * 3))
        t = np.arange(k) / SR
        g = np.sin(TAU * f * t + rng.uniform(0, TAU)) * np.exp(-t * 5 / (k / SR)) * np.minimum(1, t * SR / 5)
        put(out, g, u * dur, size, loop)
    return out


def bubble(rng, hz, ms=30, rise=0.25):
    """A drop closing over its bubble: a tone that dies quickly and rises a little."""
    n = seconds(ms / 1000 * 1.6)
    t = np.arange(n) / SR
    f = hz * (1 + rise * t / (ms / 1000))
    return np.sin(TAU * np.cumsum(f) / SR) * np.exp(-t * 5000 / ms) * np.minimum(1, t * SR / 12)


def sweep(rng, dur, centre, width, level, colour=0.0):
    """Air in motion: a band of noise whose middle follows [centre] (points in hertz) and whose strength follows [level]."""
    n = seconds(dur)
    size, hop = 1024, 256
    x = rng.standard_normal(n + 2 * size)
    win = np.hanning(size)
    out = np.zeros(len(x))
    f = np.fft.rfftfreq(size, 1 / SR)
    frames = range(0, len(x) - size, hop)
    share = lambda i: np.clip((i + size / 2 - size) / n, 0, 1)
    cx, cy = zip(*centre)
    for i in frames:
        c = np.interp(share(i), cx, cy)
        g = np.exp(-(np.log2(np.maximum(f, 1) / c) / width) ** 2) * (np.maximum(f, 1) / c) ** colour
        out[i:i + size] += np.fft.irfft(np.fft.rfft(x[i:i + size] * win) * g, size) * win
    out = out[size:size + n]
    out /= np.sqrt(np.mean(out * out)) + 1e-9
    return out * smooth(level, n)


def tone(freq, amp, harmonics=(1.0,), vibrato=None):
    """A whistle whose pitch is [freq] (hertz, per sample) and loudness [amp]."""
    f = freq if vibrato is None else freq * (1 + vibrato)
    phase = TAU * np.cumsum(f) / SR
    return amp * sum(h * np.sin((k + 1) * phase) for k, h in enumerate(harmonics))


def whistle(points, dur, amp=((0, 0), (0.12, 1), (0.8, 0.8), (1, 0)), harmonics=(1.0, 0.05)):
    n = seconds(dur)
    x, y = zip(*points)
    hz = np.exp(np.interp(np.linspace(0, 1, n), x, np.log(y)))
    w = max(3, n // 30) | 1
    hz = np.convolve(np.pad(hz, w // 2, mode='edge'), np.ones(w) / w, 'valid')
    return tone(hz, smooth(amp, n), harmonics)


def outdoors(rng, x, wet=0.1, t60=0.25, dark=2500, early=(0.011, 0.023, 0.041), tail=None):
    """The place it is heard in: a few first echoes and a short dark tail. A dry sound out of a phone is a toy's."""
    tail = t60 if tail is None else tail
    n = len(x) + seconds(tail)
    k = seconds(t60)
    ir = np.zeros(k)
    ir[0] = 1
    t = np.arange(k) / SR
    ir += wet * filtered(rng.standard_normal(k) * np.exp(-6.9 * t / t60), band(250, dark)) * 0.25
    for d in early:
        ir[seconds(d)] += wet * rng.choice([-1, 1]) * rng.uniform(0.5, 1)
    m = n + k
    return np.fft.irfft(np.fft.rfft(x, m) * np.fft.rfft(ir, m), m)[:n]


# --- measuring -----------------------------------------------------------------------------------------------------

def heard(x):
    """What an ear and a phone's speaker make of it: the K curve of BS.1770, and nothing much under 250 Hz."""
    def curve(f):
        g = np.maximum(f, 1)
        shelf = 10 ** (4 / 20 * 1 / (1 + (1500 / g) ** 3))
        return shelf / np.sqrt(1 + (250 / g) ** 4)
    return filtered(x, curve)


def loudness(x, window=0.06):
    """The loudest [window] of it, dB."""
    y = heard(np.concatenate([x, blank(window)])) ** 2
    k = seconds(window)
    c = np.cumsum(np.concatenate([[0], y]))
    return 10 * np.log10(max(1e-12, np.max(c[k:] - c[:-k]) / k))


def finish(x, level=-20.0, peak=-3.0, fade=0.012, window=0.06):
    """Out of the speaker's dead band, faded at both ends, as loud as every other sound of its kind."""
    x = filtered(x, lambda f: high(170, 3)(f) * low(9500, 3)(f))
    # Nothing is stored after the last of it can be heard.
    kept = np.nonzero(np.abs(x) > np.max(np.abs(x)) * 10 ** (-52 / 20))[0]
    x = x[:kept[-1] + 1].copy()
    a = seconds(0.0015)
    x[:a] *= np.linspace(0, 1, a)
    b = min(len(x) // 3, seconds(fade))
    x[-b:] *= np.linspace(1, 0, b) ** 2
    x = x * 10 ** ((level - loudness(x, window)) / 20)
    top = 20 * np.log10(np.max(np.abs(x)) + 1e-9)
    if top > peak:
        # A hard knock is rounded off rather than turned down with everything behind it.
        limit = 10 ** (peak / 20)
        x = limit * np.tanh(x / limit * 1.0)
    return x
