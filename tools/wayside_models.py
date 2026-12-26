"""Build modular wayside block models, recipes and drops from dimensions in sixteenths."""
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources"
MOD = "create_real_trains"
ASSETS = ROOT / "assets" / MOD
DATA = ROOT / "data" / MOD
METAL = {
    "dark": "black_concrete", "paint": "gray_concrete", "case": "polished_deepslate",
    "beam": "light_gray_concrete", "plate": "smooth_stone", "steel": "iron_block",
    "face": "white_concrete", "edge": "yellow_concrete",
}
MATERIAL = {
    "I": "minecraft:iron_ingot", "B": "minecraft:iron_bars", "N": "minecraft:iron_nugget",
    "R": "minecraft:redstone", "L": "minecraft:redstone_lamp", "G": "minecraft:glass_pane",
    "P": "minecraft:paper", "A": "minecraft:black_dye", "Q": "minecraft:quartz",
    "D": MOD + ":route_indicator", "3": MOD + ":signal_3", "4": MOD + ":signal_4",
}


def dump(path, content, compact=False):
    path.parent.mkdir(exist_ok=True, parents=True)
    text = json.dumps(content, indent=None if compact else 2, separators=(",", ":") if compact else None)
    path.write_text(text + "\n", encoding="utf8")


def box(mat, x, y, z, X, Y, Z, angle=0, axis="z"):
    assert x < X and y < Y and z < Z
    element = {"from": [x, y, z], "to": [X, Y, Z],
               "faces": {face: {"texture": "#" + mat} for face in "down up north south west east".split()}}
    if angle:
        element["rotation"] = {"origin": [(x+X)/2, (y+Y)/2, (z+Z)/2], "axis": axis, "angle": angle}
    parts.append(element)


def emit(name, pattern, count=1):
    item = MOD + ":" + name
    path = MOD + ":block/" + name
    textures = {k: "minecraft:block/" + v for k, v in METAL.items()}
    textures["particle"] = "#paint"
    model = {"parent": "minecraft:block/block", "textures": textures, "elements": parts,
             "display": {"gui": {"rotation": [16, 152, 0], "translation": [0, 0, 0], "scale": [.86]*3}}}
    dump(ASSETS / "models/block" / (name + ".json"), model, True)
    dump(ASSETS / "models/item" / (name + ".json"), {"parent": path})
    dump(ASSETS / "blockstates" / (name + ".json"),
         {"variants": {"facing="+d: {"model": path, "y": i*90}
                       for i, d in enumerate(("north", "east", "south", "west"))}})
    dump(DATA / "recipe" / (name + ".json"), {
        "type": "minecraft:crafting_shaped", "category": "redstone", "pattern": pattern,
        "key": {k: {"item": v} for k, v in MATERIAL.items() if any(k in row for row in pattern)},
        "result": {"id": item, "count": count}})
    dump(DATA / "loot_table/blocks" / (name + ".json"), {
        "type": "minecraft:block", "pools": [{"rolls": 1,
            "entries": [{"type": "minecraft:item", "name": item}],
            "conditions": [{"condition": "minecraft:survives_explosion"}]}]})
    parts.clear()


def mount():
    box("beam", 7.35, 0, 8.2, 8.65, 16, 9.8)
    for y in (4, 11):
        box("case", 6.7, y, 6.7, 9.3, y+.8, 10.3)
        box("steel", 7.2, y+.12, 10.3, 8.8, y+.68, 10.5)


def visor(x, y):
    box("paint", x-1.19, y-1.18, 4.93, x+1.19, y+1.18, 5.36)
    box("dark", x-1.05, y-1.05, 4.77, x+1.05, y+1.05, 4.94)
    box("dark", x-.87, y+1.05, 2.35, x+.87, y+1.29, 5)
    for side in (-1, 1):
        u = x + side*1.16
        box("dark", u-.11, y-.33, 3.18, u+.11, y+.87, 5)
        u = x + side*.98
        box("dark", u-.12, y+.74, 2.7, u+.12, y+1.23, 5, 45*side)


parts = []
for n in (3, 4, 5):
    mount()
    h = n*1.4 + .85
    box("paint", 6.05, 8-h+.8, 5.9, 9.95, 8+h-.8, 8.14)
    # Backplate with rounded shoulders and folded return edges.
    for w, delta in ((3.25, 1.6), (2.81, .86), (2.14, .32), (1.35, 0)):
        box("dark", 8-w, 8-h+delta, 5.52+w*.01, 8+w, 8+h-delta, 5.8+w*.01)
    box("case", 6.48, 8-h+.58, 5.32, 9.52, 8+h-.58, 5.58)
    for i in range(n):
        y = round(8+(n-1-2*i)*1.4, 3)
        visor(8, y)
        box("case", 6.15, y-.93, 8, 6.7, y+.93, 8.5)
    emit("signal_"+str(n), ["ILI", "GRG", " B "] if n == 3 else [" L ", "I"+str(n-1)+"I"])

mount()
box("dark", 3.6, 3.55, 5.35, 12.4, 12.45, 7.7)
box("dark", 6.5, .31, 5.35, 9.5, 3.56, 7.7)
for x, y in ((10.15, 5.85), (5.85, 5.85), (5.85, 10.15), (8, 1.8)):
    visor(x, y)
emit("shunting_signal", ["IQI", "QLQ", " R "])
mount()
box("paint", 2.3, 3.4, 5.05, 13.7, 12.6, 7.5)
box("dark", 2.7, 3.8, 4.8, 13.3, 12.2, 5.1)
box("case", 2.2, 12.45, 3.14, 13.8, 12.89, 7.5)
for x in (2.49, 13.51):
    for y in (3.87, 11.8):
        box("plate", x-.13, y, 4.96, x+.13, y+.23, 5.05)
emit("route_indicator", ["IBI", "GLG", " R "])
mount()
box("case", 5.16, .6, 5, 10.84, 15.4, 6.75)
box("dark", 5.3, .76, 4.8, 10.7, 15.24, 5)
for y in (1.16, 14.6):
    for x in (5.6, 10.15):
        box("beam", x, y, 4.7, x+.25, y+.25, 4.8)
emit("signal_name", [" N ", "APA", " N "], 2)
mount()
box("dark", 2, 3.6, 5.1, 14, 12.4, 6.74)
box("face", 2.29, 3.89, 4.8, 13.71, 12.11, 5.1)
for x in (2.49, 13.18):
    box("paint", x, 7.77, 4.71, x+.33, 8.12, 4.8)
emit("ats_p_confirmation", [" N ", "PAP", " N "], 2)
# Continuous twin trusses, maintenance walkway, handrails and bolted gussets.
for z in (4.8, 11.2):
    for y in (1, 9):
        box("beam", 0, y-.49, z-.47, 16, y+.49, z+.47)
        box("plate", 0, y+.49, z-.62, 16, y+.67, z+.62)
    for x in (4, 12):
        box("beam", x-.31, -.63, z-.3, x+.31, 10.63, z+.3, -45 if x == 4 else 45)
    for x in (.38, 15.62):
        box("beam", x-.31, 1.3, z-.35, x+.31, 8.54, z+.35)
    box("beam", 7, 8.1, z-.43, 9, 9.05, z+.43)
    box("beam", 7.78, 9.66, z-.2, 8.22, 15.79, z+.2)
    for y in (12.62, 15.64):
        box("plate", 0, y-.16, z-.17, 16, y+.16, z+.17)
box("paint", 0, 9.04, 5.23, 16, 9.58, 10.77)
box("case", 0, 2, 7.42, 16, 2.43, 8.58)
for x in (1, 15):
    box("plate", x-.25, .7, 5.25, x+.25, 1.47, 10.75)
emit("signal_bridge", ["IBI", "BNB", "IBI"], 6)
for x in (4.8, 11.2):
    for z in (4.8, 11.2):
        box("beam", x-.58, 0, z-.58, x+.58, 16, z+.58)
    for y in (4, 12):
        a = 45 if y == 4 else -45
        box("plate", x-.28, y-4.8, 7.69, x+.28, y+4.8, 8.31, a, "x")
        box("plate", 7.69, y-4.8, x-.28, 8.31, y+4.8, x+.28, a)
for y in (0, 15.52):
    box("beam", 4, y, 4, 12, y+.48, 12)
for y in (2, 6, 10, 14):
    box("case", 5.32, y, 10.94, 10.68, y+.32, 11.25)
emit("signal_mast", ["IBI", "BNB", " N "], 4)


def frame(width, height):
    """Galvanized angle frame around a suspended lamp unit."""
    for x in (8-width, 8+width):
        box("beam", x-.18, 8-height, 6.2, x+.18, 8+height, 7.22)
        for y in (8-height+.31, 8+height-.31):
            box("steel", x-.115, y-.11, 6.08, x+.115, y+.11, 6.21)
    for y in (8-height, 8+height):
        box("beam", 8-width-.18, y-.21, 6.12, 8+width+.18, y+.21, 7.4)
        box("case", 7.4, y-.31, 7.3, 8.6, y+.31, 8.53)


# JR Sapporo-style four-port hanger. Open air either side of the lower barrel.
mount()
frame(5.95, 5.13)
box("dark", 3.17, 8.05, 5.35, 12.83, 11.2, 7.58)
box("dark", 6.46, 4.8, 5.35, 9.54, 8.05, 7.58)
for x in (4.75, 8, 11.25):
    visor(x, 9.625)
visor(8, 6.375)
emit("route_departure", ["BBB", " D "])

# Three rows of three independently hooded lamps for a home signal.
mount()
frame(5.74, 5.74)
box("case", 2.81, 2.81, 5.87, 13.19, 13.19, 7.97)
box("dark", 2.94, 2.94, 5.35, 13.06, 13.06, 5.88)
for x in (4.75, 8, 11.25):
    for y in (4.75, 8, 11.25):
        visor(x, y)
emit("route_home", [" L ", "GDG"])

# Twin route-number banks and the offset, single-digit yard version with a code panel.
for yard in (False, True):
    mount()
    box("paint", 2, 3.1, 5, 14, 12.9, 7.75)
    box("dark", 2.22, 3.35, 4.82, 13.78, 12.65, 5.05)
    box("case", 2, 12.75, 1.79, 14, 13.1, 7.89)
    for x in (2.02, 13.69):
        box("case", x, 3.1, 3.43, x+.29, 12.8, 5.21)
        box("case", x, 9.2, 2.18, x+.29, 12.8, 3.48)
        box("beam", x, 5.05, 7.64, x+.29, 10.95, 8.16)
    for x in ((5.75,) if yard else (5.335, 10.665)):
        box("case", x-2.33, 4.09, 4.77, x+2.33, 11.91, 4.83)
        box("dark", x-2.2, 4.22, 4.73, x+2.2, 11.78, 4.78)
        for offset in (-1.65, 0, 1.65):
            box("paint", x+offset-.2, 2.38, 6.4, x+offset+.2, 3.12, 7.03)
    if yard:
        box("paint", 8.27, 4.58, 4.76, 13.27, 7.45, 4.84)
        box("dark", 8.37, 4.68, 4.72, 13.17, 7.35, 4.77)
        emit("route_shunt", [" D ", "NPN"])
    else:
        emit("route_matrix", ["QDQ", " R "])


# Track relay enclosure with a drip edge, recessed inspection door and cable glands.
box("paint", 3, 2, 4, 13, 14.3, 12)
box("plate", 2.5, 14.25, 3.4, 13.5, 14.7, 12.6)
box("beam", 3.4, 2.45, 3.8, 12.6, 13.9, 4.1)
box("dark", 4.5, 10.8, 3.63, 11.5, 13, 3.88)
box("edge", 5, 11.3, 3.59, 6.4, 12.5, 3.67)
box("face", 6.7, 11.3, 3.59, 11, 12.5, 3.67)
for i in range(4):
    box("paint", 5, 4+i*.75, 3.5, 10, 4.31+i*.75, 3.9)
box("steel", 11.35, 7, 3.38, 11.94, 9.1, 3.91)
for x in (4, 10.5):
    box("case", x, 0, 6, x+1.5, 2, 8)
    box("paint", x-.3, 1, 5.7, x+1.8, 1.68, 8.3)
    box("beam", x, 2.4, 12, x+1.5, 14, 12.65)
emit("route_controller", ["INI", "RQR", "IBI"])
