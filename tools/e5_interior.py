"""Original E5 accommodation, in the same design coordinates as E5InteriorLayout.
Reference dimensions and seat variants are documented in docs/e5-interior.md.
The E514 faces -Z like the E523. Its saloon faces +Z toward Tokyo.
"""
from math import cos, sin, radians
from random import Random
from PIL import Image, ImageDraw
from e5_cabin_trim import saloon_trim, luggage, finish
import e5_vestibule as vestibule

# first row Z from the -Z end, row pitch, number of bays, aisle centre
ROWS = {
    1: (5.6, 1.73, 6, .45),
    3: (-16, 1.73, 17, .45),
    5: (-13, 1.73, 12, .45),
    7: (-16, 1.73, 17, .45),
    9: (-12.8, 1.98, 14, 0),
    10: (4.9, 2.29, 6, .55),
    **{n: (-16.435, 1.73, 20, .45) for n in (2, 4, 6, 8)}
}
ORDINARY = (-2.34, -1.45, -.56, 1.45, 2.34)
GREEN = (-2.19, -1.11, 1.11, 2.19)
GRAN = (1.87, -.62, -2.02)
SIDES = (-1, 1)
SILVER, INOX, GRAPHITE = 0xb3babe, 0x737c84, 0x414a50
MILK, CLOUD, CHARCOAL = 0xeae7dd, 0xd7d6d2, 0x292c32
ASH, TEAK, WALNUT = 0xc2a382, 0x947354, 0x654534
LEATHER, IVORY, SAND = 0xdbcab4, 0xf9edda, 0xb8a48d


_LABELS = {}


def print_art(m, title, english="", bg=0x323b43, ink=0xffffff, size=(160, 52), style="label"):
    """Tiny bilingual silk-screens painted once into the shared CRT texture."""
    key = f"e5-{title}-{english}-{bg}-{ink}-{size}-{style}"
    if key in _LABELS:
        return key, _LABELS[key]
    w, h = size
    image = Image.new("RGBA", size, f"#{bg:06x}")
    g = ImageDraw.Draw(image)
    color = f"#{ink:06x}"

    def line(word, mid, height):
        font = m.atlas.font(height)
        while g.textlength(word, font=font) > w-6 and height > 6:
            height -= 1
            font = m.atlas.font(height)
        box = g.textbbox((0, 0), word, font=font)
        g.text(((w-box[0]-box[2])/2, mid-(box[1]+box[3])/2), word, font=font, fill=color)

    if style == "smoke":
        g.rectangle((12, 34, 52, 39), fill="#242323")
        g.line([(17, 29), (14, 24), (18, 20), (15, 15)], fill="#242323", width=3)
        g.ellipse((2, 2, 61, 61), outline="#ce362b", width=6)
        g.line((12, 12, 52, 52), fill="#ce362b", width=6)
    elif style in ("men", "women"):
        paint = "#325471" if style == "men" else "#9b3834"
        g.ellipse((26, 4, 38, 16), fill=paint)
        g.line([(18, 36), (24, 20), (40, 20), (46, 36)], fill=paint, width=4)
        g.polygon([(27,20), (37,20), (43,41), (21,41)] if style=="women" else
                  [(25,20), (39,20), (39,38), (25,38)], fill=paint)
        for x in (28, 36):
            g.line([(x,38), (x,58)], fill=paint, width=6)
    elif style == "wheel":
        g.ellipse((13, 27, 44, 58), outline=color, width=5)
        g.ellipse((22, 5, 32, 15), fill=color)
        g.line([(26, 18), (29, 37), (45, 37), (51, 51), (57, 48)], fill=color, width=5)
        g.line((26, 24, 42, 24), fill=color, width=5)
    elif english:
        line(title, h*.32, round(h*.50))
        line(english, h*.79, round(h*.29))
    else:
        line(title, h*.50, round(h*.76))
    _LABELS[key] = image
    return key, image


def label(m, center, toward, width, height, *args, group="cabin", **kwargs):
    x, z = toward
    key, image = print_art(m, *args, **kwargs)
    m.decal(center, (z*width, 0, -x*width), (0, height, 0), key, image, 3, group)


def textile(m, style, part):
    """Original upholstery tiles shared by every seat, including the moving pieces."""
    key = f"seat-{style}-{part}"
    if key in _LABELS:
        return m.atlas.decal(key, _LABELS[key])
    w, h = {"back": (128, 208), "pad": (128, 112), "front": (128, 32),
            "wing": (48, 160), "pillow": (128, 68), "calf": (128, 76),
            "arm": (32, 112), "net": (108, 42), "roll": (64, 96)}[part]
    rng = Random(key)
    leather = style == "gran"
    green = style == "green"
    pillow = part == "pillow"
    net = part == "net"
    # Taupe and charcoal moquette, with a denser charcoal lower lumbar panel.
    # On the Green Car the staggered lozenges follow overlapping cloud banks.
    tones = {"warm": (134, 121, 107), "cool": (101, 98, 93),
             "green": (91, 69, 57), "gran": (224, 201, 171)}
    base = tones[style]
    if pillow:
        base = (250, 245, 234) if leather else (241, 236, 223)
    elif net:
        base = (51, 43, 39) if green else (87, 83, 82)
    im = Image.new("RGBA", (w, h))
    pixels = im.load()
    for y in range(h):
        v = y/(h-1)
        for x in range(w):
            u = x/(w-1)
            side = min(x, w-1-x)
            edge = min(side, y, h-1-y)
            # Soft roll at the seams and a shallow depression along the centre.
            lift = 7*sin(3.14*u) + 4*sin(3.14*v) - 28*max(0, 1-edge/8)**2
            if net:
                lift += 53 if (x+y)%9 < 2 or (x-y)%9 < 2 else -8
                lift -= 19*(1-v)
            elif pillow and not leather:
                # The outer fifths of the same tile dress the two end rolls.
                # The central panel is the washable headrest slip, folded over
                # the top with two soft pleats and a narrow double hem.
                roll = abs(u-.5)
                if roll > .30:
                    t = (roll-.30)*5
                    lift = -20 + 14*sin(t*3.14) - 30*(2*v-1)**2 - 24*t*t
                    lift -= 14*max(0,1-abs(t-.18)*19)
                else:
                    fold = (u-.5)/.30
                    lift = 1 + 5*sin(3.14*v) - 10*abs(fold)**3
                    lift += (9*sin(11*fold-9*v)+8*sin(16*fold+12*v))*(1-v)**3
                    lift -= 20*max(0,1-abs(abs(fold)-.33-.38*v)*7)**2 * (1-v)**2
                    lift -= 7*max(0,1-abs(v-.76+.11*fold)*8)
                    if y >= h-5:
                        lift += (-14,1,4,-3,-16)[y-h+5]
                lift += rng.randint(-2,2)
            elif pillow:
                lift += 3*sin(x*.52+sin(y*.17)) + rng.randint(-4, 4)
                lift -= 15*(1-sin(3.14*u))**3 * (1+sin(y*.45+x*.03))
                lift -= 12*max(0, 1-abs(v-.8)*10)
            elif leather:
                lift += rng.randint(-5, 5) + 8*sin(u*6.28+.33)*sin(v*3.14)
                lift += 13*max(0, 1-abs(u-.16)*8)
                if part in ("back", "pad", "calf"):
                    # Recessed, perforated centre. A narrow unpunched margin
                    # borders the twin rows of top stitching.
                    lift -= 9*sin(3.14*u)**4
                    if edge > 10 and not y%4 and (x+2*(y//4))%4 == 0:
                        lift -= 42
                    if part == "back":
                        lift -= 13*max(0, 1-abs(v-.72-.04*sin(3.14*u))*19)
            elif green:
                ridge = y+11*sin(x*.057+y*.014)+6*sin(x*.099-y*.044)
                band = int(ridge//15)
                diamond = abs((x+band*5)%10-5)+abs(ridge%15-7.5)*.53
                lift += (-13, 6, 21, -7, 13, -1)[band%6]
                lift += 19 if diamond < 3 else -9 if diamond > 6 else 0
                lift += rng.randint(-8, 8) + 5*((x+y)%2)
            else:
                # Carry each weft across the whole width. Low contrast and a small
                # variation in spacing keep the rows legible down a long saloon.
                curve = (2*u-1)**2
                phase = y - 3.5*curve - .55*sin(y*.137) - .3*sin(x*.162)
                band = phase % 6.6
                lift += 17*max(0,1-abs(band-1.8)*.72) - 9*max(0,1-abs(band-4.35))
                lift += rng.randint(-6,6) + (4 if (x+y)%3 == 1 else -2)
                lift -= 18*curve**3
                if part == "back":
                    seam = v - (.565 + .063*curve)
                    if seam > 0:
                        lift -= 26 + 13*max(0,1-22*seam)
                    elif seam > -.009:
                        lift += 13
                    # Paired textile guides for the sliding headrest, with a thin
                    # light thread beside each recessed seam.
                    guide = abs(abs(u-.5)-.146)*w
                    if .052 < v < .35 and guide < 3:
                        lift += (-27,16,-14)[int(guide)]
                    lift -= 24*max(0,1-abs(v-.425)*15)*max(0,1-curve*1.8)
                elif part == "pad":
                    lift -= 17*(1-v)**2 + 8*(1-curve)
                elif part == "front":
                    lift -= 22*v*v
            pixels[x,y] = tuple(max(0, min(255, round(c+lift))) for c in base)+(255,)
    g = ImageDraw.Draw(im)
    if not net and not (pillow and not leather):
        shadow = "#b5ab9b" if pillow else "#947458" if leather else "#433a38"
        thread = "#fffdf4" if pillow else "#fff1d6" if leather else "#cbb097" if green else "#a69b8c"
        g.rounded_rectangle((1,1,w-2,h-2), radius=5, outline=shadow)
        if leather or pillow:
            g.rounded_rectangle((2,2,w-3,h-3), radius=4, outline=thread)
        for margin in ((5,8) if leather and not pillow else (5,)):
            for x in (margin, w-1-margin):
                for y in range(margin, h-margin-2, 5):
                    g.line((x,y,x,y+2), fill=thread)
            for y in (margin,h-1-margin):
                for x in range(margin,w-margin-2,5):
                    g.line((x,y,x+2,y), fill=thread)
    _LABELS[key] = im
    return m.atlas.decal(key, im)


def cushion(m, x, z, half, low, high, start, end, paint, style, part, group="cabin"):
    """Seat pad, leg rest or pocket with the top oriented along the car."""
    a, b, c, d = ((x+dx,low,z+dz) for dx,dz in
                  ((-half,start),(half,start),(half,end),(-half,end)))
    e, f, g, h = ((px,high,pz) for px,_,pz in (a,b,c,d))
    pad = part in ("pad", "arm")
    if part == "pad" and style != "gran":
        # A rounded waterfall edge, sloping down slightly into the back cushion.
        e, f = ((px,high-.043,pz) for px,_,pz in (a,b))
        g, h = ((px,high-.015,pz) for px,_,pz in (c,d))
        i, j = (x-half,high,z+start+.057), (x+half,high,z+start+.057)
        u0,v0,u1,v1 = textile(m,style,"pad")
        roll = v1-.08*(v1-v0)
        m.quad(h,g,j,i,(u0,v0,u1,roll),3,group)
        m.quad(i,j,f,e,(u0,roll,u1,v1),3,group)
        m.quad(b,a,e,f,textile(m,style,"front"),3,group)
        for q in ((a,b,c,d),(a,d,h,i),(c,b,j,g),(d,c,g,h),
                  (a,i,e,e),(b,f,j,j)):
            m.quad(*q,paint,3,group)
        return
    for q in ((a,b,c,d),(a,d,h,e),(c,b,f,g)):
        m.quad(*q, paint, 3, group)
    m.quad(h,g,f,e, textile(m,style,part) if pad else paint, 3, group)
    m.quad(b,a,e,f, textile(m,style,"front") if part == "pad" else paint, 3, group)
    m.quad(d,c,g,h, paint if pad else textile(m,style,part), 3, group)


def upholstery(m, x, z, half, bottom, top, front, thickness, rake, face, edge,
               group="cabin", pillow=False):
    """A padded back with four narrow chamfers; rake is the total change in z."""
    def p(dx, y, depth):
        return (x+dx, y, z+front+depth+rake*(y-bottom)/(top-bottom))

    lip = min(.046, abs(thickness)*.24, (top-bottom)/4) * (1 if thickness > 0 else -1)
    a, b, c, d = p(-half, bottom, lip), p(half, bottom, lip), p(half, top, lip), p(-half, top, lip)
    e, f, g, h = p(-half, bottom, thickness), p(half, bottom, thickness), p(half, top, thickness), p(-half, top, thickness)
    inset = abs(lip)
    j, k = p(-half+inset, bottom+inset, 0), p(half-inset, bottom+inset, 0)
    l, n = p(half-inset, top-inset, 0), p(-half+inset, top-inset, 0)
    cloth = isinstance(face, tuple) and not pillow and group == "cabin"
    for q in ((a, b, f, e), (c, d, h, g),
              (a, j, k, b), (b, k, l, c), (c, l, n, d), (d, n, j, a)):
        m.quad(*q, edge, 3, group)
    trim = edge
    if cloth:
        u0, v0, u1, v1 = face
        trim = (u0, v0, u0+.23*(u1-u0), v1)
    m.quad(f, b, c, g, trim, 3, group)
    m.quad(a, e, h, d, trim, 3, group)
    # The GranClass shell faces the opposite end of the carriage.
    reverse = group.startswith("gran_back_") and thickness > 0 and isinstance(face,tuple)
    m.quad(e, f, g, h, face if reverse or cloth else edge, 3, group)
    if not pillow:
        m.quad(k, j, n, l, edge if reverse else face, 3, group)
        return
    # A soft, raised neck roll. Keep the four edges of the
    # pillow exactly on the existing chamfers and move with the chair back.
    left, right = (k,j) if thickness > 0 else (j,k)
    high_l, high_r = (l,n) if thickness > 0 else (n,l)
    centre_z = -.036 if thickness > 0 else .036
    def point(t, y, amount):
        return p((left[0]-x)*(1-2*t), y, amount*centre_z)
    lower, upper = bottom+inset, top-inset
    inside = [point(.17,lower+.034,1),point(.83,lower+.034,1),
              point(.83,upper-.031,.6),point(.17,upper-.031,.6)]
    r, s, t, u = inside
    for q, tint in (((left,right,s,r),0xd8d5cd), ((right,high_r,t,s),0xe4e1db),
                    ((high_r,high_l,u,t),0xf8f5ee), ((high_l,left,r,u),0xece9df)):
        m.quad(*q, tint, 3, group)
    m.quad(r,s,t,u,face,3,group)


def socket(m, x, y, z, face):
    # Flush twin-blade power outlet.
    for dx, w, h, color, depth in ((0, .068, .058, 0x858687, 0),
                                   (-.023, .007, .026, 0x262529, .003),
                                   (.023, .007, .026, 0x262529, .003)):
        a = z + face * depth
        m.quad((x+dx-w, y-h, a), (x+dx+w, y-h, a), (x+dx+w, y+h, a), (x+dx-w, y+h, a), color)


def seat_back(m, x, z, half, style, edge, grip):
    """Continuous weave around the taper of the seat, below the headrest rail."""
    u0,v0,u1,v1 = textile(m,style,"back")
    def section(y, width):
        a = .18+.158*(y-2.66)/1.38
        return [(x+side*half*width,y,z+a+d) for side,d in
                ((-1,0),(1,0),(1,.162),(-1,.162))]

    a,b,c,d = section(2.66,1)
    m.quad(a,b,c,d,edge)
    low = v1
    for y,w in ((3.934,.996),(4.008,.936),(4.04,.788)):
        e,f,g,h = section(y,w)
        high = v1-(v1-v0)*(y-2.66)/1.38
        face = (u0,high,u1,low)
        trim = (u0,high,u0+.22*(u1-u0),low)
        m.quad(b,a,e,f,face)
        m.quad(d,c,g,h,face)
        m.quad(a,d,h,e,trim)
        m.quad(c,b,f,g,trim)
        a,b,c,d,low = e,f,g,h,high
    m.quad(a,d,c,b,(u0,v0,u1,v0+.12*(v1-v0)))
    if grip:
        # Short, flared aisle-side handhold. Positive x faces the aisle on ABC.
        centre = x + grip*half*.68
        def handle(dx, dz, t):
            return (centre+dx*(.034+.014*t)+grip*.019*t,4.008+t*(.12+grip*dx*.015),
                    z+.419+dz*(.036+.009*t))
        foot, rim = ([handle(dx,dz,t) for dx,dz in ((-1,-1),(1,-1),(1,1),(-1,1))]
                     for t in (0,1))
        for i in range(4):
            m.quad(foot[i],foot[i-1],rim[i-1],rim[i],0x4a443f)
        m.quad(*rim[::-1],0x73695c)


def headrest(m, x, z, half, style):
    """Rounded, upholstered end rolls with a separate draped, hemmed slip."""
    u0,v0,u1,v1 = textile(m,style,"pillow")
    def uv(t):
        return u0 + t*(u1-u0)
    # x fraction, bottom, top, depth, textile U. The rear of each roll
    # intersects the raked seat body, so there is no hidden back face.
    shape = ((-.89,3.605,3.745,.243,0),(-.815,3.535,3.817,.177,.08),
             (-.55,3.507,3.859,.137,.20),(.55,3.507,3.859,.137,.80),
             (.815,3.535,3.817,.177,.92),(.89,3.605,3.745,.243,1))
    def ring(row):
        dx,lo,hi,depth,t = row
        at = x+dx*half
        return ((at,lo,z+depth),(at,hi,z+depth+.018),
                (at,hi-.018,z+.335),(at,lo+.015,z+.335),uv(t))
    a,b,c,d,left = ring(shape[0])
    m.quad(a,d,c,b,0xc8bca8)
    for section in shape[1:]:
        e,f,g,h,right = ring(section)
        m.quad(e,a,b,f,(right,v0,left,v1))
        m.quad(b,c,g,f,0xe4d9c8)
        m.quad(d,a,e,h,0xb7aa98)
        a,b,c,d,left = e,f,g,h,right
    m.quad(d,a,b,c,0xc8bca8)
    # The cloth hangs below the pad. Let the hem relax at the middle,
    # instead of stretching a flat white rectangle over the entire frame.
    def slip(side):
        return ((x+side*half*.572,3.415+.017*abs(side),z+.113),
                (x+side*half*.535,3.872-.008*abs(side),z+.128),
                (x+side*half*.553,3.861,z+.33))
    a,b,c = slip(-1)
    for side in (0,1):
        d,e,f = slip(side)
        m.quad(d,a,b,e,(uv(.5+side*.285),v0,uv(.215+side*.285),v1))
        m.quad(b,c,f,e,0xf6f0e2)
        a,b,c = d,e,f


def standard_seat(m, n, x, z, column, end):
    green = n == 9
    style = "green" if green else "warm" if n % 2 else "cool"
    pitch, half = (1.08, .466) if green else (.89, .393)
    if green:
        cloth, border, shell, arm = 0x887266, 0x614e42, 0x604f46, 0x695142
    elif n % 2:
        cloth, border, shell, arm = 0x827564, 0x73675e, 0xb0a6a1, 0xdcd1bc
    else:
        cloth, border, shell, arm = 0x67635e, 0x55524d, 0x9e9a93, 0xdcd1bc
    m.box(x-.13, 2, z-.15, x+.13, 2.56, z+.16, GRAPHITE)
    m.box(x-half, 2.48, z-.35, x+half, 2.61, z+.33, border)
    cushion(m, x, z, half, 2.61, 2.79, -.42, .33, cloth, style, "pad")
    grip = 1 if x < 0 and end else -1 if x > 0 and column == (2 if green else 3) else 0
    seat_back(m, x, z, half, style, border, grip)
    headrest(m, x, z, half, style)
    # Vertical tray, drop latch, literature pocket, bottle ring and a small instruction label.
    m.box(x-half+.04, 2.60, z+.42, x+half-.04, 3.55, z+.472, shell)
    m.box(x-half+.077, 3.01, z+.476, x+half-.077, 3.482, z+.508, 0xbeae99 if green else 0xd0cdca)
    m.box(x-.058, 3.443, z+.51, x+.058, 3.525, z+.534, GRAPHITE)
    label(m, (x, 3.264, z+.516), (0, 1), .304, .083, "枕は上下に動きます", "Adjustable headrest", MILK, 0x584f43)
    cushion(m, x, z, half-.09, 2.72, 2.94, .473, .51, GRAPHITE if green else 0x7d7977, style, "net")
    m.box(x-half+.06, 2.926, z+.47, x+half-.06, 2.953, z+.529, CHARCOAL if green else 0x686967)
    m.box(x+half-.22, 3.014, z+.509, x+half-.09, 3.067, z+.544, INOX)
    if not green and column in (1, 2, 3):
        socket(m, x, 2.646, z+.48, 1)
    if green:
        # Separate padded calf rest and bronze-trimmed seat shell.
        upholstery(m, x, z, half*.91, 2.17, 2.65, -.48, .132, .045, textile(m, style, "calf"), border)
        m.box(x-half, 3.73, z+.484, x+half, 3.77, z+.517, 0xb4a38b)
    for side in SIDES:
        if side == 1 and not end:
            continue
        ax = x + side*pitch/2
        w = .067 if green else .045
        m.box(ax-w, 2.56, z+.115, ax+w, 3.065, z+.31, shell)
        if not green:
            # Cream moulding, narrower and rounded over at the tip. One continuous
            # shell avoids the two intersecting cap and base boxes on each arm.
            a,b = (ax-w*.85,3.0,z-.378),(ax+w*.85,3.0,z-.378)
            c,d = (b[0],3.073,b[2]),(a[0],3.073,a[2])
            m.quad(b,a,d,c,arm)
            for dz,lo,hi in ((-.325,2.99,3.106),(.32,3.016,3.103)):
                e,f = (ax-w,lo,z+dz),(ax+w,lo,z+dz)
                g,h = (f[0],hi,f[2]),(e[0],hi,e[2])
                m.quad(a,e,h,d,arm)
                m.quad(f,b,c,g,arm)
                m.quad(d,h,g,c,0xeee4d0)
                m.quad(a,b,f,e,0xafa497)
                a,b,c,d = e,f,g,h
            m.quad(a,b,c,d,arm)
        if green:
            m.box(ax-w, 2.99, z-.378, ax+w, 3.08, z+.32, arm)
            m.box(ax-w+.004, 3.073, z-.364, ax+w-.004, 3.106, z+.235, 0x453d3b)
            socket(m, ax, 2.869, z+.108, -1)
            m.box(ax-.032, 3.11, z-.28, ax+.032, 3.115, z-.13, SILVER)
            m.rod((ax, 3.12, z+.24), (ax, 3.53, z+.30), .024, CHARCOAL, sides=6)
            m.rod((ax, 3.53, z+.30), (ax, 3.55, z+.185), .039, GRAPHITE, sides=6)
            m.rod((ax, 3.55, z+.184), (ax, 3.55, z+.178), .027, 0xffe9bd, 6, sides=6)


def controller(m, x, z):
    # Silver control strip on top of one armrest. Yellow preset keys,
    # call and reading-light keys, then paired arrows for three actuators.
    key = "gran-armrest"
    if key not in _LABELS:
        panel = Image.new("RGBA", (64, 160), "#e5e2d9")
        g = ImageDraw.Draw(panel)
        g.rounded_rectangle((1, 1, 62, 158), radius=11, fill="#a7a69f", outline="#4a4949", width=2)
        g.rounded_rectangle((4, 3, 59, 88), radius=10, fill="#64635e")
        for y, recline in ((20, 0), (45, 1)):
            g.ellipse((24, y-11, 46, y+11), fill="#eed68b", outline="#20201d")
            g.line([(40-4*recline,y-8),(32,y),(36,y+6),(32,y+7)],fill="#232321",width=3)
        g.ellipse((7, 61, 22, 76), fill="#eeeeeb")
        g.ellipse((12, 63, 17, 68), fill="#30302e")
        g.polygon([(12,69),(17,69),(20,74),(9,74)], fill="#353534")
        g.rounded_rectangle((25, 59, 56, 79), radius=7, fill="#b6764b")
        for i in range(4):
            y = 69 if i == 0 else 80+i*20
            for sign in (-1, 1):
                a = (41 if i == 0 else 31)+sign*(7 if i == 0 else 13)
                r = 6 if i == 0 else 8
                g.ellipse((a-r, y-r, a+r, y+r), fill="#e2e2dc", outline="#7a7976")
                g.line([(a-sign*2, y-3), (a+2*sign, y), (a-sign*2, y+3)], fill="#393a39", width=2)
        g.line([(34,94), (28,113), (34,120), (31,139)], fill="#494845", width=4)
        _LABELS[key] = panel
    m.box(x-.084, 3.205, z+.162, x+.084, 3.25, z+.637, INOX)
    m.decal((x,3.254,z+.399), (-.162,0,0), (0,0,.463), key, _LABELS[key])


def bolster(m, a, z):
    # Curved side of the back shell, silver reveal and inlaid dark side trim.
    outline = ((-.989,2.30),(-.989,3.85),(-.925,3.999),(-.77,4.07),
               (-.498,4.07),(-.326,3.97),(-.221,3.79),(-.184,3.22),(-.19,2.3))
    for p,q in zip(outline,outline[1:]+outline[:1]):
        def point(s,v):
            return (a+s*.057,v[1],z+v[0])
        m.quad(point(-1,p),point(1,p),point(1,q),point(-1,q),LEATHER)
        for s in SIDES:
            center = (a+s*.057,3.26,z-.56)
            m.quad(center,point(s,p),point(s,q),center,0xbaa78f)
    m.box(a-.061, 2.32, z-.211, a+.061, 3.18, z+.632, SAND)
    m.box(a-.070, 2.48, z-.177, a+.070, 3.134, z+.581, WALNUT)
    m.box(a-.075, 3.087, z-.214, a+.075, 3.137, z+.617, SILVER)
    m.box(a-.079, 3.137, z-.224, a+.079, 3.218, z+.633, LEATHER)
    cushion(m, a, z, .073, 3.218, 3.238, -.217, .149, IVORY, "gran", "arm")


def gran_seat(m, x, z, seat):
    """Fixed shell and a moving leather seat, footrest and back, 8.7° -> 45°."""
    back, leg, pad = f"gran_back_{seat}", f"gran_leg_{seat}", f"gran_pad_{seat}"
    # The shell stays clear of the next row when the actuators extend.
    m.box(x-.55, 2.02, z-.52, x+.55, 2.57, z+.32, 0x5f5147)
    m.box(x-.31, 2, z-.59, x+.31, 2.08, z+.36, GRAPHITE)
    upholstery(m, x, z, .624, 2.21, 4.015, -1.045, .059, 0, 0xd6c9b5, 0xb7a58d)
    upholstery(m, x, z, .595, 3.871, 4.050, -1.025, .133, .062, LEATHER, SAND)
    m.box(x-.461, 2.69, z-1.056, x+.461, 2.96, z-1.043, WALNUT)
    m.box(x-.422, 2.73, z-1.06, x+.422, 2.92, z-1.057, TEAK)
    m.box(x-.45, 2.924, z-1.074, x+.45, 2.956, z-1.058, 0xd7c9ac)
    control_side = -1 if seat % 3 == 1 else 1
    for s in SIDES:
        a = x+s*.59
        bolster(m, a, z)
        if s == control_side:
            controller(m, a, z)
            socket(m, a, 2.86, z+.638, 1)
            m.rod((a, 3.63, z-.22), (a-s*.024, 3.647, z-.072), .016, CHARCOAL)
            m.rod((a-s*.024, 3.647, z-.072), (a-s*.068, 3.603, z+.069), .016, CHARCOAL)
            m.rod((a-s*.068, 3.603, z+.069), (a-s*.11, 3.534, z+.162), .039, 0xb7b1a6)
            m.rod((a-s*.11, 3.534, z+.162), (a-s*.115, 3.524, z+.171), .031, 0xffe7b5, 6)
        else:
            m.box(a-.072, 3.215, z+.173, a+.072, 3.246, z+.608, 0x867867)
            m.box(a-.061, 3.246, z+.193, a+.061, 3.25, z+.549, 0xd9cdb9)
            m.box(a-.045, 3.25, z+.56, a+.045, 3.253, z+.597, INOX)
    if seat % 3 == 1:
        # Folded divider between the paired chairs.
        x0 = x-.70
        m.box(x0-.016, 3.15, z-.812, x0+.016, 4.012, z-.12, 0x948776)
        m.box(x0-.019, 3.21, z-.137, x0+.019, 3.995, z-.102, SILVER)
        m.box(x0-.019, 3.99, z-.799, x0+.019, 4.025, z-.139, SILVER)
    m.box(x-.49, 2.53, z-.36, x+.49, 2.79, z+.388, LEATHER, 3, pad)
    cushion(m, x, z, .392, 2.77, 2.814, -.31, .382, IVORY, "gran", "pad", pad)
    for s in SIDES:
        cushion(m, x+s*.45, z, .046, 2.67, 2.841, -.27, .32, LEATHER, "gran", "arm", pad)
    # Model the moving parts in the same rest pose used by E5Instruments.seat.
    upholstery(m, x, z, .491, 2.677, 4.022, -.339, .157, -.205, LEATHER, SAND, back)
    upholstery(m, x, z, .294, 2.795, 3.682, -.202, .081, -.136, textile(m,"gran","back"), SAND, back)
    for side in SIDES:
        upholstery(m, x+side*.389, z, .098, 2.803, 3.69, -.208, .118, -.134, textile(m,"gran","wing"), SAND, back)
        upholstery(m, x+side*.4, z, .104, 3.655, 3.991, -.349, .179, -.052, textile(m,"gran","roll"), SAND, back)
    upholstery(m, x, z, .426, 3.64, 4.014, -.335, .164, -.052, SAND, LEATHER, back)
    upholstery(m, x, z, .343, 3.647, 3.954, -.127, -.126, -.026,
               textile(m,"gran","pillow"), 0xe8e0cf, back, pillow=True)
    m.box(x-.429, 2.12, z+.23, x+.429, 2.72, z+.365, SAND, 3, leg)
    cushion(m, x, z, .401, 2.183, 2.679, .356, .414, IVORY, "gran", "calf", leg)
    m.box(x-.401, 2.132, z+.245, x+.401, 2.198, z+.467, 0x6d5748, 3, leg)


def deck(m, n, first, last, aisle):
    premium = n >= 9
    cab = n in (1, 10)
    start = -.425 if cab else -21.795
    end = 21.795
    m.box(-2.86, 1.815, start, 2.86, 2, end, 0x877f75 if premium else 0x848589)
    m.box(-2.70, 5.802, start, 2.70, 5.95, end, 0xe1d8c5 if premium else MILK)
    carpet = 0x795039 if n == 9 else 0x873027 if n == 10 else 0x837b78
    m.box(-2.854, 2, first, 2.854, 2.009, last, carpet)
    m.box(aisle-.568, 2.009, first, aisle+.568, 2.014, last, 0x9a3935 if n == 10 else 0x80746b)
    for s in SIDES:
        # Fill the inner cove at roof height without protruding through the arched shell.
        m.quad((2.857*s, 5.31, start), (2.707*s, 5.806, start),
               (2.707*s, 5.806, end), (2.857*s, 5.31, end), MILK)
        m.box(aisle+s*.56, 2.014, first, aisle+s*.584, 2.017, last, SAND if premium else 0xaba19a)
        if n == 10:
            m.box(aisle+s*.535, 2.014, first, aisle+s*.548, 2.017, last, 0xd59257)
        # Luggage rails, overhead stowage, warm linear luminaires and ceiling air returns.
        edge = 1.89 if n == 10 else 1.924
        m.box(s*2.837, 4.91, first, s*edge, 5.027, last, WALNUT if premium else 0xa6a19b)
        m.box(s*edge, 4.925, first, s*(edge-.065), 5.11, last, ASH if premium else SILVER)
        m.box(s*(edge-.064), 4.951, first, s*(edge-.072), 4.981, last, 0x917353 if premium else 0x72747b)
        if n == 10:
            m.quad((s*(edge-.037), 5.065, first), (s*1.53, 5.59, first),
                   (s*1.53, 5.59, last), (s*(edge-.037), 5.065, last), TEAK)
            m.box(s*1.504, 5.55, first, s*1.93, 5.78, last, WALNUT)
        else:
            m.box(s*2.81, 5.051, first, s*2.834, 5.43, last, 0xa19e99)
        m.box(s*1.475, 5.56, first, s*1.817, 5.802, last, ASH if premium else 0xd4d0ca)
        m.box(s*1.21, 5.70, first, s*1.51, 5.80, last, 0xeee1c8 if premium else 0xf6f6f0)
        if n < 10:
            m.box(s*1.238, 5.684, first, s*1.461, 5.704, last, 0xffe6a5 if premium else 0xfff6de, 6)
        else:
            m.box(s*1.343, 5.689, first, s*1.438, 5.704, last, 0xf6ca91, 6)
        m.box(s*2.351, 4.88, first, s*2.447, 4.911, last, 0xffdbac if premium else 0xfff4df, 6)
        if n < 10:
            for j in range(3):
                x = .33+j*.047
                m.box(s*x, 5.79, first, s*(x+.028), 5.801, last, 0x716a61)
    for a, b in ((start+.1, first-.08), (last+.08, end-.1)):
        vestibule.bay(m,n,a,b)
    if n == 10:
        # Short transverse lines of light are characteristic of the original E514 saloon.
        m.box(-1.342, 5.718, first, 1.342, 5.796, last, 0x867667)
        for row in range(1,7):
            z = first+(last-first)*row/7
            m.box(-1.337, 5.713, z-.071, 1.337, 5.721, z+.071, 0x5d4f43)
            m.box(-1.321, 5.71, z-.043, 1.321, 5.715, z+.043, 0xffedd5, 6)
    for zi, side in ((first, 1), (last, -1)):
        divider(m, n, zi, side, aisle)
    end_wall(m, 21.72, 11, False)
    if cab:
        end_wall(m, -.4, 10, True)
    else:
        end_wall(m, -21.72, 10, False)


def sliding_partition(m, n, z, facing, x):
    group = "door_13_a" if facing > 0 else "door_14_a"
    timber = vestibule.tile(m, "bronze" if n==10 else "steel")
    a,b = x-.75,x+.75
    left,right,low,high = x-.265,x+.265,2.968,4.672
    def slab(l,y,r,t,c,thick=.031):
        m.box(l,y,z-thick,r,t,z+thick,c,3,group)
    slab(a,2.025,b,2.181,INOX)
    if n>=9:
        slab(a,2.181,b,4.973,timber)
        for side in SIDES:
            label(m, (x+.592,3.61,z+side*.034),(0,side),.174,.21,"押","PUSH",0x504944,size=(42,48),group=group)
            if n==10:
                label(m,(x,4.347,z+side*.035),(0,side),.969,.136,"GranClass",bg=0xbbaa98,ink=0xeee4db,size=(100,19),group=group)
    else:
        slab(a,2.181,left,4.973,timber)
        slab(right,2.181,b,4.973,timber)
        slab(left,2.181,right,low,0x82776b)
        slab(left,high,right,4.973,0xb4a892)
    slab(b-.041,2.046,b,4.968,GRAPHITE,.037)
    slab(b-.064,2.046,b-.041,4.968,SILVER,.035)
    if n < 9:
        m.quad((left,low,z),(right,low,z),(right,high,z),(left,high,z),0x383538,1,group)
    # Four radiused upper/lower corners. Each return terminates against the glass.
    def pane(inset):
        r=.13-inset
        return [(u+r*cos(radians(90*j+18*i)),v+r*sin(radians(90*j+18*i)))
                for j,(u,v) in enumerate(((right-.13,high-.13),(left+.13,high-.13),
                                          (left+.13,low+.13),(right-.13,low+.13))) for i in range(6)]
    for side in SIDES:
        def rim(points,t):
            return [(u,v,z+side*t) for u,v in points]
        m.rod((a+.086,3.316,z+side*.052),(a+.086,3.493,z+side*.052),.017,SILVER,3,group,6)
        if n < 9:
            outer = rim([(right,high)]*6+[(left,high)]*6+[(left,low)]*6+[(right,low)]*6,.031)
            for inner,finish in ((rim(pane(0),.031),timber),(rim(pane(.019),.04),INOX),
                                 (rim(pane(.031),.036),CHARCOAL),(rim(pane(.034),0),GRAPHITE)):
                for j in range(len(inner)):
                    points=(outer[j-1],outer[j],inner[j],inner[j-1])
                    m.quad(*(points if side > 0 else points[::-1]),finish,3,group)
                outer=inner
        # Sensor housing remains attached to the header as the leaf retracts.
        m.box(x-.263,4.985,z+side*.10,x+.263,5.049,z+side*.141,GRAPHITE)
        m.box(x-.08,4.995,z+side*.141,x+.08,5.034,z+side*.147,0x0d181b)
        m.box(x+.178,5.009,z+side*.141,x+.196,5.026,z+side*.148,0x8ebe7b)


def divider(m, n, z, facing, aisle):
    sliding_partition(m, n, z, facing, aisle)
    color = finish(m, "walnut" if n == 10 else "maple" if n == 9 else "ash")
    for side in SIDES:
        a, b = aisle+side*.75, side*2.822
        m.box(a, 2.01, z-.075, b, 5.78, z+.075, color)
        m.box(a, 2.01, z-.088, a+side*.092, 4.996, z+.088, GRAPHITE)
        m.box(a+.025*side, 2.015, z-.09, a+.058*side, 4.993, z+.09, SILVER)
        m.box(a+.11*side, 2.01, z-.083, b, 2.144, z+.083, INOX)
        # Tall book-matched panels run vertically on the saloon and vestibule faces.
        for direction in SIDES:
            t=z+direction*.078
            m.quad((a,2.148,t),(b,2.148,t),(b,5.759,t),(a,5.759,t),color)
        m.box(a,4.971,z-.094,b,5.587,z+.094,0x544535 if n>=9 else 0xb8a58d)
        x = a + side*.198
        m.rod((x, 2.89, z-facing*.155), (x, 4.51, z-facing*.155), .034, SILVER)
        for h in (2.89, 4.51):
            m.rod((x, h, z-facing*.073), (x, h, z-facing*.155), .035, INOX)
    m.box(aisle-.752, 4.99, z-.075, aisle+.752, 5.78, z+.075, color)
    m.box(aisle-.78, 2.01, z-.13, aisle+.78, 2.025, z+.13, SILVER)
    m.box(aisle-.78, 4.961, z-.093, aisle+.78, 5.018, z+.093, GRAPHITE)
    vestibule.saloon_end(m,n,z,facing,aisle)
    m.box(-1.835, 5.037, z-.105, 1.835, 5.563, z+.105, 0x695949)
    m.box(-1.288, 5.073, z-.12, 1.288, 5.527, z+.12, 0x0f1216)
    m.screen((0, 5.30, z+facing*.126), (facing*2.513, 0, 0), (0, .407, 0), 9)
    label(m, (-1.488*facing, 5.3, z+facing*.121), (0, facing), .32, .365, str(n),
          bg=0x594439, size=(64, 64))
    label(m, (1.476*facing, 5.3, z+facing*.121), (0, facing), .286, .286, "禁煙",
          bg=MILK, size=(64, 64), style="smoke")
    cls = (("普通車", "Ordinary"), ("グリーン車", "Green Car"), ("グランクラス", "GranClass"))[max(0, n-8)]
    label(m, (aisle, 5.307, z-facing*.124), (0, -facing), 1.355, .368,
          f"{n}  {cls[0]}", cls[1], 0x294b44 if n < 10 else WALNUT)
    x = aisle-.995
    m.box(x-.095, 3.459, z-.108, x+.095, 3.724, z+.108, 0x4c4d4c)
    label(m, (x, 3.589, z+facing*.113), (0, facing), .16, .215, "開", "OPEN", 0x3c8352, size=(48, 64))
    if n == 5:
        label(m, (-1.82, 4.03, z+facing*.093), (0, facing), .385, .385, "車いす",
              bg=0x205497, size=(64, 64), style="wheel")
        if facing > 0:
            label(m, (1.94, 4.25, z-facing*.093), (0, -facing), .66, .245, "AED", "AED", 0xb12e33)
    elif n == 7:
        label(m, (-1.8, 4.09, z+facing*.093), (0, facing), 1.08, .292, "TRAIN DESK", "Work & Study", 0x284462)


def end_wall(m, z, ident, cab):
    group = f"door_{ident}_a"
    for s in SIDES:
        m.box(s*.76, 2, z-.063, s*2.796, 5.76, z+.063, CLOUD)
        m.box(s*.751, 2, z-.072, s*.827, 5.34, z+.072, INOX)
        m.box(s*.859, 2, z-.071, s*2.8, 2.132, z+.071, SILVER)
        m.box(s*.481, 3.138, z-.031, s*.757, 4.749, z+.031, 0xdadada, 3, group)
        m.box(s*.457, 3.137, z-.039, s*.505, 4.75, z+.039, GRAPHITE, 3, group)
        m.box(-.476, 3.106 if s < 0 else 4.703, z-.037, .476, 3.158 if s < 0 else 4.758, z+.037,
              GRAPHITE, 3, group)
    m.box(-.756, 5.32, z-.064, .756, 5.78, z+.064, CLOUD)
    m.box(-.754, 2.024, z-.032, .754, 3.14, z+.032, 0xd9d6cf, 3, group)
    m.box(-.754, 4.748, z-.032, .754, 5.317, z+.032, 0xd9d6cf, 3, group)
    m.quad((-.475, 3.15, z), (.475, 3.15, z), (.475, 4.728, z), (-.475, 4.728, z), 0x9cabb2, 1, group)
    for s in SIDES:
        m.rod((-.602, 3.423, z+s*.074), (-.602, 4.016, z+s*.074), .021, INOX, 3, group)
        label(m, (0, 4.954, z+s*.039), (0, s), .936, .255,
              *(("乗務員室", "Crew only") if cab else ("自動ドア", "Sliding door")), group=group)

    m.box(-.755, 2.002, z-.077, .755, 2.021, z+.077, SILVER)


def rooms(m, start, end, text, english, second=None, wood=False, sides=SIDES):
    for s in sides:
        title, sub = second if s > 0 and second else (text, english)
        color = finish(m, "walnut" if wood or m.car_number>=9 else "ash")
        mid = (start+end)/2
        m.box(.86*s, 2, start, 2.818*s, 5.75, end, color)
        m.box(.847*s, 2.01, start, .862*s, 2.144, end, INOX)
        half = min(.613, (end-start)*.47)
        m.box(.838*s, 2.145, mid-half, .862*s, 5.07, mid+half, INOX)
        m.box(.826*s, 2.163, mid-half+.059, .839*s, 5.017, mid+half-.059, vestibule.tile(m,"bronze" if wood else "birch"))
        m.quad((s*.823,5.224,mid-.428),(s*.823,5.224,mid+.428),
               (s*.823,5.462,mid+.428),(s*.823,5.462,mid-.428),finish(m,"return"))
        for t in (start,end):
            m.box(s*.845,2.151,t-.012,s*.869,5.756,t+.012,0x71604f)
        m.box(.805*s, 3.29, mid-half+.105, .832*s, 3.84, mid-half+.154, GRAPHITE)
        label(m, (.817*s, 4.32, mid), (-s, 0), 1.45*half, .293, title, sub, WALNUT if wood else 0x40505b)
        if "トイレ" in title:
            m.box(.798*s, 3.86, mid-half+.105, .834*s, 3.928, mid-half+.268, 0x188479)
            if "多機能" in title:
                label(m, (.81*s, 4.754, mid), (-s, 0), .32, .32, "車いす", bg=0x255794, size=(64, 64), style="wheel")
            else:
                icon = "women" if "女性" in title else "men" if "男性" in title else "smoke"
                label(m, (.81*s, 4.754, mid), (-s, 0), .32, .32, icon, bg=MILK, size=(64, 64), style=icon)


def facilities(m, start, end, accessible):
    split = start+(end-start)*(.37 if accessible else .43)
    mid = (split+end)*.5
    if accessible and start < 16:  # E525-404, car 5
        rooms(m, split, end, "多機能トイレ", "Accessible WC", sides=(1,))
        rooms(m, split, mid, "女性用トイレ", "Ladies", sides=(-1,))
        rooms(m, mid, end, "男性用トイレ", "Men", sides=(-1,))
    else:
        rooms(m, split, end, "男性用トイレ", "Men", sides=(-1,))
        rooms(m, split, mid, "女性用トイレ", "Ladies", sides=(1,))
        rooms(m, mid, end, *(("多機能トイレ", "Accessible WC") if accessible else ("トイレ", "Restroom")), sides=(1,))
    for s in SIDES:
        mid = .5*(start+split)
        m.box(s*1.59, 2.02, start, s*2.8, 3.305, split, 0xb1a696)
        m.box(s*1.58, 3.305, start, s*2.82, 3.371, split, MILK)
        m.box(s*2.769, 3.404, start, s*2.83, 5.202, split, GRAPHITE)
        m.box(s*2.756, 3.54, start+.074, s*2.77, 5.017, split-.074, 0xa4bbbf)
        m.box(s*2.697, 5.044, start+.061, s*2.778, 5.137, split-.061, 0xffefd2, 6)
        m.rod((s*2.054, 3.37, mid), (s*2.054, 3.383, mid), .365, 0x888b88, sides=12)
        m.rod((s*2.054, 3.384, mid), (s*2.054, 3.392, mid), .319, 0xc0bfba, sides=12)
        m.rod((s*2.054, 3.393, mid), (s*2.054, 3.404, mid), .062, GRAPHITE)
        m.rod((s*2.53, 3.37, mid), (s*2.53, 3.638, mid), .042, SILVER)
        m.rod((s*2.53, 3.638, mid), (s*2.263, 3.635, mid), .041, SILVER)
        label(m, (s*2.045, 3.001, start-.003), (0, -1), .798, .256, "洗面所", "Washroom")


def desk(m):
    # The windscreen overhang narrows forward. Only the rear of the console
    # reaches the full crew-room width. The driver sits to the left of centre.
    m.box(-2.68, 1.812, -7.7, 2.68, 1.997, -.39, 0x70787a)
    m.box(-2.26, 1.814, -9.71, 2.26, 1.997, -7.7, 0x70787a)
    m.box(-1.5, 5.716, -8.01, 1.5, 5.792, -7.12, 0x8f989a)
    m.box(-1.68, 5.716, -7.12, 1.68, 5.792, -.398, 0x8f989a)
    m.box(-.692, 5.598, -7.972, .692, 5.726, -7.67, GRAPHITE)
    m.box(-.563, 5.59, -7.938, .563, 5.6, -7.7, 0xfff8ed, 6)
    # Overhead sun visor and formation board. The observer and driver can see the
    # first numeral in the corner of the screen even when the visor is raised.
    m.box(-1.656, 5.339, -9.302, 1.656, 5.399, -8.987, 0x494f4d)
    # Sunshade extrusion, lower rubber trim and a recessed pull at the centre.
    m.box(-1.65, 5.328, -9.021, 1.65, 5.373, -8.971, 0x313a3b)
    m.box(-1.628, 5.369, -8.976, 1.628, 5.395, -8.964, 0x88908f)
    m.box(-1.624, 5.331, -8.973, 1.624, 5.342, -8.962, 0x151e22)
    for s in SIDES:
        m.box(s*1.573, 5.314, -9.304, s*1.655, 5.418, -8.954, 0x293437)
        m.rod((s*.131,5.336,-8.981),(s*.131,5.272,-8.923),.015,0x394246)
        m.rod((s*1.615,5.361,-8.951),(s*1.615,5.361,-8.946),.017,INOX,sides=6)
    m.rod((-.132,5.272,-8.923),(.132,5.272,-8.923),.021,CHARCOAL)
    m.box(-.103, 5.447, -8.829, .103, 5.513, -8.766, 0x454b4a)
    m.box(-.063, 5.468, -8.764, -.01, 5.497, -8.758, 0x191e1e)
    for x in (.021,.051):
        m.box(x, 5.469, -8.764, x+.018, 5.497, -8.758, 0xf4e7d5, 6)

    m.quad((-1.5, 5.716, -8.01), (1.5, 5.716, -8.01),
           (1.66, 5.399, -9.301), (-1.66, 5.399, -9.301), 0x9ea4a4)
    m.box(1.016, 5.427, -8.715, 1.54, 5.654, -8.622, 0x858c8d)
    label(m, (1.276, 5.553, -8.619), (0, 1), .426, .111, "U 4", size=(100, 32), bg=0x858c8d)
    for s in SIDES:
        # Padded lateral covers beside the dark centre cowl.
        m.quad((s*.98, 3.86, -9.32), (s*.88, 4.075, -12.97),
               (s*1.941, 4.015, -11.66), (s*2.375, 3.847, -9.23), 0x373f42)
        m.quad((s*1.941, 4.015, -11.66), (s*2.588, 3.828, -10.691),
               (s*2.718, 3.772, -7.904), (s*2.375, 3.847, -9.23), 0x727c7e)
        m.quad((s*2.375, 3.847, -9.23), (s*2.718, 3.772, -7.904),
               (s*2.465, 3.239, -7.822), (s*2.089, 3.239, -9.237), 0x697479)
        m.quad((s*1.5, 5.715, -7.991), (s*2.093, 5.283, -7.991),
               (s*2.776, 5.31, -.405), (s*1.68, 5.715, -.405), 0xa9afac)
        m.box(s*2.468, 2, -7.9, s*2.643, 3.26, -2.24, 0xb8bdba)
        m.box(s*1.729, 2, -7.855, s*2.455, 2.748, -7.101, 0x626669)
        m.box(s*1.696, 2.75, -7.874, s*2.454, 2.93, -7.102, 0x435667)
        m.box(s*1.697, 2.921, -7.163, s*2.45, 3.829, -7.053, 0x405567)
        m.rod((s*1.57, 2.444, -.563), (s*1.57, 4.768, -.563), .042, INOX)
    m.box(-1.55, 2, -8.17, .45, 2.28, -6.76, 0x585e5c)
    m.box(-1.546, 2.256, -6.778, .446, 2.288, -6.759, 0xccc9bb)
    m.box(-.97, 2.28, -7.775, -.13, 2.362, -7.023, CHARCOAL)
    m.rod((-.55, 2.32, -7.42), (-.55, 2.913, -7.42), .158, GRAPHITE)
    m.box(-1.01, 2.889, -7.85, -.09, 3.045, -6.99, 0x6b7579)
    upholstery(m, -.55, -7.42, .465, 2.907, 4.244, .334, .192, .104, 0x858d8d, 0x5f686a)
    upholstery(m, -.55, -7.42, .36, 4.13, 4.436, .372, .144, .036, 0xb7c1c5, 0x73828a)
    for i in range(17):
        y = 3.071+i*.063
        m.box(-.968,y,-6.881+i*.0048,-.132,y+.012,-6.867+i*.0048,0xabb0ae)
    # Wings carry the auxiliary handset, local switch banks and emergency stop.
    m.box(-2.11, 1.997, -9.376, 2.11, 3.219, -8.548, 0x677074)
    m.box(-2.146, 3.199, -9.47, 2.146, 3.404, -8.044, 0x434b4e)
    m.box(-2.161, 3.365, -9.437, 2.161, 3.433, -8.06, 0x687174)
    m.box(-2.122, 3.419, -9.4, 2.122, 3.892, -9.082, CHARCOAL)
    m.box(-1.798, 3.825, -9.215, 1.798, 4.089, -9.017, 0x2b3237)
    m.box(-1.843, 4.059, -9.222, 1.843, 4.102, -8.926, 0x4b5458)
    for s in SIDES:
        m.box(s*1.184, 2.106, -8.589, s*2.125, 3.268, -8.075, 0x838e8d)
        for j in range(6):
            m.box(s*1.39, 2.46+j*.058, -8.071, s*1.93, 2.482+j*.058, -8.064, GRAPHITE)
        m.box(-.55+s*.111, 2.289, -8.289, -.55+s*.399, 2.369, -8.068, CHARCOAL)
    # Three inset displays. The live planes use the same width, cant and centre
    # in E5Instruments.draw(), including the inward yaw of both outer screens.
    for s in SIDES:
        x = s*.578
        m.box(x-.012, 3.973, -9.224, x+.012, 4.105, -8.924, 0x20272a)
        m.box(s*1.718, 4.064, -9.173, s*1.748, 4.106, -8.941, 0x20272a)
        for dx in (.528,.632,1.684):
            m.rod((s*dx,4.102,-8.991),(s*dx,4.111,-8.991),.011,INOX,sides=6)
    for i in (-1, 0, 1):
        tilt, yaw = radians(-30), radians(-i*12)
        def p(x, y, d):
            h, depth = y*cos(tilt)-d*sin(tilt), y*sin(tilt)+d*cos(tilt)
            return (i*1.156+x*cos(yaw)+depth*sin(yaw), 3.747+h, -8.845+abs(i)*.122-x*sin(yaw)+depth*cos(yaw))
        for width, height, front, back, color in ((.563, .365, 0, -.123, 0x2f363b),
                                                    (.523, .327, .008, -.003, 0x5f696a),
                                                    (.493, .302, .017, .007, 0x111920)):
            a = [p(w*width, h*height, front) for w,h in ((-1,-1), (1,-1), (1,1), (-1,1))]
            b = [p(w*width, h*height, back) for w,h in ((-1,-1), (1,-1), (1,1), (-1,1))]
            m.quad(*a, color)
            m.quad(*reversed(b), color)
            for k in range(4):
                m.quad(a[k-1], b[k-1], b[k], a[k], color)
    for side, group, title in ((1, "cab_handle", "主幹制御器"), (-1, "cab_brake", "ブレーキ")):
        x = side*.62-.55
        m.box(x-.218, 3.431, -8.493, x+.218, 3.479, -8.106, 0x272e32)
        for i in range(7):
            z = -8.415+i*.042
            m.box(x+side*.074, 3.48, z, x+side*.18, 3.484, z+.011, 0xe0c785 if i == 5 else SILVER)
        m.rod((x, 3.429, -8.2), (x, 3.717, -8.2), .046, SILVER, 3, group)
        m.rod((x-.18, 3.724, -8.2), (x+.18, 3.724, -8.2), .065, 0x191d1d, 3, group, 12)
        m.rod((x+side*.18, 3.724, -8.2), (x+side*.203, 3.724, -8.2), .049, 0xb4b8ac, 3, group)
        label(m, (x, 3.296, -8.037), (0, 1), .395, .098, title, size=(144, 32))
        # Lever toggles and annunciator covers on both shoulders.
        for row in range(2):
            for j in range(5):
                a, b = (.502 if side > 0 else -.884)+side*j*.14, -8.398+row*.188
                if side < 0 and j < 4:
                    continue
                m.box(a-.056, 3.432, b-.07, a+.056, 3.467, b+.07, CHARCOAL)
                m.box(a-.041, 3.467, b-.051, a+.041, 3.516, b+.051,
                      (0xb0bdac, 0x7aac81, 0xb77c71, 0xd4ac58, 0x899fa0)[(j+2*row)%5])
        label(m, (1.15 if side > 0 else -.56, 3.302, -8.036), (0, 1), .657, .108,
              "灯具   予備   ワイパー" if side>0 else "戸閉   確認   復帰", size=(192, 32))
    m.box(-.853, 3.432, -8.472, -.247, 3.453, -8.118, 0x272e33)
    key, image = print_art(m, "E5", "320 km/h", 0x2d393b, size=(112, 54))
    m.decal((-.55, 3.457, -8.296), (.51, 0, 0), (0, 0, -.275), key, image)
    m.rod((-1.853, 3.43, -8.248), (-1.853, 3.514, -8.248), .119, 0xc8af7c, sides=12)
    m.rod((-1.853, 3.514, -8.248), (-1.853, 3.584, -8.248), .088, 0xc32d24, sides=12)
    label(m, (-1.852, 3.30, -8.038), (0, 1), .333, .091, "非常", bg=0xba392b, size=(96, 32))
    m.box(1.73, 3.429, -8.726, 2.067, 3.502, -8.116, CHARCOAL)
    m.rod((1.85, 3.574, -8.66), (1.891, 3.559, -8.179), .066, 0x282d2e)
    for z in (-8.66, -8.179):
        m.box(1.766, 3.505, z-.073, 1.994, 3.62, z+.073, 0x313839)
    label(m, (1.89, 3.3, -8.037), (0, 1), .358, .088, "列車無線", size=(112, 32))


def row_columns(number, row):
    if number == 10:
        return (0, 1, 2)
    if number == 9:
        return (0, 1, 3) if row == 14 else (0, 1, 2, 3)
    if row == 1:
        return (0, 1, 2)
    if (number, row) in ((1, 6), (5, 12)):
        return (0, 1, 3, 4)
    return (0, 1, 2, 3, 4)


def row_labels(m, n, columns, indices, row, z):
    for s in SIDES:
        side = [i for i in indices if s*columns[i] > 0]
        if not side:
            continue
        names = " ".join("ABCDE"[i] for i in side)
        ink = 0xf7eee4
        bg = 0x693d28 if n >= 9 else 0x3c4445
        x=1.795 if n==10 else 1.825
        m.box(x*s, 4.897, z-.362, 1.92*s, 5.082, z+.362, bg)
        label(m, ((x-.005)*s, 4.991, z), (-s, 0), .686, .156, f"{row}    {names}", bg=bg, ink=ink, size=(144, 32))
        if n == 10:
            # Quarter-rounded overhead bins with recessed pulls, never open shelves.
            for step, (x0, y0, x1, y1) in enumerate(((1.853, 5.047, 1.671, 5.209),
                                                       (1.671, 5.209, 1.571, 5.351),
                                                       (1.571, 5.351, 1.514, 5.594))):
                m.quad((s*x0, y0, z-1.129), (s*x1, y1, z-1.129),
                       (s*x1, y1, z+1.129), (s*x0, y0, z+1.129), (0xb1977c, 0xbea58c, 0xc8ad90)[step])
            m.box(1.634*s, 5.172, z-.218, 1.695*s, 5.239, z+.218, 0x615346)
            m.box(1.621*s, 5.179, z-.175, 1.64*s, 5.204, z+.175, SILVER)
        else:
            m.box(2.747*s, 4.72, z-.058, 2.84*s, 4.912, z+.058, 0xc2bdb3)
            m.box(2.698*s, 4.726, z-.025, 2.754*s, 4.776, z+.025, GRAPHITE)
            # Outlet by each window, below the sill.
            m.box(2.803*s, 2.429, z-.105, 2.855*s, 2.582, z+.105, 0xb8b6af)
            label(m, (2.799*s, 2.501, z), (-s, 0), .177, .108, "AC 100V", "50 Hz", 0x585859, size=(68, 40))


def interior(m, n):
    first, pitch, count, aisle = ROWS[n]
    last = first + (count-1)*pitch
    start, end = first-(1.22 if n == 10 else 1.13), last+(1.24 if n == 10 else 1.13)
    deck(m, n, start, end, aisle)
    saloon_trim(m, n, start, end, aisle, pitch, count)
    if n in (1, 10):
        desk(m)
    if n < 9:
        luggage(m, first)
    elif n == 9:
        luggage(m, 14.69, .543, -1)
    if n == 1:
        rooms(m, 1.91, 4.02, "機器室", "Equipment", ("乗務員室", "Crew only"))
        facilities(m, 18.45, 21.45, False)
    elif n in (3, 7):
        facilities(m, 15.7, 21.45, False)
    elif n == 5:
        rooms(m, -21.45, -17.25, "業務用室", "Staff only")
        rooms(m, 7.75, 12.24, "多目的室", "Multi-purpose", ("業務用室", "Staff only"))
        facilities(m, 15.24, 21.45, True)
        label(m, (-1.274, 3.852, 7.746), (0, -1), .43, .43, "車いす",
              bg=0x205497, size=(64, 64), style="wheel")
        label(m, (2.067, 4.147, -17.246), (0, 1), .665, .296, "AED", "AED", 0xb82d21)
    elif n == 9:
        rooms(m, -21.45, -14.33, "車掌室", "Conductor", ("業務用室", "Staff only"), True)
        facilities(m, 17.75, 21.45, True)
    elif n == 10:
        rooms(m, 18.22, 21.45, "控室", "Attendants", ("サービス準備室", "Galley"), True)
    columns = GRAN if n == 10 else GREEN if n == 9 else ORDINARY
    seats = 0
    for i in range(count):
        row = count-i if n == 10 else i+1
        z = first + pitch*i
        indices = row_columns(n, row)
        row_labels(m, n, columns, indices, row, z)
        for col in indices:
            x = columns[col]
            if n == 10:
                gran_seat(m, x, z, seats)
            else:
                outer = col+1 not in indices or columns[col+1]-x > 1.5
                standard_seat(m, n, x, z, col, outer)
            seats += 1
    assert seats == (27, 98, 83, 98, 57, 98, 83, 98, 55, 18)[n-1]
