"""Build only the native power and signalling scenes. Requires nbtlib."""
import gzip
import io
from pathlib import Path

import nbtlib as n

OUT = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/create_real_trains/ponder'


class Scene:
    def __init__(self, size, height):
        self.size = n.List[n.Int]([size, height, size])
        self.palette = n.List[n.Compound]()
        self.blocks = n.List[n.Compound]()
        for x in range(size):
            for z in range(size):
                self.put(x, 0, z, 'minecraft:smooth_stone')

    def put(self, x, y, z, name, entity=None, **properties):
        name = name if ':' in name else 'create_real_trains:' + name
        state = n.Compound({'Name': n.String(name)})
        if properties:
            state['Properties'] = n.Compound({k: n.String(v) for k, v in properties.items()})
        if state not in self.palette:
            self.palette.append(state)
        block = n.Compound({'pos': n.List[n.Int]([x, y, z]), 'state': n.Int(self.palette.index(state))})
        if entity:
            block['nbt'] = n.Compound(entity)
        self.blocks.append(block)

    def save(self, name):
        buf = io.BytesIO()
        n.File({'DataVersion': n.Int(3955), 'size': self.size, 'palette': self.palette,
                'blocks': self.blocks, 'entities': n.List[n.Compound]()}).write(buf)
        (OUT / (name + '.nbt')).write_bytes(gzip.compress(buf.getvalue(), mtime=0))

    def track(self, x, z, axis):
        self.put(x, 1, z, 'create:track', shape=axis, waterlogged='false', has_be='false')

    def panel(self, x, y, name, label='', power=15):
        self.put(x, y, 5, name, {
            'id': n.String('create_real_trains:wayside_panel'), 'Label': n.String(label),
            'AspectPower': n.Int(power), 'RouteOpen': n.Byte(1)
        }, facing='north')


def electrification():
    s = Scene(11, 10)
    for x in range(11):
        s.track(x, 4, 'xo')
    for x in (1, 9):
        for y in range(1, 9):
            s.put(x, y, 6, 'catenary_mast')
    s.save('overhead_line')


def slab_track():
    """A short viaduct, with the actual CRT track directly on its deck."""
    s = Scene(11, 12)
    for x in range(11):
        for z in range(2, 8):
            s.put(x, 3, z, 'minecraft:light_gray_concrete')
        s.put(x, 4, 4, 'shinkansen_slab_track', shape='xo', waterlogged='false', has_be='false')
    for x in (1, 9):
        for z in range(3, 7):
            s.put(x, 2, z, 'minecraft:polished_andesite')
        for z in (4, 5):
            s.put(x, 1, z, 'minecraft:light_gray_concrete')
        for y in range(4, 12):
            s.put(x, y, 7, 'catenary_mast')
    s.save('shinkansen_slab_track')


def bridge(routes):
    s = Scene(11, 9)
    for x in (0, 10):
        for y in range(1, 7):
            s.put(x, y, 5, 'signal_mast', facing='north')
    for x in range(11):
        s.put(x, 7, 5, 'signal_bridge', facing='north')
    for z in range(11):
        for x in (3, 7):
            s.track(x, z, 'zo')
    if routes:
        signs = [('route_departure', '←|↑|→', 1), ('route_home', '←|↑|→', 3),
                 ('route_indicator', '4|5', 1), ('route_matrix', '1|2|14', 3),
                 ('route_shunt', '33LK:1|2|3', 2)]
        for i, (name, label, power) in enumerate(signs):
            x = 1 + i * 2
            s.panel(x, 6, 'shunting_signal' if i == 4 else 'signal_3')
            s.panel(x, 5, name, label, power)
    else:
        for i, (name, power) in enumerate([('signal_3', 0), ('signal_4', 9),
                                           ('signal_5', 2), ('shunting_signal', 15)]):
            x = 2 + 2*i
            s.panel(x, 6, 'signal_name', ['一場', '二場', '三場', '入換'][i])
            s.panel(x, 5, name, power=power)
            s.put(x, 4, 5, 'ats_p_confirmation', facing='north')
        s.put(8, 5, 6, 'minecraft:redstone_block')
    s.save('rail_routes' if routes else 'rail_gantry')


def platform():
    s = Scene(7, 6)
    for x in range(7):
        s.put(x, 1, 3, 'minecraft:stone_bricks')
        s.put(x, 1, 2, 'minecraft:yellow_concrete')
        s.put(x, 4, 3, 'minecraft:smooth_stone_slab', type='top', waterlogged='false')
    for x in (0, 6):
        for y in (2, 3):
            s.put(x, y, 3, 'minecraft:polished_andesite')
    s.put(3, 3, 3, 'platform_sign', {
        'id': n.String('create_real_trains:platform_sign'), 'Platform': n.String('11'),
        'Color': n.Int(0x80c241), 'RouteJa': n.String('山手線'), 'RouteEn': n.String('Yamanote Line'),
        'DirectionJa': n.String('池袋・新宿方面'), 'DirectionEn': n.String('for Ikebukuro & Shinjuku')
    }, design='classic', facing='north')
    s.save('platform_indicator')


if __name__ == '__main__':
    electrification()
    slab_track()
    bridge(False)
    bridge(True)
    platform()
