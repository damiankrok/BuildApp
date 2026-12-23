#!/usr/bin/env python3
"""Look at what `make.py` wrote, the codec's own work included:  python3 check.py <directory for the pictures>

One table (length, true peak, loudness, share of the energy a phone cannot play or that hurts, the step at a loop's seam) and
one picture per family: the wave above its spectrogram, 0 to 12 kHz, 70 dB from white to black. Needs Pillow for the pictures.
"""
import glob, os, re, subprocess, sys
import numpy as np
from PIL import Image, ImageDraw
from make import OUT, WRAP
from synth import SR


def read(path):
    raw = subprocess.run(['ffmpeg', '-v', 'error', '-i', path, '-f', 's16le', '-ac', '1', '-ar', str(SR), '-'], capture_output=True, check=True).stdout
    return np.frombuffer(raw, '<i2') / 32768


def lufs(path):
    said = subprocess.run(['ffmpeg', '-hide_banner', '-nostats', '-stream_loop', '3' if 'bed_' in path else '0', '-i', path, '-af', 'apad=pad_dur=0.5,ebur128=peak=true', '-f', 'null', '-'], capture_output=True, text=True).stderr
    momentary = [float(m) for m in re.findall(r'M:\s*(-?[\d.]+)', said)]
    return float(re.findall(r'I:\s*(-?[\d.]+)', said)[-1]), max(momentary, default=-99), float(re.findall(r'Peak:\s*(-?[\d.inf]+)', said)[-1])


def picture(x, wide, tall=150, top=12000):
    size = 1024
    pad = np.concatenate([np.zeros(size // 2), x, np.zeros(size)])
    at = np.linspace(0, len(x) - 1, wide).astype(int)
    frames = np.stack([pad[i:i + size] for i in at]) * np.hanning(size)
    s = 20 * np.log10(np.abs(np.fft.rfft(frames, axis=1)) / 128 + 1e-6)
    f = np.linspace(0, top, tall)
    rows = np.clip(np.round(f * size / SR).astype(int), 0, s.shape[1] - 1)
    v = np.clip((s[:, rows].T[::-1] + 72) / 70, 0, 1)
    rgb = np.stack([255 * v ** .8, 255 * v ** 1.7, 90 * np.sin(np.pi * v) + 160 * v ** 4], -1).astype(np.uint8)
    im = Image.new('RGB', (wide, tall + 52), (18, 22, 28))
    im.paste(Image.fromarray(rgb), (0, 52))
    d = ImageDraw.Draw(im)
    step = max(1, len(x) // wide)
    for c in range(wide):
        part = x[c * len(x) // wide:c * len(x) // wide + step]
        d.line([(c, 30 - 20 * part.max()), (c, 30 - 20 * part.min())], fill=(127, 227, 196))
    for k in (2, 4, 8):
        d.line([(0, 52 + tall - tall * k * 1000 / top), (6, 52 + tall - tall * k * 1000 / top)], fill=(255, 255, 255))
    return im


def main():
    out = sys.argv[1]
    os.makedirs(out, exist_ok=True)
    families = {}
    print(f'{"":18} {"s":>5} {"KB":>5} {"peak":>6} {"LUFS":>6} {"loudest":>7} {"<200Hz":>7} {">8kHz":>6}  seam')
    for path in sorted(glob.glob(os.path.join(OUT, '*.ogg'))):
        name = os.path.basename(path)[:-4]
        x = read(path)
        p = np.abs(np.fft.rfft(x)) ** 2
        f = np.fft.rfftfreq(len(x), 1 / SR)
        whole, moment, peak = lufs(path)
        seam = ''
        if name.startswith('bed_'):
            turn = len(x) - WRAP
            a = 1024
            lap = x[a + turn:a + turn + 512] - x[a:a + 512]
            seam = f'{20 * np.log10(np.sqrt(np.mean(lap ** 2)) / np.sqrt(np.mean(x ** 2))):.0f} dB'
        print(f'{name:18} {len(x) / SR:5.2f} {os.path.getsize(path) / 1024:5.0f} {peak:6.1f} {whole:6.1f} {moment:7.1f} {100 * p[f < 200].sum() / p.sum():6.1f}% {100 * p[f > 8000].sum() / p.sum():5.1f}%  {seam}')
        family = 'bed' if name.startswith('bed_') else 'voice' if name.startswith('voice_') else 'ui' if name.startswith('ui_') else 'work'
        families.setdefault(family, []).append((name, x))
    for family, all_ in families.items():
        shown = [(n, x) for n, x in all_ if family in ('bed', 'voice') or n.endswith('_0')]
        cell = 620 if family == 'bed' else 330
        cols = 2 if family == 'bed' else 4
        sheet = Image.new('RGB', (cols * (cell + 8), -(-len(shown) // cols) * 226), (10, 12, 15))
        for i, (n, x) in enumerate(shown):
            im = picture(x, cell)
            ImageDraw.Draw(im).text((5, 2), f'{n}  {len(x) / SR:.2f} s', fill=(230, 235, 240))
            sheet.paste(im, (i % cols * (cell + 8), i // cols * 226))
        sheet.save(os.path.join(out, f'spectrogram-{family}.png'))


if __name__ == '__main__':
    main()
