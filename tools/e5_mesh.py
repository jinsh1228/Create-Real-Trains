"""Small deterministic builder for CRT's quantised, batched carriage mesh format."""
from collections import defaultdict
import gzip
import math
import struct
from functools import lru_cache
from pathlib import Path
from PIL import Image, ImageFont


def add(a, b):
    return tuple(x+y for x, y in zip(a, b))


def sub(a, b):
    return tuple(x-y for x, y in zip(a, b))


def mul(a, k):
    return tuple(x*k for x in a)


def cross(a, b):
    x, y, z = a
    p, q, r = b
    return (y*r-z*q, z*p-x*r, x*q-y*p)


def unit(a):
    return mul(a, 1.0/math.hypot(*a))


class Palette:
    """Point-sampled paint swatches plus a shared sheet of static carriage lettering."""
    SIZE = 2048

    def __init__(self):
        self.rgb = {}
        self.rects = {}
        self.image = Image.new("RGBA", (self.SIZE, self.SIZE))
        self.shelves = []
        self.y = 4

    @staticmethod
    @lru_cache(maxsize=64)
    def font(size):
        return ImageFont.truetype(str(Path(__file__).resolve().parents[1]
                                 / "web/screens/shared/fonts/noto-sans-jp-bold.ttf"), size)

    def uv(self, color):
        i = self.rgb.setdefault(color, len(self.rgb))
        assert i < self.SIZE*4, "E5 paint strip full"
        return (((i % self.SIZE) + .5)/self.SIZE, (i//self.SIZE + .5)/self.SIZE)

    def decal(self, key, bitmap):
        if key in self.rects:
            return self.rects[key]
        w, h = bitmap.size
        shelf = min((s for s in self.shelves if s[0]+w+2 <= self.SIZE and h+2 <= s[2]),
                    key=lambda s:s[2], default=None)
        if shelf is None:
            assert self.y+h+2 <= self.SIZE and w+2 <= self.SIZE, "E5 decal sheet full"
            shelf = [0,self.y,h+2]
            self.shelves.append(shelf)
            self.y += h+2
        x, y = shelf[0]+1, shelf[1]+1
        self.image.paste(bitmap, (x, y))
        shelf[0] += w+2
        self.rects[key] = ((x+.5)/self.SIZE, (y+.5)/self.SIZE,
                           (x+w-.5)/self.SIZE, (y+h-.5)/self.SIZE)
        return self.rects[key]

    def write(self, path):
        for paint,i in self.rgb.items():
            self.image.putpixel((i%self.SIZE, i//self.SIZE), (*paint.to_bytes(3,"big"),255))
        path.parent.mkdir(parents=True, exist_ok=True)
        self.image.save(path,compress_level=9)
        print(f"{path.name}: {len(self.rgb)} paints, {len(self.rects)} decals, {self.y}px high")



class Mesh:
    def __init__(self, atlas):
        self.groups = defaultdict(list)
        self.screens = []
        self.atlas = atlas

    def quad(self, a, b, c, d, rgb, layer=3, group="cabin"):
        face = (a, b, c, d)
        normal = cross(sub(c, a), sub(d, b))
        if math.hypot(*normal) < .000001:
            return
        self.groups[group, layer].append((face, unit(normal), rgb))

    def decal(self, center, right, up, key, image, layer=3, group="cabin"):
        rect = self.atlas.decal(key, image)
        lo = sub(center, mul(add(right, up), .5))
        self.quad(lo, add(lo,right), add(add(lo,right),up), add(lo,up), rect, layer, group)

    def box(self, x1, y1, z1, x2, y2, z2, rgb, layer=3, group="cabin"):
        lo, hi = zip(*(sorted(axis) for axis in ((x1, x2), (y1, y2), (z1, z2))))
        x0, y0, z0 = lo
        x1, y1, z1 = hi
        v = [(x, y, z) for z in (z0, z1) for y in (y0, y1) for x in (x0, x1)]
        for i, j, k, l in [(0, 2, 3, 1), (4, 5, 7, 6), (0, 4, 6, 2),
                          (1, 3, 7, 5), (0, 1, 5, 4), (2, 6, 7, 3)]:
            self.quad(v[i], v[j], v[k], v[l], rgb, layer, group)

    def rod(self, a, b, radius, rgb, layer=3, group="cabin", sides=8):
        direction = unit(sub(b, a))
        right = mul(unit(cross(direction, (1, 0, 0) if abs(direction[1]) > .95 else (0, 1, 0))), radius)
        up = cross(direction, right)
        ring = []
        for i in range(sides):
            t = i*math.tau/sides
            ring.append(add(mul(right, math.cos(t)), mul(up, math.sin(t))))
        for i, p in enumerate(ring):
            q = ring[(i+1) % sides]
            self.quad(add(a, p), add(a, q), add(b, q), add(b, p), rgb, layer, group)
            if i % 2 == 0:
                r = ring[(i+2) % sides] if i+1 != sides else q
                self.quad(a, add(a, r), add(a, q), add(a, p), rgb, layer, group)
                self.quad(b, add(b, p), add(b, q), add(b, r), rgb, layer, group)

    def screen(self, center, right, up, kind):
        assert math.hypot(*cross(right, up)) > 1e-5
        origin = sub(center, mul(add(right, up), .5))
        self.screens.append((*origin, *right, *up, kind))

    def write(self, path):
        out = bytearray(struct.pack(">IH", 0x45323335, len(self.groups)))
        # Draw all opaque meshes first. The existing glass renderer sorts windows together.
        for (group, layer), faces in sorted(self.groups.items(), key=lambda row: row[0][1] == 1):
            name = group.encode("ascii")
            out += struct.pack(">H", len(name)) + name + struct.pack(">BI", layer, len(faces))
            for face, normal, rgb in faces:
                out += struct.pack(">bbb", *(round(127*c) for c in normal))
                for corner, (x, y, z) in enumerate(face):
                    if layer == 1 and group in ("windshield", "cabside"):
                        # Light tint in the forward field of view (66/255 opacity).
                        u, v = 200.5/256, 2.5/128
                    elif layer == 1:
                        # The shared CRT glazing image has its non-transparent glass above v=.75.
                        u = .40 + .24*math.sin(x+z)
                        v = min(.70, max(.05, .83 - (y-3)*.34))
                    elif isinstance(rgb, tuple):
                        u = rgb[0 if corner in (0, 3) else 2]
                        v = rgb[3 if corner < 2 else 1]
                    else:
                        u, v = self.atlas.uv(rgb)
                    out += struct.pack(">hhhHH", round(1000*x), round(1000*y), round(1000*z),
                                       round(65535*u), round(65535*v))
        out += struct.pack(">H", len(self.screens))
        for screen in self.screens:
            out += struct.pack(">9fB", *screen)
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(gzip.compress(out, compresslevel=8, mtime=0))
        print(f"{path.name}: {sum(map(len, self.groups.values()))} faces, {len(self.groups)} groups, "
              f"{len(self.screens)} screens, {path.stat().st_size} bytes")
