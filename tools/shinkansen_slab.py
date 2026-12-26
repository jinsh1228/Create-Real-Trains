"""Generate original flat slab track art for Create 6.0.10 with Pillow.

Run python tools/shinkansen_slab.py to rebuild. Measurements from Create use
model pixels, where 16 px make one block. Source references and compromises
are in docs/shinkansen-slab-art.md. No input textures, models or fonts.
"""
import json
import math
import random
from pathlib import Path
from PIL import Image, ImageDraw

MOD = "create_real_trains"
TRACK = "shinkansen_slab_track"
ASSETS = Path(__file__).resolve().parents[1] / "src/main/resources/assets" / MOD
BLOCK = f"{MOD}:block/{TRACK}"
GAUGE = 15.44
LENGTH = 16 * math.sqrt(2)
DIRECTIONS = ("up", "down", "east", "west", "south", "north")


def save(path, data):
    path = ASSETS / (path + ".json")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n",
                    encoding="utf-8", newline="\n")


def paint(name, image):
    output = ASSETS / "textures/block" / (TRACK + ("_" + name if name else "") + ".png")
    output.parent.mkdir(parents=True, exist_ok=True)
    image.save(output, optimize=True)


def tone(rgb, diff):
    return tuple(max(0, min(255, v + int(diff))) for v in rgb)


def grit(w, h, base, seed, amplitude=8):
    r = random.Random(seed)
    tile = Image.new("RGB", (w, h))
    for z in range(h):
        for x in range(w):
            grain = r.randint(-amplitude, amplitude)
            if r.random() < .041:
                grain += r.choice((-17, -12, 9))
            tile.putpixel((x, z), tone(base, grain))
    return tile


def textures():
    # Warm cast concrete, flecked aggregate, run-off discolouration under
    # each rail seat and a narrow light arris over the moulded edge.
    concrete = (181, 177, 169)
    paint("", grit(32, 32, concrete, 226))
    tile = grit(176, 64, concrete, 7)
    for z in range(64):
        for x in range(176):
            d = min(x, 175-x)
            rust = math.exp(-((d-26)/13)**2)
            weather = math.sin(x*.17)*2 + math.cos(x*.42)*1.1 + math.sin(z*math.tau/64)*1.2
            delta = (-23, -10, 11, 8, 3)[d] if d < 5 else (-4 if d == 7 else 0)
            colour = tone(tile.getpixel((x, z)), weather + delta)
            tile.putpixel((x, z), tuple(c - int(rust*loss) for c, loss in zip(colour, (32, 47, 53))))
    paint("bed", tile)
    # A flush circular stopper occupies the joint between two panels.
    joint = tile.copy()
    d = ImageDraw.Draw(joint)
    for y, col in enumerate(("#c6c0b8", "#807972", "#524e49", "#605b55", "#aba297"), 30):
        d.line((0, y, 175, y), fill=col)
    for radius, col in [(23, "#938a81"), (22, "#655d55"), (20, "#443f3d"),
                        (18, "#dad4c8"), (17, "#999085")]:
        d.ellipse((87-radius, 32-radius, 87+radius, 32+radius), fill=col)
    plug = grit(32, 32, (168, 162, 152), 202, 6)
    mask = Image.new("L", (32, 32))
    ImageDraw.Draw(mask).ellipse((0, 0, 31, 31), fill=255)
    joint.paste(plug, (72, 16), mask)
    d.arc((69, 14, 105, 50), 10, 136, "#68605c", 2)
    for x in (76, 98):
        d.ellipse((x-1, 31, x+1, 33), fill="#7e776e")
    paint("joint", joint)
    wall = grit(64, 16, (164, 160, 152), 92)
    d = ImageDraw.Draw(wall)
    for i, col in ((0, "#c7c1b8"), (1, "#b3aca1"), (12, "#837e77"), (14, "#6d655c"), (15, "#625d56")):
        d.line((0, i, 63, i), fill=col)
    paint("side", wall)
    paint("bedding", grit(16, 16, (87, 84, 79), 23, 6))
    # Brown rolled steel web and foot, with burnished silver running band.
    for name, strips, horizontal in (
            ("running", [(97,85,76),(153,143,131),(197,194,185),(226,227,221),
                         (214,216,208),(190,192,187),(161,161,154),(109,95,84)], False),
            ("web", [(67,52,45),(93,65,51),(104,72,55),(121,85,62),
                     (126,87,62),(108,73,54),(90,65,54),(76,55,47)], True),
            ("rolled", [(128,118,105),(119,101,87),(103,82,69),(90,68,56)], True),
            ("flange", [(69,50,44),(133,95,72),(108,71,55),(83,59,50),
                        (83,59,50),(108,71,55),(133,95,72),(69,50,44)], False)):
        tile = Image.new("RGB", (16, 16))
        r = random.Random(419)
        for z in range(16):
            for x in range(16):
                col = strips[(z if horizontal else x)*len(strips)//16]
                tile.putpixel((x,z), tone(col, r.randint(-5,5)))
        paint(name, tile)
    pad = grit(32, 16, (61, 55, 50), 6, 6)
    d = ImageDraw.Draw(pad)
    d.rectangle((0,0,31,15), outline="#2f302f")
    d.rectangle((2,1,29,14), outline="#8b7867")
    for x in (5, 26):
        d.rectangle((x-2,3,x+2,12), fill="#78665a", outline="#362d2a")
    paint("pad", pad)
    # A double-return spring clip with zinc bolt and oxidised retaining plate.
    clip = grit(16,16,(93,74,62),58,4)
    d = ImageDraw.Draw(clip)
    d.rectangle((0,0,15,15), outline="#403932")
    d.rectangle((1,2,14,13), outline="#97806d")
    for x in (1,11):
        d.rectangle((x,3,x+3,12), fill="#57433a")
        d.rectangle((x+1,3,x+1,12), fill="#b49877")
    d.polygon([(5,4),(10,4),(12,7),(11,11),(5,12),(3,8)],fill="#b1a28b",outline="#3f3935")
    d.rectangle((6,6,9,9), fill="#69635c")
    paint("clip", clip)


# Local Z is along the track. A diagonal is a rigid rotation around block
# centre. The ascending case uses the same railhead datum as Create's slope.
class Part:
    def __init__(self):
        self.elements = []
        self.textures = {"particle": BLOCK}

    def box(self, kind, x0, y0, z0, x1, y1, z1, material, top=None, faces=DIRECTIONS):
        a, b = [x0, y0, z0], [x1, y1, z1]
        el = {"faces": {}}
        if kind == "xo":
            a = [z0, y0, 16-x1]
            b = [z1, y1, 16-x0]
        if kind in ("pd", "nd"):
            el["rotation"] = {"axis": "y", "angle": 45 if kind == "pd" else -45, "origin": [8,0,8]}
        if kind == "as":
            el["rotation"] = {"axis": "x", "angle": -45, "origin": [8,0,0]}
        el.update({"from": [round(v,5) for v in a], "to": [round(v,5) for v in b]})
        assert all(-16 <= v <= 32 for v in a+b)
        assert all(p < q for p, q in zip(a,b))
        for local in faces:
            tex = top if local == "up" and top else material
            self.textures[tex] = BLOCK + "_" + tex
            face = {"texture": "#" + tex, "uv": [0,0,16,16]}
            target = local
            if kind == "xo":
                target = {"east":"north","north":"west","west":"south","south":"east"}.get(local,local)
                if local in ("up","down"):
                    face["rotation"] = 90
            el["faces"][target] = face
        self.elements.append(el)

    def output(self, name):
        assert self.elements
        save(f"models/block/{TRACK}/{name}",
             {"ambientocclusion": False, "textures": self.textures, "elements": self.elements})


def steel(model, axis, x, y, lo, hi):
    # Four exposed sides per section plus both ends. Caps close isolated
    # blocks and hide the inside when a turnout begins.
    model.box(axis,x-2.10,y,lo,x+2.10,y+.58,hi,"web","flange")
    model.box(axis,x-.58,y+.58,lo,x+.58,y+3.31,hi,"web",faces=("north","south","east","west"))
    model.box(axis,x-1.27,y+3.31,lo,x+1.27,y+4.45,hi,"rolled","running")


def fastener(model, axis, x, y, z):
    model.box(axis,x-4.26,y-.40,z-2.33,x+4.26,y,z+2.33,"bedding","pad")
    for sign in (-1,1):
        centre = x+sign*2.85
        model.box(axis,centre-1.02,y,z-1.28,centre+1.02,y+.91,z+1.28,"web","clip")




def panel(model, axis, joint=False, crossing=False):
    # Distinct levels separate coincident surfaces where two directions cross.
    # Create uses one half-block segment per curve tie; its rail origin is
    # one model pixel below the fixed block rail origin.
    level = {"pd":1.0, "xo":1.03125, "nd":1.0625, "zo":1.09375,
             "ts":1.09375, "as":-.01, "tie":0}[axis]
    if axis in ("pd","nd"):
        start, end = 8-LENGTH/2, 8+LENGTH/2
    elif axis == "as":
        start, end = 2.26, 2.26+LENGTH
    elif axis == "ts":
        start, end = 0,24
    elif axis == "tie":
        start, end = .09,7.91
    else:
        start, end = 0,16
    # Lower backing projects at bends to fill the small wedges between
    # successive chords without overlapping the detailed top surface.
    extension = 1.86 if axis == "tie" else 0
    model.box(axis,-13.40,level-3.05,start-extension,29.40,
              level-2.35 if axis!="tie" else level-.49,end+extension,"bedding")
    model.box(axis,-13.96,level-(.49 if axis=="tie" else 2.35),start,
              29.96,level-.40,end,"side","joint" if joint else "bed")
    if axis == "tie":
        # Expose the side of the concrete slab over the darker mortar.
        for x in (-13.96,29.40):
            model.box(axis,x,level-2.35,start,x+.56,level-.49,end,"side")
    for sign in (-1,1):
        x = 8 + sign*GAUGE
        places = [(start+end)/2] if end-start<=16 and not joint else [start+(end-start)*.25, start+(end-start)*.75]
        for z in places:
            fastener(model,axis,x,level,z)
        if axis != "tie":
            steel(model,axis,x,level,start,end)
        if crossing:
            # Check rails face the gauge side. The running geometry and graph
            # stay in Create; the dark strip between the heads is a flangeway.
            cx = x - sign*4.02
            model.box(axis,cx-.61,level-.32,start+.75,cx+.61,
                      level+4.18,end-.75,"web","rolled")


def icon():
    # Pixel isometric illustration of the concrete joint and the two rails.
    tile = Image.new("RGBA", (48,48))
    d = ImageDraw.Draw(tile)
    def p(x,y,z):
        return round(23.5+.56*x-.57*z),round(24+.24*x+.282*z-1.07*y)
    def box(x0,y0,z0,x1,y1,z1,roof,front,side):
        a,b,c,e = p(x0,y1,z0),p(x1,y1,z0),p(x1,y1,z1),p(x0,y1,z1)
        d.polygon([e,c,p(x1,y0,z1),p(x0,y0,z1)], fill=front)
        d.polygon([b,c,p(x1,y0,z1),p(x1,y0,z0)], fill=side)
        d.polygon([a,b,c,e], fill=roof)
    box(-21,-6,-17,21,-3,17,"#61584f","#514d49","#373637")
    box(-22,-3,-17,22,0,17,"#c5bfb4","#948d82","#736e69")
    d.line([p(-22,0,0),p(22,0,0)],fill="#70675d")
    d.line([p(-22,0,16),p(21,0,16)],fill="#e5ddce")
    d.ellipse((19,22,28,26),fill="#948b7d",outline="#60564e")
    d.ellipse((20,22,27,24),fill="#d1cbc2")
    r = random.Random(5)
    for i in range(58):
        x,z = r.randrange(-19,20),r.randrange(-14,15)
        if max(abs(x),abs(z)) > 6:
            d.point(p(x,0,z),fill=r.choice(("#b4aea4","#dad6ca","#a7a096")))
    for x in (-15,15):
        for z in (-10,10):
            box(x-5,0,z-2,x+5,1,z+2,"#776355","#4d443e","#383735")
        box(x-2,1,-17,x+2,2,17,"#896e58","#544137","#665041")
        box(x-1,2,-17,x+1,5,17,"#735541","#4e372d","#67412c")
        box(x-2,5,-17,x+2,7,17,"#e7e5dc","#66594f","#836958")
        d.line([p(x-2,7,-17),p(x-2,7,17)],fill="#85786c")
        for z in (-10,10):
            d.point(p(x+4,1,z),fill="#d9bb91")
    output = ASSETS / f"textures/item/{TRACK}.png"
    output.parent.mkdir(parents=True, exist_ok=True)
    tile.save(output, optimize=True)
    save(f"models/item/{TRACK}", {"parent":"minecraft:item/generated","textures":{"layer0":f"{MOD}:item/{TRACK}"}})


def generate():
    textures()
    icon()
    states = {"shape=none":{"model":"minecraft:block/air"}}
    def block(name):
        return {"model":BLOCK+"/"+name}
    for axis in ("zo","xo","pd","nd"):
        for joint in (False,True):
            model = Part()
            panel(model,axis,joint)
            model.output(axis+("_joint" if joint else ""))
        # A 5 m slab is about 6.7 blocks at the scale set by Create's gauge.
        # State variants spread the joints statistically, without adding block
        # properties, block entities or position queries to the chunk mesh.
        states["shape="+axis] = [dict(block(axis),weight=6 if axis in ("zo","xo") else 4),
                                  block(axis+"_joint")]
    for name, axes in {"cr_o":("xo","zo"), "cr_d":("pd","nd"),
                       "cr_pdx":("pd","xo"), "cr_pdz":("pd","zo"),
                       "cr_ndx":("nd","xo"), "cr_ndz":("nd","zo")}.items():
        model = Part()
        for axis in axes:
            panel(model,axis,crossing=True)
        model.output(name)
        states["shape="+name] = block(name)
    for axis,name in (("as","ascending"),("ts","portal")):
        model = Part()
        panel(model,axis)
        model.output(name)
        for cardinal,angle in zip("swne",(0,90,180,270)):
            states[f"shape={axis[0]}{cardinal}"] = dict(block(name),y=angle)
    model = Part()
    panel(model,"tie")
    model.output("tie")
    for hand in ("left","right"):
        segment = Part()
        steel(segment,"segment",0,0,0,8)
        segment.output("segment_"+hand)
    assert len(states) == 19
    save(f"blockstates/{TRACK}", {"variants":states})


if __name__ == "__main__":
    generate()
