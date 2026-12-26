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
    return tuple(max(0, min(255, round(v + diff))) for v in rgb)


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


def pavement(aged=False, joint=False):
    # At 8 texels per model pixel the rail seats align with their baked
    # contact shadows. Both finishes share their border values at a seam.
    w, h = 352, 128
    rng = random.Random(704 if joint else 522 if aged else 177)
    image = Image.new("RGB", (w, h))
    pixels = image.load()
    for x in range(w):
        d = min(x, w-1-x)
        r = abs(d-52)
        stain = math.exp(-(r/28)**2)
        shadow = math.exp(-(r/13)**2)
        edge = (-50, -22, 24, 22, 13, 8)[d] if d < 6 else 0
        grain = math.sin(x*.165)*2 + math.cos(x*.45)*1.7 + math.sin(x*.034)*4
        for z in range(h):
            envelope = math.sin(math.pi*z/(h-1))**2
            salt = rng.gauss(0, 5) + (rng.choice((-20, -9, 16)) if rng.random() < .09 else 0)
            cloud = math.sin(x*.072+z*.104) + math.sin(x*.163-z*.046) + math.sin(x*.034+z*.031)
            wear = stain * (1 + envelope * ((.31 if aged else .02) + cloud*.086))
            shade = edge + grain + salt - 33*shadow + envelope*(3*cloud - (6 if aged else 0))
            pixels[x,z] = tone((198 - 34*wear, 194 - 52*wear, 183 - 61*wear), shade)
    d = ImageDraw.Draw(image)
    # Granular spalling and small formwork pits. Avoid a painted outline
    # around each block. The repeated seam belongs only on a slab joint.
    for _ in range(70):
        x, y = rng.randint(6,w-7), rng.randint(5,h-6)
        col = pixels[x,y]
        d.line((x,y,x+1,y),fill=tone(col,-rng.randint(9,34)))
        d.point((x,y+1),fill=tone(col,10))
    if joint:
        for k,col in enumerate(("#dad1ba","#afa388","#665b4d","#35312b","#2e2824",
                                "#453b30","#746755","#f4ecda","#c8bfb2"),60):
            d.line((0,k,w-1,k),fill=col)
        # A cast concrete stop in a dark annular isolation collar. Its
        # circular face and the tooling plate are flush, as on the flat type.
        for radius, col in [(48,"#a39983"),(46,"#817768"),(44,"#484238"),
                            (42,"#363331"),(38,"#736450"),(37,"#ebe2ce")]:
            d.ellipse((176-radius,64-radius,176+radius,64+radius), fill=col)
        for x in range(140,213):
            for y in range(28,101):
                radius = math.hypot(x-176,y-64)
                if radius<36:
                    v = rng.gauss(0,6) - (x+y-240)*.18
                    if radius>33:
                        v -= (x+y-240)*.8
                    pixels[x,y] = tone((197,189,168),v)
        d.arc((131,19,221,109), 202,342,"#dfdac8",2)
        d.arc((136,24,216,104), 20,150,"#201f1d",3)
        d.rounded_rectangle((168,56,184,72),radius=2,fill="#b4ab95",outline="#e9dfc6")
        d.ellipse((173,61,179,67),fill="#625949",outline="#f3e9d5")
        d.point((176,63),fill="#eae4cd")
        # Paired lifting sockets and little rust trails by the joint.
        for x in (101,251):
            for z in (19,109):
                for radius,col in [(6,"#b4a897"),(5,"#ded7c4"),(3,"#666156"),(2,"#464236")]:
                    d.ellipse((x-radius,z-radius,x+radius,z+radius),fill=col)
    return image


def textures():
    paint("", grit(32,32,(181,175,165),226))
    paint("bed",pavement())
    paint("weathered",pavement(aged=True))
    paint("joint",pavement(joint=True))

    # Cast edge, shallow chamfer, oxide streaks and the CA mortar course.
    wall = grit(128,32,(175,170,159),92,7)
    for x in range(wall.width):
        trail = math.cos(.17*x)*3 + math.cos(.88*x)*1.7 - (16 if x%47 in (3,4,5) else 0)
        for y in range(wall.height):
            edge = {0:25,1:17,2:8,3:-5,18:-10,19:-18,20:-23,21:-55,22:-93}.get(y,0)
            if y>=23:
                base = (76,70,63) if y<29 else (45,42,39)
                col = tone(base,wall.getpixel((x,y))[0]-175+6*math.sin(y*1.5))
            else:
                col = tone(wall.getpixel((x,y)),edge+trail*(22-y)/22)
            wall.putpixel((x,y),col)
    paint("side",wall)
    paint("bedding",grit(32,16,(62,57,50),23,7))
    # Parallel rolling marks on the railhead, dark mill scale on the web
    # and a bright fillet where the web meets the foot.
    for name,strips,horizontal in (
            ("running",[(96,75,61),(171,149,133),(193,192,184),(220,221,215),
                        (240,241,234),(221,226,223),(193,196,197),(137,126,114)],False),
            ("web",[(53,42,38),(78,48,40),(99,61,47),(111,66,48),
                    (111,65,44),(118,72,49),(98,58,43),(74,45,37)],True),
            ("rolled",[(200,195,178),(154,134,112),(116,87,68),(94,60,46),(73,44,37)],True),
            ("flange",[(79,45,35),(150,97,62),(114,69,48),(65,45,35),
                       (65,45,35),(114,69,48),(150,97,62),(79,45,35)],False)):
        w,h = (128,32) if horizontal else (32,128)
        steel = Image.new("RGB",(w,h))
        r = random.Random(419)
        for z in range(h):
            for x in range(w):
                t = z/h if horizontal else x/w
                col = strips[int(t*len(strips))]
                patina = math.sin(t*79)*4 + (6*math.cos(.16*x+.014*z) if horizontal else 0)
                steel.putpixel((x,z),tone(col,patina+r.randint(-6,6)))
        paint(name,steel)

    # The spring and backing plate are shaded into a single seat. Two
    # raised nuts sit on top. Shapes are painted here, no photographed art.
    pad = grit(160,80,(67,61,55),6,6)
    d = ImageDraw.Draw(pad)
    for i,color in enumerate(("#342e2a","#766454","#bf9365","#887056","#453e34")):
        d.rectangle((i,i,159-i,79-i),outline=color)
    d.rectangle((42,3,117,76),fill="#302923")
    for x in (5,118):
        d.rectangle((x,6,x+36,73),fill="#292525",outline="#93806a",width=2)
        d.rectangle((x+3,9,x+33,70),fill="#3f484f",outline="#68737a",width=2)
        # Return lips visible above and below the washer.
        for y in (11,56):
            for yy,col in enumerate(("#2e2521","#ae7951","#b9885d","#886048","#604738","#322d29")):
                d.line((x+3,y+yy*2,x+33,y+yy*2),fill=col,width=2)
        for radius,col in ((19,"#181b1d"),(17,"#a29b89"),(14,"#272c31")):
            d.ellipse((x+18-radius,40-radius,x+18+radius,40+radius),fill=col)
    paint("pad",pad)
    clip = grit(48,48,(64,66,61),58,5)
    d = ImageDraw.Draw(clip)
    for r,col in ((23,"#2d2924"),(22,"#89847a"),(20,"#afa797"),(18,"#353432")):
        d.ellipse((23-r,23-r,23+r,23+r),fill=col)
    hexagon = [(5,23),(14,7),(33,7),(42,23),(33,39),(14,39)]
    d.polygon(hexagon,fill="#b2b3ac")
    d.line(hexagon[:4],fill="#f3f1e6",width=3)
    d.line(hexagon[3:]+hexagon[:1],fill="#77776f",width=3)
    d.ellipse((13,13,34,34),fill="#50535a",outline="#e1dfd0",width=2)
    d.ellipse((16,15,31,30),fill="#918b81",outline="#3d4141")
    d.arc((18,17,29,28),160,320,fill="#c7c7ba",width=2)
    paint("clip",clip)
    bolt=grit(32,32,(133,135,133),127,6)
    for y in range(32):
        for x in range(32):
            relief = (27 if x<10 else -11 if x<24 else -36)
            if y in (0,1,8,19,24,25): relief+=30
            if y in (9,20,26): relief-=48
            if y>26: relief-=42
            bolt.putpixel((x,y),tone(bolt.getpixel((x,y)),relief))
    paint("stud",bolt)


# Local Z is along the track. Only flush end caps of axial track can be
# removed when another slab of the same orientation follows in that cell.
class Part:
    def __init__(self):
        self.elements = []
        self.textures = {"particle": BLOCK}

    def box(self, kind, x0, y0, z0, x1, y1, z1, material, top=None,
            faces=DIRECTIONS, top_uv=None, bottom=None):
        a, b = [x0, y0, z0], [x1, y1, z1]
        el = {"faces": {}}
        if kind == "xo":
            a = [z0, y0, 16-x1]
            b = [z1, y1, 16-x0]
        if kind in ("pd", "nd"):
            el["rotation"] = {"axis":"y","angle":45 if kind=="pd" else -45,"origin":[8,0,8]}
        if kind == "as":
            el["rotation"] = {"axis":"x","angle":-45,"origin":[8,0,0]}
        el.update({"from":[round(v,5) for v in a],"to":[round(v,5) for v in b]})
        assert all(-16 <= v <= 32 for v in a+b)
        assert all(p < q for p,q in zip(a,b))
        for local in faces:
            tex = top if local=="up" and top else bottom if local=="down" and bottom else material
            self.textures[tex] = BLOCK + "_" + tex
            face = {"texture":"#"+tex, "uv":top_uv if local=="up" and top_uv else [0,0,16,16]}
            target = local
            if kind == "xo":
                target = {"east":"north","north":"west","west":"south","south":"east"}.get(local,local)
                # West to east must follow increasing V on both sides of
                # the narrow joint. Using 90 on top would split the ring.
                if local in ("up","down"):
                    face["rotation"] = 270 if local=="up" else 90
            if kind in ("xo","zo") and ((local=="north" and z0==0) or (local=="south" and z1==16)):
                face["cullface"] = target
            el["faces"][target] = face
        self.elements.append(el)

    def output(self, name):
        assert self.elements
        save(f"models/block/{TRACK}/{name}",
             {"ambientocclusion":False,"textures":self.textures,"elements":self.elements})


def steel(model, axis, x, y, lo, hi):
    # Half-block curve segments meet end to end. Their internal end caps
    # would otherwise submit twelve extra quads per pair of rail segments.
    caps = () if axis=="segment" else ("north","south")
    sides = ("east","west") + caps
    exposed = ("up","down") + sides
    model.box(axis,x-2.10,y,lo,x+2.10,y+.58,hi,"web","flange",exposed)
    model.box(axis,x-.58,y+.58,lo,x+.58,y+3.31,hi,"web",faces=sides)
    model.box(axis,x-1.27,y+3.31,lo,x+1.27,y+4.45,hi,"rolled","running",exposed)


def fastener(model, axis, x, y, z, crossing):
    # The insulator, pad and metal shoe share their silhouette. Do not
    # bake the fully concealed lower faces of shoes or nuts.
    visible = ("up","east","west","north","south")
    model.box(axis,x-5.08,y-.4,z-2.53,x+5.08,y,z+2.53,"bedding","pad",visible)
    for sign in (-1,1):
        if crossing and (x-8)*sign < 0:
            continue  # The check rail occupies this part of the seat.
        c = x+sign*3.57
        model.box(axis,c-.89,y,z-.89,c+.89,y+1.09,z+.89,"stud","clip",visible)


def slab(model, axis, level, start, end, joint):
    left,right = -13.96,29.96
    if axis == "tie":
        # The lower layer projects beyond both chords to close the wedge
        # between adjacent curve tiles. The top course hides it centrally.
        model.box(axis,-13.40,level-3.05,start-1.86,29.40,
                  level-.49,end+1.86,"bedding")
        model.box(axis,left,level-2.35,start,right,level-.4,end,"side","bed",
                  ("up","east","west","south","north"))
        return
    if not joint:
        model.box(axis,left,level-3.05,start,right,level-.40,end,"side","bed",bottom="bedding")
        return
    # Leave a real recessed gap between the two halves of the slab, with
    # the stop passing through it. Its collar is continuous across the cap.
    seam0,seam1 = (start+end)/2-.55, (start+end)/2+.55
    v0,v1 = [round(16*(z-start)/(end-start),5) for z in (seam0,seam1)]
    model.box(axis,left,level-3.05,start,right,level-.4,seam0,
              "side","joint",top_uv=[0,0,16,v0],bottom="bedding")
    model.box(axis,left,level-3.05,seam1,right,level-.4,end,
              "side","joint",top_uv=[0,v1,16,16],bottom="bedding")
    model.box(axis,left+.4,level-3.05,seam0,right-.4,level-2.35,seam1,
              "bedding",faces=("up","down","east","west"))
    model.box(axis,2.51,level-2.35,seam0,13.49,level-.4,seam1,
              "bedding","joint",("up","east","west"),top_uv=[6,v0,10,v1])


def panel(model, axis, joint=False, crossing=False):
    # Maintain the original top of rail on all Create track shapes.
    level = {"pd":1.0, "xo":1.03125, "nd":1.0625, "zo":1.09375,
             "ts":1.09375, "as":-.01, "tie":0}[axis]
    if axis in ("pd","nd"):
        start,end = 8-LENGTH/2,8+LENGTH/2
    elif axis=="as":
        start,end = 2.26,2.26+LENGTH
    elif axis=="ts":
        start,end = 0,24
    elif axis=="tie":
        start,end = .09,7.91
    else:
        start,end = 0,16
    slab(model,axis,level,start,end,joint)
    for sign in (-1,1):
        x = 8 + sign*GAUGE
        places = [(start+end)/2] if end-start<=16 and not joint else [start+(end-start)*.25,start+(end-start)*.75]
        for z in places:
            fastener(model,axis,x,level,z,crossing)
        if axis!="tie":
            steel(model,axis,x,level,start,end)
        if crossing:
            cx = x - sign*4.02
            model.box(axis,cx-.61,level-.32,start+.75,cx+.61,
                      level+4.18,end-.75,"web","rolled",("up","east","west","north","south"))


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
        # The block seed chooses the joint on a regular grid, even in
        # existing worlds. Retain the same average pitch on other renderers.
        weight = 3 if axis in ("xo","zo") else 2
        save(f"models/block/{TRACK}/{axis}_weathered",
             {"parent":BLOCK+"/"+axis,"textures":{"bed":BLOCK+"_weathered"}})
        states["shape="+axis] = [dict(block(axis),weight=weight),
                                  dict(block(axis+"_weathered"),weight=weight),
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
