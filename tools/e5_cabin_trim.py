"""Original E5 luggage fittings and repeating interior finishes. Model axes match e5_interior."""
from math import sin, cos, pi
from random import Random
from PIL import Image, ImageDraw


def finish(m, kind):
    key = ("e5-interior-finish",kind)
    old = m.atlas.rects.get(key)
    if old is not None:
        return old
    rng = Random(514)
    colors = {"ash":(223,196,156), "maple":(181,137,93), "walnut":(119,74,48),
              "ordinary":(111,87,65), "green":(113,70,48), "gran":(132,41,39)}
    if kind=="hooks":
        img=Image.new("RGBA",(64,64),"#ece6db")
        d=ImageDraw.Draw(img)
        d.rounded_rectangle((16,1,46,62),10,"#8f897e")
        d.rounded_rectangle((19,3,44,59),9,"#faf6eb")
        d.rounded_rectangle((22,6,41,51),7,"#d5ccbb")
        d.line((26,12,26,47),"#fdf8ed",3)
        d.rounded_rectangle((21,46,42,54),4,"#9a9284")
        d.rounded_rectangle((21,44,42,50),3,"#f4ead9")
    elif kind=="return":
        img=Image.new("RGBA",(96,24),"#c2b9a9")
        d=ImageDraw.Draw(img)
        for y in range(2,21,4):
            d.line((0,y,95,y),"#79756c",2)
            d.line((0,y+2,95,y+2),"#ebe6d8")
        d.line((0,0,0,23),"#726a63",1)
    else:
        rgb=colors[kind]
        w,h=96,128
        img=Image.new("RGB",(w,h))
        wood=kind in ("ash","maple","walnut")
        pixels=[]
        for y in range(h):
            for x in range(w):
                if wood:
                    t=x+.86*sin(.037*y+.083*x)+.42*sin(.09*y-.24*x)
                    tone=4.1*sin(t*.49)+3.2*sin(t*2.08)+2.1*sin(2.84*t+.014*y)+rng.uniform(-3,3)
                else:
                    band = (x//12)%2
                    tone=(band*9-4 if kind!="gran" else 1.5*sin(.26*x)) + rng.uniform(-9,9)
                    if rng.random()<.055:
                        tone+=rng.choice((-17,26))
                    tone-=23*(abs(2*x/(w-1)-1)**6)
                pixels.append(tuple(round(c+tone) for c in rgb))
        img.putdata(pixels)
    return m.atlas.decal(key,img)


def saloon_trim(m,n,first,last,aisle,pitch,count):
    from e5_vestibule import tile
    # Repeat one panel per seat bay. Keep the yarn and the grain in the
    # existing car atlas instead of tessellating carpet or adding draw calls.
    carpet=finish(m,"gran" if n==10 else "green" if n==9 else "ordinary")
    timber=finish(m,"walnut" if n==10 else "maple" if n==9 else "ash")
    for row in range(count):
        a=first+(last-first)*row/count
        b=first+(last-first)*(row+1)/count
        m.quad((aisle-.532,2.018,b),(aisle+.532,2.018,b),
               (aisle+.532,2.018,a),(aisle-.532,2.018,a),carpet)
        for s in (-1,1):
            for bottom,top in ((2.077,3.396),(4.385,4.81)):
                m.quad((s*2.857,bottom,a),(s*2.857,bottom,b),(s*2.857,top,b),(s*2.857,top,a),tile(m,"paint"))
            m.quad((s*2.838,3.334,a),(s*2.838,3.334,b),(s*2.838,3.376,b),(s*2.838,3.376,a),0xb2a895)
            # Bottom of shelf, fine return grille, and overhead seat-bay joint.
            m.quad((s*1.92,4.905,a),(s*2.83,4.905,a),
                   (s*2.83,4.905,b),(s*1.92,4.905,b),timber)
            if n!=10:
                m.quad((s*2.81,4.75,a),(s*2.81,4.75,b),(s*2.67,4.903,b),(s*2.67,4.903,a),
                       finish(m,"return"))
                if row:
                    z=first+1.13+(row-.5)*pitch
                    for delta in (-.141,.141):
                        left,right=z+delta-.047,z+delta+.047
                        m.quad((s*2.853,4.46,left),(s*2.853,4.46,right),
                               (s*2.853,4.69,right),(s*2.853,4.69,left),finish(m,"hooks"))
        if row and n!=10:
            m.quad((-1.21,5.798,a),(1.21,5.798,a),(1.21,5.798,a+.011),(-1.21,5.798,a+.011),0xccc7bc)


def luggage(m,z,reach=.63,side=1):
    from e5_interior import SILVER, INOX, GRAPHITE, label
    wood=finish(m,"ash" if side==1 else "maple")
    # The window is behind the rack. The bars across the back stop short
    # of the inner wall. A black anti-slip tray rests low on the floor.
    front,back=1.027*side,2.757*side
    zi,zo=z-reach+.058,z+reach-.058
    m.box(front,2.02,z-reach,back,2.103,z+reach,0x524535)
    m.box(front,2.103,zi,back,2.121,zo,0x282423)
    m.box(front,2.05,z-reach,side*.997,2.117,z+reach,SILVER)
    for dz in (-1,1):
        p=z+dz*reach
        m.box(front,2.02,p,back,4.094,p-dz*.048,0xc4aa88)
        for face in (-1,1):
            u=p+face*.004 if face==dz else p-dz*.052
            m.quad((front,2.12,u),(back,2.12,u),(back,4.10,u),(front,4.10,u),wood)
        # Rounded upper corner of the wood screen and its brushed metal edging.
        profile=[(1.027,2.10),(1.027,4.088)]
        for step in range(1,6):
            t=step*pi/10
            profile.append((1.35-.323*cos(t),4.088+.323*sin(t)))
        profile.append((2.756,4.411))
        for (x0,y0),(x1,y1) in zip(profile,profile[1:]):
            a,b=(x0*side,y0,p-dz*.023),(x1*side,y1,p-dz*.023)
            m.rod(a,b,.026,SILVER,3,"cabin",6)
            if y0>=4.088:
                for u in (p,p-dz*.048):
                    m.quad((x0*side,4.088,u),(x1*side,4.088,u),(x1*side,y1,u),(x0*side,y0,u),0xd7bc94)
        for y in (2.64,3.17,3.69,4.173):
            m.rod((1.06*side,y,p-dz*.071),(2.71*side,y,p-dz*.071),.017,INOX,3,"cabin",6)
    for h in (2.47,2.882,3.53,3.815,4.176):
        m.rod((side*2.681,h,zi),(side*2.681,h,zo),.024,INOX,3,"cabin",6)
    for i in range(9):
        x=side*(1.092+i*.198)
        m.rod((x,3.189,zi),(x,3.189,zo),.028,SILVER if i in (0,8) else INOX,3,"cabin",6)
    for s in (-1,1):
        m.rod((side*1.082,3.181,z+s*(reach-.092)),(side*2.682,3.181,z+s*(reach-.092)),.026,SILVER,3,"cabin",6)
    # The securing straps loop over the upper crossbar and hang in front
    # of the rack. One continuous strip per side of each flexible loop.
    m.rod((side*1.635,4.255,zi),(side*1.635,4.255,zo),.029,SILVER,3,"cabin",8)
    for dz in (-.184,.184):
        loop=((1.644,4.289),(1.596,4.271),(1.577,3.923),(1.524,3.39),(1.534,3.331),
              (1.593,3.303),(1.649,3.332),(1.68,3.48),(1.668,4.26),(1.644,4.289))
        for (a,b),(c,d) in zip(loop,loop[1:]):
            m.quad((side*a,b,z+dz-.037),(side*a,b,z+dz+.037),
                   (side*c,d,z+dz+.037),(side*c,d,z+dz-.037),0x242325)
        m.box(side*1.55,3.91,z+dz-.045,side*1.61,3.95,z+dz+.045,0x998259)
    if side>0:
        # The backs face the two seats in row 2. Tables remain stowed.
        for x in (1.457,2.314):
            u=z+reach
            m.box(x-.35,3.066,u,x+.35,3.944,u+.055,0xe1c9a8)
            m.quad((x-.34,3.11,u+.058),(x+.34,3.11,u+.058),
                   (x+.34,3.92,u+.058),(x-.34,3.92,u+.058),wood)
            m.rod((x-.36,3.062,u+.056),(x+.36,3.062,u+.056),.029,SILVER,3,"cabin",6)
            label(m,(x,3.275,u+.061),(0,1),.497,.155,"テーブル","Table",0x555346,size=(80,28))
            m.box(x-.05,2.676,u,x+.05,2.863,u+.062,0x393433)
            m.box(x-.027,2.71,u+.061,x+.027,2.786,u+.064,GRAPHITE)
    m.box(front,3.058,zi,side*1.092,3.176,zo,GRAPHITE)
    label(m,(side*1.022,3.114,z),(-side,0),.594,.105,"荷物置場","Baggage",0x464848,size=(118,29))
