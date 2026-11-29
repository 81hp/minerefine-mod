"""Adds an area the bundled spreadsheet data does not have to the mod's shipped data, from one
player's saved files: its shop prices to verified-prices.json, its tier counts to tiers.json and
where its mines are to spots.json. A new player then has the area's totals, maxed gear and mine
detection from the first login instead of after opening every shop and mining every mine.

    python tools/export-area.py [--spots-only] <config folder> <mine> [<mine> ...]

--spots-only adds only where the mines are, for an area whose prices are already shipped.

<config folder> holds the mod's prices.json and config.json (config/minerefine-hud). Every tier of
every item must have been seen (the player owned none of it when reading the shops), or the
script stops: a total built from part of the tiers would be wrong for everyone.

Entries already in the files for other mines are kept; this area's are replaced.
"""
import collections
import json
import os
import sys

HERE = os.path.join(os.path.dirname(__file__), '..', 'src', 'main', 'resources', 'assets', 'minerefine-hud')

args = sys.argv[1:]
spots_only = args[:1] == ['--spots-only']
if spots_only:
    args = args[1:]
if len(args) < 2:
    sys.exit(__doc__)
folder, mines = args[0], [m.lower() for m in args[1:]]
if not mines:
    sys.exit('name at least one mine')
with open(os.path.join(folder, 'prices.json'), encoding='utf-8') as f:
    prices = json.load(f)
with open(os.path.join(folder, 'config.json'), encoding='utf-8') as f:
    config = json.load(f)

ours = [] if spots_only else [p for p in prices if p['key'].rsplit('|', 2)[0] in mines]
levels = collections.defaultdict(set)
for p in ours:
    mine, gear, level = p['key'].rsplit('|', 2)
    levels[mine + '|' + gear].add(int(level))
for mine in [] if spots_only else mines:
    if not any(k.startswith(mine + '|') for k in levels):
        sys.exit(f'no prices for {mine}')
for item, seen in sorted(levels.items()):
    if sorted(seen) != list(range(1, max(seen) + 1)):
        sys.exit(f'{item}: tiers {sorted(seen)} seen, not every one')


def write(name, data):
    with open(os.path.join(HERE, name), 'w', encoding='utf-8', newline='\n') as f:
        json.dump(data, f, indent=2, ensure_ascii=False)
        f.write('\n')


def mine_of(key):
    return key.rsplit('|', 2)[0] if key.count('|') == 2 else key.rsplit('|', 1)[0]


if not spots_only:
    with open(os.path.join(HERE, 'verified-prices.json'), encoding='utf-8') as f:
        verified = [p for p in json.load(f) if mine_of(p['key']) not in mines]
    verified += sorted(ours, key=lambda p: p['key'])
    write('verified-prices.json', verified)

    with open(os.path.join(HERE, 'tiers.json'), encoding='utf-8') as f:
        tiers = {k: v for k, v in json.load(f).items() if mine_of(k) not in mines}
    # Like the mod, a count is only trusted from two or more tiers: a charm's single tier is left out.
    tiers.update({k: max(v) for k, v in levels.items() if len(v) >= 2})
    write('tiers.json', dict(sorted(tiers.items())))

path = os.path.join(HERE, 'spots.json')
spots = {}
if os.path.exists(path):
    with open(path, encoding='utf-8') as f:
        spots = {k: v for k, v in json.load(f).items() if k not in mines}
saved = config.get('mineSpots', {})
missing = [m for m in mines if not (saved.get(m) or {}).get('dimension')]
for mine in mines:
    if mine in saved and saved[mine].get('dimension'):
        s = saved[mine]
        spots[mine] = {'dimension': s['dimension'], 'x': round(s['x'], 1), 'z': round(s['z'], 1)}
write('spots.json', spots)

print(f'{len(ours)} prices, {sum(len(v) >= 2 for v in levels.values())} tier counts, '
      f'{len(mines) - len(missing)} spots' + (f' (none saved for {", ".join(missing)})' if missing else ''))
