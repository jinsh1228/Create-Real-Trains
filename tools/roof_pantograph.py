"""Generate the roof collector base and the complete folded inventory model.
Coordinates are in sixteenths. The north-facing linkage folds toward positive Z.
"""
from math import cos, radians, tan
import json
from pathlib import Path

ART = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/create_real_trains'
PALETTE = {
    'carbon': 'black_concrete', 'rubber': 'gray_terracotta', 'frame': 'gray_concrete',
    'tube': 'polished_andesite', 'alloy': 'smooth_stone', 'bolt': 'iron_block',
    'bell': 'quartz_block_top', 'shade': 'light_gray_concrete', 'braid': 'exposed_copper',
    'lug': 'copper_block', 'marker': 'yellow_concrete', 'particle': 'gray_concrete'
}
DIRECTIONS = ('north', 'east', 'south', 'west')
TEXTURES = {k: 'minecraft:block/' + v for k, v in PALETTE.items()}


def make_models():
    parts = []

    def cuboid(material, x, y, z, w, h, d, axis=None, angle=0):
        # Centred cuboids. Keep the UVs within the clean central area of each material.
        faces = {}
        for side, u, v in [('up', w, d), ('down', w, d), ('east', d, h),
                           ('west', d, h), ('north', w, h), ('south', w, h)]:
            u, v = min(6, max(1, u)), min(6, max(1, v))
            faces[side] = {'texture': '#' + material, 'uv': [8-u, 8-v, 8+u, 8+v]}
        part = {'from': [round(a-b/2, 4) for a, b in zip((x, y, z), (w, h, d))],
                'to': [round(a+b/2, 4) for a, b in zip((x, y, z), (w, h, d))],
                'faces': faces}
        if angle:
            part['rotation'] = {'axis': axis, 'angle': angle,
                                'origin': [round(q, 4) for q in (x, y, z)]}
        parts.append(part)

    def pin(x, y, z, width, diameter):
        # The rotating bearing has an octagonal cross section and a bright end cap.
        cuboid('frame', x, y, z, width, diameter, diameter)
        cuboid('frame', x, y, z, width-.02, diameter, diameter, 'x', 45)
        cuboid('bolt', x, y, z, width+.11, diameter*.53, diameter*.53)

    # Four porcelain stacks with metal feet, a shadow under each skirt and a top cap.
    for x in (2.55, 13.45):
        for z in (1.6, 13.3):
            cuboid('rubber', x, .09, z, 2.30, .18, 2.10)
            cuboid('frame', x, .25, z, 1.92, .18, 1.78)
            cuboid('shade', x, .93, z, .82, 1.26, .82)
            for row in range(3):
                y = .51 + row*.37
                size = 1.33 - .04*row
                cuboid('bell', x, y, z, size, .16, size)
                cuboid('bell', x, y-.004, z, size, .14, size, 'y', 45)
            cuboid('tube', x, 1.51, z, 1.18, .22, 1.18)

    # Welded side sills and pin carriers. The outer restraint springs sit below the arms.
    for z in (1.6, 13.3):
        cuboid('frame', 8, 1.785, z, 12.15, .33, .94)
        cuboid('alloy', 8, 1.983, z, 12.28, .085, .99)
    for side in (-1, 1):
        x = 8 + side*5.45
        cuboid('frame', x, 1.79, 7.45, .63, .31, 10.78)
        cuboid('tube', x, 1.99, 7.45, .72, .09, 10.78)
        for z in (1.6, 13.3):
            cuboid('bolt', x, 2.09, z, .35, .13, .35, 'y', 45)
        x = 8 + side*3.84
        cuboid('frame', x, 2.26, 1.6, .73, .55, 1.04)
        pin(x, 2.4, 1.6, .79, .63)
        cuboid('tube', x, 2.05, 7.56, .17, .17, 11.56)
        cuboid('frame', x, 2.05, 8.45, .45, .45, 5.45)
        for z in (5.7, 6.14, 10.76, 11.2):
            cuboid('alloy', x, 2.05, z, .54, .54, .18)
        cuboid('braid', x, 2.05, 12.94, .54, .52, .52)
    cuboid('tube', 8, 2.4, 1.6, 9.40, .48, .48)
    cuboid('frame', 8, 2.4, 1.6, 2.04, .65, .65)
    cuboid('frame', 8, 1.87, 10.9, 10.82, .19, .45)
    cuboid('lug', 2.55, 2.16, 10.9, 1.18, .30, .72)
    cuboid('bolt', 2.55, 2.39, 10.9, .43, .17, .43, 'y', 45)
    cuboid('marker', 13.45, 2.06, 8.55, .65, .06, 1.55)
    base = list(parts)

    # The placed block has only this frame. The block entity animates the upper mechanism.
    # The item also needs the passive folded linkage. Its three pivots line up with the renderer.
    def dogleg(x, start, y, end, final_y, material, width, thickness):
        midpoint = start + .43*(end-start)
        dz = (final_y-y)/tan(radians(22.5))
        direction = 1 if end > start else -1
        first = midpoint - direction*dz/2
        last = midpoint + direction*dz/2
        cuboid(material, x, y, (start+first)/2, width, thickness, abs(first-start)+.08)
        cuboid(material, x, (y+final_y)/2, midpoint, width-.008, thickness,
               dz/cos(radians(22.5))+.10, 'x', -22.5*direction)
        cuboid(material, x, final_y, (last+end)/2, width, thickness, abs(last-end)+.08)

    dogleg(8, 1.6, 2.4, 23.68, 3.92, 'tube', 1.21, .86)
    dogleg(10.46, 1.6, 2.32, 23.68, 3.82, 'frame', .27, .27)
    cuboid('frame', 8, 2.4, 5.65, 1.36, 1.01, .70)
    cuboid('braid', 8, 3.92, 21.7, 1.34, .96, .30)
    pin(8, 3.92, 23.68, 5.92, .89)
    for side in (-1, 1):
        x = 8 + side*1.76
        dogleg(x, 23.68, 3.92, 8, 5.28, 'frame', .55, .53)
        cuboid('alloy', x, 4.02, 22.75, .62, .47, .55)
        cuboid('braid', x, 4.0, 23.68, .23, .93, .95, 'x', 45)
        cuboid('tube', 8 + side*3.22, 5.59, 8, .59, .64, 3.64)
        cuboid('frame', 8 + side*3.22, 5.24, 8, .73, .52, .84)
    pin(8, 5.28, 8, 7.28, .53)
    # Carbon inserts carry the contact surface at Y=6.4, centred at X=Z=8.
    for z in (6.54, 9.46):
        cuboid('tube', 8, 5.99, z, 19.40, .38, .50)
        cuboid('carbon', 8, 6.29, z, 19.12, .22, .45)
        for side in (-1, 1):
            cuboid('alloy', 8+side*10.27, 6.02, z, 1.40, .30, .40)
            cuboid('frame', 8+side*11.84, 5.61, z, 2.14, .37, .38, 'z', -22.5*side)
            cuboid('tube', 8+side*13.12, 4.83, z, 1.18, .33, .36, 'z', -45*side)
            cuboid('alloy', 8+side*13.51, 4.06, z, .28, .83, .31)
    return base, parts


def generate():
    base, complete = make_models()
    variants = {f'facing={facing}': {'model': 'create_real_trains:block/pantograph_base', 'y': 90*i}
                for i, facing in enumerate(DIRECTIONS)}
    for key, parts in [('pantograph_base', base), ('pantograph', complete)]:
        model = {'parent': 'minecraft:block/block', 'textures': TEXTURES, 'elements': parts}
        path = ART / f'models/block/{key}.json'
        path.write_text(json.dumps(model, separators=(',', ':')) + '\n', encoding='utf8')
    item = {'parent': 'create_real_trains:block/pantograph', 'display': {
        'gui': {'rotation': [33, 211, 0], 'translation': [-.25, 1.5, 0], 'scale': [.50]*3},
        'ground': {'translation': [0, 3, 0], 'scale': [.37]*3},
        'fixed': {'rotation': [33, 180, 0], 'translation': [0, 1.5, 0], 'scale': [.50]*3},
        'firstperson_righthand': {'rotation': [0, 210, 0], 'translation': [0, 2, 0], 'scale': [.33]*3},
        'thirdperson_righthand': {'rotation': [65, 45, 0], 'translation': [0, 2.5, 0], 'scale': [.30]*3}
    }}
    for filename, payload in [('blockstates/pantograph.json', {'variants': variants}),
                              ('models/item/pantograph.json', item)]:
        (ART / filename).write_text(json.dumps(payload, indent=2)+'\n', encoding='utf8')


if __name__ == '__main__':
    generate()
