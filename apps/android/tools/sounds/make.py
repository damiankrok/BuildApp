#!/usr/bin/env python3
"""Make every sound of the app from nothing:  python3 make.py [--wav DIR] [name ...]

Writes `app/src/main/assets/sound/*.ogg` (needs numpy, and ffmpeg with libvorbis). The seed of each file is its own name, so a
file made again is the same sound, and one recipe can be changed without touching the others. See `check.py` for looking at them.
"""
import hashlib, os, subprocess, sys
import numpy as np
from synth import SR, finish, heard, high, low, spectrum
from recipes import BED, SHORT, VOICE

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../../app/src/main/assets/sound')
# A loop is written with this much of its own beginning after its end. The player cuts one whole turn out of the middle,
# wherever the codec's padding has moved it, and lays the seam over itself.
WRAP = 4096


def source(name):
    return np.random.default_rng(int.from_bytes(hashlib.sha256(name.encode()).digest()[:8], 'little'))


def bed(name):
    x = spectrum(BED[name](source(name)), lambda f: high(170, 3)(f) * low(9000, 3)(f))
    x *= 10 ** (-24 / 20) / np.sqrt(np.mean(spectrum(x, lambda f: high(250, 2)(f)) ** 2))
    return np.concatenate([x, x[:WRAP]])


def every():
    for name in BED:
        yield 'bed_' + name, lambda n=name: bed(n), 3.0
    for name, (recipe, count) in VOICE.items():
        for i in range(count):
            yield f'voice_{name}_{i}', lambda r=recipe, k=f'{name}{i}': finish(r(source(k)), -20, -3, .06, .25), 3.0
    for name, (recipe, count, level) in SHORT.items():
        for i in range(count):
            yield f'{name}_{i}', lambda r=recipe, k=f'{name}{i}', l=level: finish(r(source(k)), l), 4.0


def write(path, x, quality):
    data = (np.clip(x, -1, 1) * 32767).astype('<i2').tobytes()
    codec = ['-c:a', 'pcm_s16le'] if path.endswith('.wav') else ['-c:a', 'libvorbis', '-q:a', str(quality), '-bitexact', '-serial_offset', '1']
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-f', 's16le', '-ar', str(SR), '-ac', '1', '-i', '-', '-map_metadata', '-1', *codec, path], input=data, check=True)


def main():
    args = sys.argv[1:]
    wav = args.pop(args.index('--wav') + 1) if '--wav' in args else None
    names = [a for a in args if a != '--wav']
    os.makedirs(OUT, exist_ok=True)
    for name, make, quality in every():
        if names and not any(name.startswith(n) for n in names):
            continue
        x = make()
        assert np.max(np.abs(x)) < 1, name
        write(os.path.join(OUT, name + '.ogg'), x, quality)
        if wav:
            os.makedirs(wav, exist_ok=True)
            write(os.path.join(wav, name + '.wav'), x, quality)
        print(f'{name:18} {len(x) / SR:5.2f} s')


if __name__ == '__main__':
    main()
