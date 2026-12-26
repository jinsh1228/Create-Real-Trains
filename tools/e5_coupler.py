"""E5 retractable nose gear. Dimensions are visual estimates in CRT model units.

The mechanical jaw and the upper electrical contact hood travel together.
Origin at the middle of the mechanical face, +z into the car.
"""
from math import cos, sin, tau


def coupler(m):
    body, movable = "shell", "coupler"
    coal, cavity, base = 0x282c30, 0x141719, 0x404445
    plate, edge, bright = 0x838786, 0xadb6b4, 0xd2d5cd
    bronze, iron = 0x9b8a65, 0x535956

    def point(x, y, z):
        return (x, y+1.795, z-24.21)

    def rod(start, end, r, rgb, group=movable, n=8):
        m.rod(point(*start), point(*end), r, rgb, 0, group, n)

    def solid(x1, y1, z1, x2, y2, z2, rgb, group=movable):
        m.box(*point(x1,y1,z1), *point(x2,y2,z2), rgb, 0, group)

    def ring(x, y, z, r, count=12):
        return [point(x+r*cos(i*tau/count), y+r*sin(i*tau/count), z) for i in range(count)]

    def join(a, b, rgb):
        for i in range(len(a)):
            m.quad(a[i-1], a[i], b[i], b[i-1], rgb, 0, movable)

    # Recessed shock absorber, saddle and lower guide rails.
    for r, z, end, color in ((.405,.78,.676,coal),(.368,.68,.637,iron),(.31,.638,.565,cavity)):
        rod((0,0,z), (0,0,end), r, color, body, 16)
    solid(-.58,-.421,.55,.58,-.351,.838,coal,body)
    for s in (-1,1):
        solid(s*.336,-.355,.405,s*.452,-.292,.89,iron,body)
        solid(s*.342,-.295,.407,s*.405,-.277,.89,plate,body)
        solid(s*.511,-.316,.681,s*.466,.33,.811,base,body)
        for h in (-.255,.276):
            rod((s*.487,h,.677),(s*.487,h,.659),.031,plate,body,6)

    # Long shank stays seated while the head pivots and meets the other train.
    rod((0,0,2.018),(0,0,.315),.189,iron,n=12)
    rod((0,0,.47),(0,0,.303),.235,coal,n=12)
    solid(-.317,-.184,.022,.317,.165,.401,base)
    solid(-.338,-.161,.076,.338,.145,.242,iron)
    solid(-.323,-.188,.004,.323,.174,.066,plate)
    # Chamfered lower corners of the forged face.
    outline = [(-.324,.166),(-.263,.208),(.266,.208),(.324,.164),
               (.324,-.121),(.267,-.198),(-.276,-.198),(-.324,-.135)]
    join([point(x,y,.041) for x,y in outline],[point(x*.978,y*.963,0) for x,y in outline],edge)
    for i,(x,y) in enumerate(outline):
        a,b = outline[i-1]
        c = point(0,0,0)
        m.quad(point(a*.978,b*.963,0),point(x*.978,y*.963,0),c,c,0xbac1ba,0,movable)

    # Mating cone and opposite female opening. The face projects 0.12 unit.
    liner = ring(-.137,-.003,-.004,.128)
    aperture = ring(-.137,-.003,-.006,.097)
    join(liner, aperture, iron)
    rod((-.137,-.003,-.005),(-.137,-.003,-.007),.097,cavity,n=12)
    solid(-.222,-.038,-.007,-.169,.036,-.008,base)
    join(ring(.137,-.003,-.003,.134), ring(.137,-.003,-.069,.108),edge)
    join(ring(.137,-.003,-.069,.108), ring(.137,-.003,-.123,.051),bright)
    rod((.137,-.003,-.121),(.137,-.003,-.124),.051,edge,n=12)
    rod((.137,-.003,-.124),(.137,-.003,-.126),.024,cavity)
    rod((.044,-.003,-.066),(.23,-.003,-.066),.032,coal)
    for s in (-1,1):
        for yy in (-.118,.116):
            rod((s*.267,yy,.004),(s*.267,yy,-.008),.021,iron,n=6)
        solid(s*.252,.159,.097,s*.307,.295,.352,coal)
        rod((s*.36,-.072,.204),(s*.393,-.072,.204),.034,bronze,n=6)
    # Stacked centering key, lower pneumatic line and protected inlet.
    solid(-.128,-.235,.289,.128,-.177,.058,iron)
    rod((0,-.184,.168),(0,-.184,-.015),.071,plate)
    rod((0,-.184,-.015),(0,-.184,-.02),.052,bronze)
    rod((0,-.184,-.02),(0,-.184,-.024),.034,cavity)
    # Electrical coupler above the mechanical jaw. Pale shutter, articulated
    # side links, upright lugs and cross shaft, as seen in the platform close-up.
    solid(-.402,.229,.355,.402,.279,.042,coal)
    solid(-.374,.273,.39,.374,.526,.051,iron)
    solid(-.368,.299,.05,.368,.495,.033,coal)
    solid(-.311,.318,.032,.311,.484,.009,bright)
    rod((-.31,.468,.024),(.31,.468,.024),.022,0xe6e4d8)
    rod((-.322,.319,.02),(.322,.319,.02),.014,plate)
    rod((-.421,.274,.05),(.421,.274,.05),.027,edge)
    for x in (-.262,-.12,0,.12,.262):
        solid(x-.024,.523,.103,x+.024,.556,.188,base)
        rod((x,.558,.145),(x,.572,.145),.023,plate,n=6)
    for s in (-1,1):
        solid(s*.379,.322,.368,s*.412,.469,.152,base)
        solid(s*.325,.278,.102,s*.36,.506,.009,plate)
        rod((s*.342,.483,.023),(s*.342,.313,.01),.02,iron)
        rod((s*.342,.481,.012),(s*.342,.481,-.008),.032,bronze,n=6)
        rod((s*.405,.394,.077),(s*.405,.394,-.053),.014,edge)
        rod((s*.213,.329,.368),(s*.111,.214,.621),.029,coal)
