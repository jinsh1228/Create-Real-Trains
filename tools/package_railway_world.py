"""Package a closed, verified railwayWorld save. Development dependency: nbtlib 2.0.4."""
import argparse
import hashlib
import gzip
import io
import json
from pathlib import Path
import zipfile

import nbtlib

from railway_save import ROOT, VERSIONS, Catenary, dependencies, equipment, version


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('save', type=Path)
    parser.add_argument('--version', default=VERSIONS['mod_version'], type=version)
    args = parser.parse_args()
    NAME = 'crt-railway-test-' + args.version
    source = args.save.resolve()
    railways = nbtlib.load(source / 'data/create_tracks.dat')['data']
    assemblies = nbtlib.load(source / 'data/create_frontier_science_train_assemblies.dat')['data']
    grid = Catenary(source, 3000, 6, allow_outage=True)
    trains = railways['Trains']
    assert len(trains) == len(assemblies['Trains']) == 4, 'Four real trains and four saved assemblies are required'
    assert {tuple(t['Id']) for t in trains} == {tuple(a['Id']) for a in assemblies['Trains']}
    assert all(a['Valid'] and a['Performance']['Kilograms'] > 0 for a in assemblies['Trains'])
    assert sum(len(g['Points'].get('create:station', [])) for g in railways['RailGraphs']) == 8
    capacity = (-512, -60, 16) in grid.links
    left = -512 if capacity else -240
    assert len(grid.links) == (17 - left) * 3
    assert set(grid.feeds) == {(19, -60, z) for z in (16, 32, 48)}
    for z in (16, 32, 48):
        grid.check_path((x, -60, z) for x in range(left, 17))
    assert all(a['Performance']['Version'] == 3 for a in assemblies['Trains'])
    stock = [equipment(train) for train in trains]
    assert sum(bool(record['collectors']) for record in stock) == 3
    counts = sorted(record['battery_count'] for record in stock)
    assert counts in ([0] * 4, [2] * 4), 'Expected either stock or four two-cell cab rigs'
    outage = max(grid.feeds.values()) == 0
    if outage:
        assert all(record['charge'] > 0 for record in stock), 'Battery-only run needs stored charge'
    else:
        assert min(grid.feeds.values()) > 0, 'Partial feeder outage'
    for train in trains:
        assert train['Runtime']['Paused'] == 1 and abs(train['Speed']) < 1e-6, 'Park and pause every train before packaging'
        assert train['DoubleEnded'] and not train['Derailed']
        assert train['Carriages'][0]['FrontConductor'] == train['Carriages'][0]['BackConductor'] == 1
    level = nbtlib.load(source / 'level.dat')
    data = level['Data']
    data['LevelName'] = nbtlib.String('CRT Railway Test ' + args.version)
    data['SpawnX'], data['SpawnY'], data['SpawnZ'] = nbtlib.Int(12), nbtlib.Int(-59), nbtlib.Int(-8)
    data['SpawnAngle'] = nbtlib.Float(45)
    player = data['Player']
    player['Pos'] = nbtlib.List[nbtlib.Double]([28, -40, 24])
    player['Rotation'] = nbtlib.List[nbtlib.Float]([90, 33])
    player['Motion'] = nbtlib.List[nbtlib.Double]([0, 0, 0])
    player['FallDistance'] = nbtlib.Float(0)
    player['abilities']['flying'] = nbtlib.Byte(1)
    player['abilities']['mayfly'] = nbtlib.Byte(1)
    for key in ('RootVehicle', 'ShoulderEntityLeft', 'ShoulderEntityRight', 'enteredNetherPosition'):
        player.pop(key, None)
    metadata = {
        'world': NAME, **dependencies(args.version), **grid.summary(),
        'real_trains': 4, 'track_length': -left, 'battery_only': outage,
        'verification': 'Four assembled trains stopped with schedules paused. Three continuous electric test lines.',
        'trains': [{'name': json.loads(str(t['Name'])), 'id': list(map(int, t['Id'])), 'paused': bool(t['Runtime']['Paused']),
                    **record} for t, record in zip(trains, stock)],
        'assemblies': [{'id': list(map(int, a['Id'])), 'mass_kg': float(a['Performance']['Kilograms']),
                        'rated_watts': float(a['Performance']['RatedWatts']), 'mass_source': str(a['MassSource']),
                        'performance_version': int(a['Performance'].get('Version', 1)),
                        'seconds_to_95_percent': float(a['Performance']['SecondsTo95']),
                        'sound_profiles': [str(c.get('SoundProfile', '')) for c in a['Cars']]} for a in assemblies['Trains']],
    }
    if capacity:
        from audit_railway_power import region_chunks
        chunks = {}
        for path in (source / 'region').glob('*.mca'):
            for chunk in region_chunks(path.read_bytes()):
                chunks[(int(chunk['xPos']), int(chunk['zPos']))] = chunk
        # Validate the operating route and assembly apron.
        for x in range(-512, 17):
            for z in (0, 16, 32, 48):
                chunk = chunks[(x // 16, z // 16)]
                section, = [s for s in chunk['sections'] if int(s['Y']) == -4]
                states = section['block_states']
                palette = states['palette']
                bits = max(4, (len(palette) - 1).bit_length())
                index = (4 << 8) | ((z % 16) << 4) | (x % 16)
                per_long = 64 // bits
                selected = 0 if len(palette) == 1 else (int(states['data'][index // per_long]) >> ((index % per_long) * bits)) & ((1 << bits) - 1)
                assert str(palette[selected]['Name']) == 'create:track', f'Test route has a gap at {(x, -60, z)}'
        metadata['continuous_track_blocks_checked'] = 4 * 529
    output = ROOT / 'worlds' / f'{NAME}.zip'
    output.parent.mkdir(exist_ok=True)
    with zipfile.ZipFile(output, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for path in sorted(source.rglob('*')):
            if not path.is_file() or path.is_symlink():
                continue
            relative = path.relative_to(source)
            if relative.parts[0] in {'playerdata', 'advancements', 'stats', 'backups'} or path.name in {'session.lock', 'level.dat_old', 'TESTING.txt'}:
                continue
            if path.suffix in {'.log', '.lock', '.bak', '.tmp'}:
                continue
            if relative.as_posix() == 'level.dat':
                buffer = io.BytesIO()
                level.write(buffer)
                content = gzip.compress(buffer.getvalue(), mtime=0)
            else:
                content = path.read_bytes()
            info = zipfile.ZipInfo(f'{NAME}/{relative.as_posix()}', date_time=(2026, 11, 13, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            archive.writestr(info, content, compresslevel=9)
        guide_info = zipfile.ZipInfo(f'{NAME}/TESTING.txt', date_time=(2026, 11, 13, 0, 0, 0))
        guide_info.compress_type = zipfile.ZIP_DEFLATED
        supply = 'テスト給電停止中。蓄電池で走行。' if outage else '各線独立のDC 3000 V給電。'
        archive.writestr(guide_info,
                         f'CRT 鉄道試験ワールド {args.version}\n'
                         '4本ともHOMEに停車・往復時刻表は一時停止。空の手でブレイズバーナーの運転手を右クリックして再開。\n'
                         f'GTO/IGBT/SiCは{supply}Dieselは専用タンクの燃料で走行。\n')
    assert output.stat().st_size <= 8 * 1024 * 1024, 'Discord artifact size limit exceeded'
    metadata['zip_bytes'] = output.stat().st_size
    metadata['sha256'] = hashlib.sha256(output.read_bytes()).hexdigest()
    (output.parent / ('manifest-railway-' + args.version + '.json')).write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    sums = output.parent / 'SHA256SUMS'
    existing = [line for line in sums.read_text(encoding='utf-8').splitlines() if not line.endswith(output.name)] if sums.exists() else []
    sums.write_text('\n'.join(existing + [f"{metadata['sha256']}  {output.name}"]) + '\n', encoding='utf-8')
    print(json.dumps(metadata, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
