"""Bake the cloud density and lighting lookup. Run offline with NumPy and SciPy.
RG = periodic sky deck lighting and height, BA = isolated cumulus lighting and coverage.
All four channels are independent linear data. Never premultiply or convert to sRGB.
"""
from pathlib import Path
import numpy as np
from scipy.ndimage import gaussian_filter, map_coordinates

N = 512
rng = np.random.default_rng(1409)
y, x = np.indices((N, N), dtype=float)


def blur(values, r):
    return gaussian_filter(values, r, mode="wrap")


def turbulence():
    displacement = np.zeros_like(x)
    for r in (23, 10, 5, 2, 1):
        field = blur(rng.normal(size=x.shape), r)
        displacement += field * r**0.8 / field.std() * 0.43
    return displacement


def bake(bank):
    surface = np.full_like(x, -110.)
    # Unions of lobes, with smaller offshoots on the sunlit edges.
    for i in range(13 if bank else 138):
        if bank:
            cx = 80 + i * 30
            r = rng.uniform(51, 96) * (1 - 0.27 * abs(cx-256)/200)
            cy = rng.uniform(180, 238) + 32 * np.sin(i * 0.56)
        else:
            cx, cy = rng.uniform(0, N, 2)
            r = rng.uniform(24, 55)
        z = rng.uniform(-0.2, 0.72) * r
        for j in range(11):
            a = rng.uniform(0, 6.283)
            rad = rng.uniform(0.16, 0.60) * r if j else r
            d = (r - rad * 0.54) if j else 0
            ox = (cx + np.cos(a) * d) % N
            oy = (cy + np.sin(a) * d) % N
            extent = int(rad + 2)
            ix = np.arange(int(ox) - extent, int(ox) + extent + 1)
            iy = np.arange(int(oy) - extent, int(oy) + extent + 1)
            delta = rad**2 - (ix - ox)**2 - (iy[:, None] - oy)**2
            idx = np.ix_(iy % N, ix % N)
            cap = z + np.sqrt(delta.clip(min=0)) + (rad * 0.47 if j else 0)
            surface[idx] = np.maximum(surface[idx], np.where(delta > 0, cap, -110))
    wx, wy = turbulence(), turbulence()
    grid = [y + wy, x + wx]
    opacity = map_coordinates(blur((surface > -109).astype(float), 6), grid, mode="grid-wrap", order=1)
    if bank:
        opacity *= np.clip((y - 60) / 108, 0, 1) * np.clip((N-y-30)/60, 0, 1)
        opacity *= np.clip((np.minimum(x, N-x) - 16)/56, 0, 1)
    h = map_coordinates(blur(surface.clip(min=-13), 1.6), grid, mode="grid-wrap", order=1)
    h = blur(h + turbulence() * 0.56, 1.15)
    dy, dx = np.gradient(np.pad(blur(h, 2.2), 1, mode="wrap"))
    dy, dx = dy[1:-1, 1:-1], dx[1:-1, 1:-1]
    sunlight = (0.50 - 0.38*dx - 0.62*dy) / np.sqrt(1 + dx*dx + dy*dy)
    shadow = np.zeros_like(h)
    for i in range(3, 75, 4):
        blocker = np.roll(h, (-i, -round(i*0.61)), (0, 1)) - i*0.72
        shadow = np.maximum(shadow, blocker - h)
    exposure = np.exp(-blur(shadow, 4)*0.043)
    light = 0.13 + 0.31*exposure + 0.39*sunlight*exposure + 0.26*h / (135 if bank else 79)
    if bank:
        light += (y/N-0.45)*0.58
    return blur(light, 1.5), opacity if bank else (h+16)/110


lookup = np.stack((*bake(False), *bake(True)), axis=-1)
dest = Path(__file__).resolve().parents[1] / "app/src/main/assets/materials/clouds.rgba"
dest.write_bytes(np.rint(lookup.clip(0, 1)*255).astype("uint8").tobytes())
