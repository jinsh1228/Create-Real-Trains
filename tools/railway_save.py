"""Read the native LineGrid and mounted traction storage of a closed CRT save."""
from math import floor, isfinite
from pathlib import Path
import re
import uuid

import nbtlib

ROOT = Path(__file__).resolve().parents[1]
VERSIONS = dict(line.split('=', 1) for line in (ROOT / 'gradle.properties').read_text(encoding='utf-8').splitlines()
                if re.match(r'^[a-z_]+_version=', line))


def version(text):
    if not re.fullmatch(r'[0-9]+(?:[.][0-9]+)+(?:[-+][a-zA-Z0-9_.-]+)?', text):
        raise ValueError('Expected a numeric release version')
    return text


def dependencies(release):
    return {'crt': release, 'minecraft': VERSIONS['minecraft_version'],
            'neoforge': VERSIONS['neo_version'], 'create': VERSIONS['create_version']}


def block_pos(value):
    # Minecraft packs X, Z and Y into a signed long with widths 26, 26 and 12.
    def signed(number, bits):
        sign = 1 << (bits - 1)
        return ((number + sign) & (2 * sign - 1)) - sign
    value = int(value)
    return signed(value >> 38, 26), signed(value, 12), signed(value >> 12, 26)


class Catenary:
    def __init__(self, source, nominal, height, allow_outage=False):
        path = source / 'data/crt_catenary.dat'
        if not path.is_file():
            raise ValueError(f'Missing native CRT grid {path}. Regenerate the fixture with the current world builder.')
        data = nbtlib.load(path)['data']
        self.links = {}
        self.supports = 0
        self.feeds = {}
        self.nominal = nominal
        self.height = height
        for tag in data['Spans']:
            pos = block_pos(tag['P'])
            edges = {block_pos(other) for other in tag['Edges']}
            flags = int(tag['Flags'])
            if pos in self.links or pos in edges or len(edges) != len(tag['Edges']) or flags & 4:
                raise ValueError(f'Duplicate or broken catenary node at {pos}')
            if int(tag['H']) != height or not all(isfinite(float(tag[k])) for k in 'XYZ'):
                raise ValueError(f'Invalid catenary geometry at {pos}')
            self.links[pos] = edges
            self.supports += bool(flags & 2)
        if not self.links:
            raise ValueError('No catenary nodes in the native grid')
        for pos, ends in self.links.items():
            if not ends or any(pos not in self.links.get(end, ()) for end in ends):
                raise ValueError(f'Isolated contact or non-reciprocal edge at {pos}')
        for tag in data['Feeds']:
            pos = block_pos(tag['P'])
            capacity = float(tag['KW'])
            if pos in self.feeds or int(tag['V']) != nominal or tag['Relay'] or not isfinite(capacity) or capacity < 0:
                raise ValueError(f'Unexpected test supply at {pos}')
            # RailPower.testPath puts the test source three blocks east of the first rail.
            if (pos[0] - 3, pos[1], pos[2]) not in self.links:
                raise ValueError(f'Test supply is missing its first rail at {pos}')
            self.feeds[pos] = capacity
        if not self.feeds or (not allow_outage and min(self.feeds.values()) <= 0):
            raise ValueError('Test supply missing or offline')
        # Match LineGrid.nearest, including its BlockPos tie-breaker (Y, Z, X).
        # The first rail is exactly three blocks away, so the search can stay local.
        reached = set()
        todo = []
        offsets = sorted((dx * dx + dy * dy + dz * dz, dy, dz, dx)
                         for dx in range(-3, 4) for dy in range(-3, 4) for dz in range(-3, 4))
        for x, y, z in self.feeds:
            for _, dy, dz, dx in offsets:
                rail = x + dx, y + dy, z + dz
                if rail in self.links:
                    todo.append(rail)
                    break
        while todo:
            node = todo.pop()
            if node not in reached:
                reached.add(node)
                todo.extend(self.links[node] - reached)
        if len(reached) != len(self.links):
            raise ValueError('Fixture has a disconnected section without its own source')

    def check_path(self, rails):
        previous = None
        for pos in rails:
            if pos not in self.links or previous is not None and pos not in self.links[previous]:
                raise ValueError(f'Missing contact between {previous} and {pos}')
            previous = pos

    def summary(self):
        return {'power_data': 'crt_catenary.dat', 'catenary_volts': self.nominal, 'catenary_height': self.height,
                'catenary_contacts': len(self.links), 'catenary_spans': sum(map(len, self.links.values())) // 2,
                'catenary_supports': self.supports, 'feeders': len(self.feeds),
                'sources': [{'pos': pos, 'capacity_kw': self.feeds[pos]} for pos in sorted(self.feeds)]}


def design_rails(holders, height):
    """Match DevWires.electrify interpolation, including Java rounding at half-block coordinates."""
    previous = None
    for x, y, z in holders:
        point = x, y - height, z
        if previous is None:
            yield point
        else:
            delta = tuple(b - a for a, b in zip(previous, point))
            count = max(map(abs, delta))
            for step in range(1, count + 1):
                yield tuple(p + floor(d * (step / count) + .5) for p, d in zip(previous, delta))
        previous = point


def equipment(train):
    """Read one saved position per carriage and count the actual mounted battery storages."""
    owner = str(uuid.UUID(bytes=b''.join(int(x).to_bytes(4, 'big', signed=True) for x in train['Id'])))
    cells = []
    collectors = []
    for index, car in enumerate(train['Carriages']):
        if car['FirstBogey']['BogeyData'].get('CRTCollector', 0):
            collectors.append(index)
        # A carriage crossing dimensions can have repeated copies of the same mounted storage.
        mounted = {}
        for position in car.get('EntityPositioning', []):
            for item in position.get('items', []):
                data = item['storage']
                if str(data['type']) != 'create_real_trains:underfloor_accumulator':
                    continue
                charge = float(data['charge'])
                pos = tuple(map(int, item['pos']))
                if not 0 <= charge <= 1 or str(data.get('bound_train', '')) != owner:
                    raise ValueError(f'Invalid mounted battery at {pos} on train {owner}')
                if mounted.setdefault(pos, charge) != charge:
                    raise ValueError(f'Conflicting stored charge at {pos} on train {owner}')
        cells.extend(mounted.values())
    return {'collectors': collectors, 'battery_count': len(cells), 'charge': sum(cells)}
