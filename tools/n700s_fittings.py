"""Original upholstery, laminates, plates, seat mouldings and fixtures for J13."""
from functools import lru_cache
from math import cos, pi, sin
from random import Random

from PIL import Image, ImageDraw

CREAM, PEARL, SHELL, ALLOY = 0xeeeae0, 0xf6f4ef, 0xd6d2c9, 0xb5b8b5
INK, RUBBER, BLUE, GOLD = 0x253341, 0x403f3f, 0x194c8c, 0xba9148
SIDES = (-1, 1)


def rgb(v):
    return tuple(v.to_bytes(3, 'big'))


def tone(c, k):
    return tuple(min(255, max(0, round(v*k))) for v in c)


def plate(m, p, normal, w, h, title, sub='', bg=INK, ink=PEARL, size=(112, 38),
          group='cabin', layer=3, icon=''):
    """Bilingual printed plate. Surfaces are offset by the caller."""
    key = ('n7-sign', title, sub, bg, ink, size, icon)
    if key not in m.atlas.rects:
        a, b = size
        bitmap = Image.new('RGBA', size, rgb(bg))
        g = ImageDraw.Draw(bitmap)
        if icon == 'stop':
            g.ellipse((2, 2, a-3, b-3), outline='#bf2824', width=4)
            g.rectangle((a*.22, b*.51, a*.75, b*.59), fill=rgb(INK))
            g.line((a*.73, b*.35, a*.71, b*.46), fill=rgb(INK), width=2)
            g.line((a*.18, b*.20, a*.82, b*.80), fill='#bf2824', width=4)
        elif icon == 'wheel':
            g.ellipse((a*.40, b*.10, a*.56, b*.26), fill=rgb(PEARL))
            g.arc((a*.18, b*.36, a*.70, b*.88), 22, 257, fill=rgb(PEARL), width=4)
            g.line([(a*.44,b*.25),(a*.47,b*.55),(a*.68,b*.55),(a*.79,b*.78),(a*.88,b*.73)],
                   fill=rgb(PEARL), width=4)
            g.line((a*.48,b*.385,a*.68,b*.385), fill=rgb(PEARL), width=3)
        elif icon == 'clover':
            for angle in (0, 90, 180, 270):
                leaf = [(a*(.5+x*cos(angle*pi/180)-y*sin(angle*pi/180)),
                         b*(.5+y*cos(angle*pi/180)+x*sin(angle*pi/180)))
                        for x,y in ((.02,.02),(.41,.095),(.36,.34),(.095,.41))]
                g.polygon(leaf, fill=rgb(PEARL))
        else:
            for line,y,fs in ((title,.31 if sub else .49,.49 if sub else .78),(sub,.78,.31)):
                if not line:
                    continue
                n = round(b*fs)
                while n > 6 and m.atlas.font(n).getlength(line) > a-4:
                    n -= 1
                g.text((a*.5,y*b), line, fill=rgb(ink), font=m.atlas.font(n), anchor='mm')
        m.atlas.decal(key, bitmap)
    sx, sz = normal
    m.decal(p, (sz*w,0,-sx*w), (0,h,0), key, None, layer, group)


@lru_cache(maxsize=40)
def surface(style, part):
    """Hand-drawn weave and shading. No photographs are embedded."""
    green = style == 'green'
    w, h = (144, 224) if part in ('seat','table') else (128,128)
    img = Image.new('RGBA', (w,h))
    px = img.load()
    noise = Random(f"J13-{style}-{part}")
    wood = part == 'veneer'
    for y in range(h):
        v = y/(h-1)
        for x in range(w):
            u = x/(w-1)
            shade = 1.
            if wood:
                c = (153,115,88) if green else (211,202,186)
                shade += .026*sin(x*.8+sin(v*2*pi)) + .035*sin(x*2.67+.15*sin(x*.12+v*4*pi))
            elif part in ('rug', 'aisle'):
                c = (77,60,51) if green else (94,87,75)
                shade += .032*(-1)**(x+y)
                if green:
                    shade += .43*(1 if (x%12 in (0,1) and y%16 in (0,1)) or
                                  (x%12 in (6,7) and y%16 in (8,9)) else 0)
                elif part=='aisle':
                    # Herringbone on the centre runner, wall-to-wall plain weave under each bank.
                    shade += .057*(1 if (abs((x%64)-32)+y)%8<4 else -.24)
                else:
                    shade += .043*(1 if (x+y)%5<2 else -.46)
            elif part == 'head':
                c = (252,250,242)
                shade -= .12*(2*u-1)**6 + .04*v + .16*(y>h-5)
                shade += .012*sin(u*34+v*1.8)
                # A faint rolled edge and cloth folds lean towards the centre.
                fold = abs(u-.5)+.12*(1-v)
                shade += .041*sin(fold*38-1.17*v)*v*fold
                shade -= .055*max(0.,1-abs(u-.53+.24*v)*14)*v
            elif part == 'table':
                c = (135,90,64) if green else (27,89,142)
                shade -= .14*(2*u-1)**12 + .08*v
            elif part == 'shell':
                c = (168,145,128) if green else (212,215,211)
                shade -= .23*(2*u-1)**8 + .14*v
            else:
                if green:
                    t = min(1., max(0., (1-v)*1.15)) if part == 'seat' else .12
                    c = (74+86*t,59+53*t,55+29*t)
                    shade += .085*((x+2*y)%7<2)-.09*((x-2*y)%7<2)
                    shade += .065*sin((x+y//8)*pi/4)
                else:
                    c = (28+12*(1-v),110+13*(1-v),177+9*(1-v))
                    # Narrow broken pinstripe and blue flecks on the ordinary moquette.
                    shade += .105*((y+x//14)%8<2)-.13*((y+x//14)%8>5)
                    shade += .12*((y+x//3)%13<2 and x%9<6)
                    shade += .035*(-1)**(x+y)
                shade -= .22*(2*u-1)**6 + .10*(2*v-1)**6
                shade -= .095*(abs(u-.115)<.012 or abs(u-.885)<.012)
            grain = .105 if part in ('seat','base','rug') else .022
            px[x,y] = (*tone(c, shade+noise.uniform(-grain,grain)),255)
    g = ImageDraw.Draw(img)
    if part in ('seat','base','head'):
        for x in (6,w-7):
            for y in range(5,h-5,6):
                g.line((x,y,x,y+3), fill=(*tone(px[x,y][:3],1.15),255))
    if part == 'table':
        # Tray in its stowed position, hook, seat card and elastic magazine net.
        rim, fill = ('#b9a37f','#f0e1c4') if green else ('#a9a396','#e6e0d2')
        g.rounded_rectangle((3,18,140,129),radius=10,outline=rim,width=3,fill=fill)
        g.rounded_rectangle((9,29,134,124),radius=9,outline='#cec3ab' if green else '#d5cfc4')
        g.rounded_rectangle((55,5,89,29),radius=5,fill=rim)
        g.rounded_rectangle((59,10,85,24),radius=5,fill=fill)
        ink = '#797165'
        # The top diagram is a small car / lavatory map, below it a multilingual notice.
        for x in range(17,124,7):
            g.rectangle((x,54,x+6,65),outline='#bab3a3')
        g.rectangle((54,51,84,68),fill=ink)
        for x in (59,67,75):
            g.ellipse((x,57,x+2,61),fill=fill)
        for x in (20,35,93,105):
            g.line((x,49,x+7,49),fill=ink,width=2)
            g.line((x,71,x+7,71),fill=ink)
        g.ellipse((89,43,95,49),outline='#a95447',width=2)
        g.line((91,44,94,48),fill='#a95447')
        for i in range(4):
            y=78+i*9
            g.rectangle((19,y,22,y+4),fill=('#a44b3b','#657b89','#ab9877',ink)[i])
            for j in range(2):
                left=27
                for k in range(8):
                    length=noise.randrange(4,12)
                    g.line((left,y+j*3,left+length,y+j*3),fill=ink)
                    left+=length+2
        for x in (38,56,74,92):
            g.rounded_rectangle((x,115,x+9,122),radius=2,outline=rim,width=2)
        g.rounded_rectangle((6,143,137,212),radius=6,fill='#5d4437' if green else '#235a88')
        if green:
            g.rectangle((57,139,128,201), fill='#cac0ad')
            g.rectangle((62,144,120,156), fill='#877057')
            for i in range(6):
                g.line((64,162+i*4,122-i,162+i*4),fill=ink)
        for x in range(-80,155,12):
            for slope in (-1,1):
                a,b = max(0,9-x),min(64,135-x)
                if b>a:
                    y = 146 if slope==1 else 210
                    g.line((x+a,y+slope*a,x+b,y+slope*b), fill='#392f29' if green else '#b2a88f')
        g.rounded_rectangle((6,142,137,213),radius=4,outline=rim,width=3)
        g.line((8,145,135,145),fill=rim,width=4)
        for x in (6,133):
            g.line((x,97,x,140),fill=rim,width=5)
    return img


def uv(m, style, part):
    return m.atlas.decal(('n7-material',style,part), surface(style,part))


def pad(m, x, z, half, bottom, top, front, back, rake, style, part, sign=1):
    """Contoured shell. The inset front and rear use their own UVs."""
    edge = 0x6f5140 if style == 'green' else 0x2161a0
    if part == 'head':
        edge = 0xd6d3c9
    main = uv(m,style,part)
    rear = uv(m,style,'table') if part=='seat' else main
    def p(u,h,d):
        return (x+u*sign,bottom+(top-bottom)*h,z+sign*(d+rake*h))
    def band(h):
        a=half*(.96 if h==1 else .98)
        return (p(-a,h,front+.041),p(-a+.063,h,front),p(a-.063,h,front),
                p(a,h,front+.041),p(a,h,back-.029),p(a-.047,h,back),
                p(-a+.047,h,back),p(-a,h,back-.029))
    lo,hi = band(0),band(1)
    for j in range(8):
        k=(j+1)%8
        if j in (1,5):
            # Preserve the sign of the rear-facing table artwork.
            m.quad(lo[k],lo[j],hi[j],hi[k],main if j==1 else rear)
        else:
            m.quad(lo[k],lo[j],hi[j],hi[k],edge)
    m.quad(hi[1],hi[6],hi[5],hi[2],edge)
    for a,b,c,d in ((0,7,6,1),(2,5,4,3)):
        m.quad(hi[a],hi[b],hi[c],hi[d],edge)


def work_partition(m,x,z):
    # The middle B seat carries an equipment tray with two cup wells.
    m.box(x-.377,2.54,z-.375,x+.377,3.012,z+.393,0x21588b)
    m.box(x-.376,3.008,z-.394,x+.376,3.101,z+.40,0xe1e2dd)
    m.box(x-.354,3.099,z-.373,x+.354,3.115,z+.377,0xbfc3c2)
    for sx in SIDES:
        a=x+sx*.193
        m.rod((a,3.116,z-.221),(a,3.123,z-.221),.116,0x7c8587,sides=12)
        m.rod((a,3.123,z-.221),(a,3.129,z-.221),.091,0x3b4144,sides=12)
        m.box(a-.14,3.115,z+.023,a+.14,3.124,z+.313,0x969fa3)
    pad(m,x,z,.394,3.08,4.11,.23,.44,.146,'standard','seat')
    points = [(-.305,3.119),(.383,3.119),(.439,4.014),(.379,4.085),(.044,4.042),
              (-.165,3.963),(-.258,3.829),(-.305,3.56)]
    for j,(d,h) in enumerate(points):
        nd,nh = points[(j+1)%len(points)]
        m.rod((x,h,z+d),(x,nh,z+nd),.017,0xd8dcd9,sides=6)
        m.quad((x,3.588,z+.106),(x,h,z+d),(x,nh,z+nd),(x,3.588,z+.106),0xbccad0,1)
    plate(m, (x,3.05,z-.398),(0,-1),.59,.081,'S Work P',bg=0x33658b,size=(112,23))
