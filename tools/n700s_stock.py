"""Rebuild the sixteen J13 cars and shared atlas with python tools/n700s_stock.py.

Reference views and the distinction between published and fitted dimensions
are in docs/n700s-exterior.md. The atlas contains only locally drawn artwork.
"""
from functools import lru_cache
from pathlib import Path
import math

from PIL import Image, ImageDraw

from e5_mesh import Mesh, Palette
from n700s_front import WHITE, BLUE, START, LOW, SEAL, LIP, loft, section, front, profile, lower_section, blend

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/create_real_trains"
END = 21.80
INSIDE, STEEL, SATIN = 0xE7E6E0, 0x8C99A4, 0xB4C0CC
# A seat is on the sea side. Reverse the entire sixteenth car in the consist.
# First window, centre spacing, rows, side door centres (in ascending local Z).
ORDINARY = (-17.10, 1.80, 20, (-19.76,19.76))
LAVATORY = (-17.10, 1.80, 18, (-19.76,16.06))
LAYOUT = {
    1: (-7.15,1.775,13,(-9.67,16.06)),
    2: ORDINARY,
    3: (-15.30,1.80,17,(-17.92,16.06)),
    4: ORDINARY,
    5: LAVATORY,
    6: ORDINARY,
    7: (-17.10,1.80,15,(-19.76,10.66)),
    8: (-15.90,2.00,17,(19.76,)),
    9: (-17.85,2.00,16,(15.03,)),
    10: (-16.90,2.00,17,(-19.76,)),
    11: (-13.76,1.80,13,(-16.59,14.08)),
    12: ORDINARY,
    13: LAVATORY,
    14: ORDINARY,
    15: (-15.30,1.80,16,(-17.92,14.26)),
    16: (-7.15,1.73,15,(-9.67,19.76)),
}
NUMBERS = ("743-13","747-13","746-513","745-13","745-313","746-13","747-413","735-13",
           "736-13","737-13","746-713","745-613","745-513","746-213","747-513","744-13")


def panel(m,side,x,z0,z1,y0,y1,paint,layer=7,group="shell"):
    a,b = (z0,z1) if side>0 else (z1,z0)
    x *= side
    m.quad((x,y0,a),(x,y1,a),(x,y1,b),(x,y0,b),paint,layer,group)


def skin(m,side,z0,z1,y0,y1,x=3,inner=2.86,group="shell"):
    if z1-z0<.0005 or y1-y0<.0005:
        return
    panel(m,side,x,z0,z1,y0,y1,WHITE,7,group)
    colour=0xD6D7D4 if group.startswith("door_") else INSIDE
    panel(m,side,inner,z1,z0,y0,y1,colour,3,group)
    if y0>=3.60 or y1<=2.05:
        return
    # The fine line under the main blue band is interrupted at the front.
    # Bind the stripes to each moving leaf and clip at the pressure seals.
    def ribbon(points):
        for (za,up,low),(zb,up2,low2) in zip(points,points[1:]):
            u,v=max(z0,za),min(z1,zb)
            if v-u<.001:
                continue
            def pt(z):
                t=(z-za)/(zb-za)
                return [(x+.005,up+(up2-up)*t,z),(x+.005,low+(low2-low)*t,z)]
            loft(m,pt(u),pt(v),side,BLUE,7,group if group!="shell" else "band")
    if m.cab:
        ribbon([(START,3.764,3.559),(-10.59,3.60,3.60)])
        ribbon([(START,3.525,3.38),(-11.75,3.53,3.299),(-11.49,3.53,3.212),(-11.43,3.53,3.161),(END,3.53,3.161)])
        ribbon([(-10.937,3.016,3.016),(-10.52,3.016,2.861),(END,3.016,2.861)])
    else:
        ribbon([(-END,3.53,3.161),(END,3.53,3.161)])
        ribbon([(-END,3.016,2.861),(END,3.016,2.861)])


def window(m, side, z, width=.93, bottom=3.66, height=.98, group="shell"):
    door=group.startswith("door_")
    x,inner=(2.989,2.888) if door else (3.,2.86)
    a,b,top=z-width/2,z+width/2,bottom+height
    skin(m,side,a,b,2.,bottom,x,inner,group)
    skin(m,side,a,b,top,5.32,x,inner,group)
    # Four radiused reveals, an internal shadow rebate and an open glass panel.
    radius=min(width*.37,.269)
    def ring(plane, inset):
        points=[]
        for cy,cz,corner in ((bottom+radius,a+radius,2),(bottom+radius,b-radius,3),
                             (top-radius,b-radius,0),(top-radius,a+radius,1)):
            for i in range(4):
                angle=(corner+i/3)*math.pi/2
                points.append((side*plane,cy+(radius-inset)*math.sin(angle),cz+(radius-inset)*math.cos(angle)))
        return points
    border=ring(x,0)
    bevel=ring(x-.013,.032)
    gasket=ring(x-.021,.058)
    reveal=ring(inner,.053)
    liner=ring(inner,0)
    for i,p in enumerate(border):
        j=(i+1)%16
        if j%4:
            corner=(side*x,bottom if i<8 else top,a if i<4 or i>=12 else b)
            m.quad(p,border[j],corner,corner,WHITE,7,group)
            inner_corner=(side*inner,*corner[1:])
            m.quad(liner[j],liner[i],inner_corner,inner_corner,INSIDE,3,group)
        for u,v,paint,layer in ((border,bevel,0xA8AFB4,0),(bevel,gasket,SEAL,0),
                                (gasket,reveal,0xA9A8A4,3),(reveal,liner,INSIDE,3)):
            m.quad(u[i],u[j],v[j],v[i],paint,layer,group)
    for i in range(7):
        m.quad(gasket[i],gasket[i+1],gasket[-i-2],gasket[-i-1],SEAL,1,group)


@lru_cache(None)
def lettering(text,height,ink="#1b2936",bg=None,pad=3):
    font=Palette.font(height)
    x,y,right,bottom=font.getbbox(text)
    im=Image.new("RGBA",(right-x+2*pad,bottom-y+2*pad),bg)
    ImageDraw.Draw(im).text((pad-x,pad-y),text,font=font,fill=ink)
    return im


def decal(m,side,z,y,w,h,name,art,group="shell",x=3.014,inside=False):
    m.decal((side*x,y,z),(0,0,side*(w if inside else -w)),(0,h,0),
            "J13/"+str(name),art,3 if inside else 5,group)


@lru_cache(None)
def symbol(name):
    im=Image.new("RGBA",(88,88))
    d=ImageDraw.Draw(im)
    if name=="no-smoking":
        d.ellipse((2,2,86,86),"#fafafa","#dc2933",8)
        d.rectangle((17,49,60,56),"#2b3236")
        d.rectangle((63,49,69,56),"#ca7139")
        d.line(((61,43),(57,36),(64,30),(59,24)),"#2b3236",3)
        d.line(((14,14),(74,74)),"#db2531",8)
    elif name=="access":
        d.rounded_rectangle((1,1,86,86),8,"#114987")
        d.ellipse((27,6,44,23),"white")
        d.arc((11,31,59,79),12,272,"white",7)
        d.line(((35,24),(41,51),(61,51),(71,72),(78,69)),"white",6)
        d.line(((36,35),(56,35)),"white",5)
    elif name=="green":
        for x in (24,64):
            for y in (20,53):
                d.rounded_rectangle((x-18,y-15,x+18,y+15),8,"#4bbb45")
        d.polygon([(18,7),(44,22),(72,7),(56,36),(72,65),(44,51),(18,65),(32,36)],"#4bbb45")
        d.line(((15,8),(73,65)),"#f6f7f3",3)
        d.line(((15,65),(73,8)),"#f6f7f3",3)
        d.text((44,77),"GREEN CAR",font=Palette.font(13),anchor="mm",fill="#257836")
    elif name=="caution":
        d.rounded_rectangle((0,0,87,87),6,"#ffd654","#314050",3)
        d.polygon([(44,6),(81,74),(7,74)],"#31363a")
        d.polygon([(44,20),(69,66),(19,66)],"#ffd654")
        d.rectangle((40,32,48,50),"#20242b")
        d.ellipse((40,54,48,62),"#20242b")
    else:
        d.rounded_rectangle((1,1,86,86),9,"#172e65",outline="#506280",width=2)
        d.text((44,40),str(name),font=Palette.font(58),fill="white",anchor="mm")
    return im


@lru_cache(None)
def supreme():
    # Draw the two separate lobes of the long S at varying stroke widths.
    # The metallic change in value continues through both words.
    im=Image.new("RGBA",(382,164))
    mask=Image.new("L",im.size)
    d=ImageDraw.Draw(mask)
    def italics(word,box):
        x,y,w,h=box
        src=lettering(word,78).getchannel("A").resize((w,h),Image.Resampling.LANCZOS)
        slanted=src.transform((w+round(h*.4),h),Image.Transform.AFFINE,
                              (1,.40,-.40*h,0,1,0),Image.Resampling.BICUBIC)
        mask.paste(slanted,(x,y),slanted)
    italics("N700",(7,20,182,55))
    italics("upreme",(227,85,132,31))
    path=[((187,86),(132,86),(31,100),(53,129),1.8,6.0),
          ((53,129),(74,158),(147,167),(190,118),6.0,15.2),
          ((190,118),(238,57),(285,13),(333,12),15.2,6.2),
          ((333,12),(361,12),(344,27),(327,42),6.2,3.5)]
    for p,q,r,s,a,b in path:
        for i in range(151):
            t=i/150
            x,y=(p[k]*(1-t)**3+3*q[k]*(1-t)**2*t+3*r[k]*(1-t)*t*t+s[k]*t**3 for k in range(2))
            radius=(a+(b-a)*t)/2
            d.ellipse((x-radius,y-radius,x+radius,y+radius),fill=255)
    from PIL import ImageChops
    shadow=Image.new("RGBA",im.size,"#3b3832")
    shadow.putalpha(ImageChops.offset(mask,2,2))
    gold=Image.new("RGBA",im.size)
    drawer=ImageDraw.Draw(gold)
    stops=[(0,(131,100,43)),(41,(247,220,141)),(63,(170,121,32)),
           (80,(246,230,164)),(122,(164,120,45)),(164,(255,222,144))]
    for (a,c),(b,e) in zip(stops,stops[1:]):
        for y in range(a,b):
            drawer.line((0,y,381,y),tuple(round(v+(w-v)*(y-a)/(b-a)) for v,w in zip(c,e)))
    gold.putalpha(mask)
    return Image.alpha_composite(shadow,gold)


def side_lamps(m,side,z,half,ident):
    # Two separate switched batches share their controller with the door leaf.
    # The exterior lens remains visible when the unlocking light is unpowered.
    m.box(side*2.847,5.205,z-.28,side*2.91,5.313,z+.28,0x525863,3,"shell")
    for i in range(7):
        p=z-.225+.065*i
        panel(m,side,2.842,p+.057,p,5.23,5.288,0x622924,3,"shell")
        panel(m,side,2.836,p+.057,p,5.23,5.288,0xFF4123,6,f"doorlight_{ident}")
    pos=z-half-.117
    m.box(side*2.982,4.956,pos-.085,side*3.022,5.264,pos+.085,0x40505F,0,"shell")
    m.box(side*3.016,4.97,pos-.073,side*3.039,5.248,pos+.073,SATIN,0,"shell")
    for j in range(8):
        for depth,paint,layer,label in ((.058,0x742932,0,"shell"),(.062,0xFF241D,6,f"locklight_{ident}")):
            def lens(k,s):
                t=math.pi*k/8
                return (side*(3.039+depth*math.sin(t)),5.11+s*(.087+.019*math.sin(t)),pos+.059*math.cos(t))
            m.quad(lens(j,-1),lens(j,1),lens(j+1,1),lens(j+1,-1),paint,layer,label)
    for y in (4.993,5.226):
        m.rod((side*3.029,y,pos),(side*3.051,y,pos),.013,LIP,0,"shell",6)


def door(m,n,side,z,half,ident):
    crew=ident>=8
    group=f"door_{ident}_{'a' if z<0 else 'b'}"
    for s in (-1,1):
        edge=z+half*s
        m.box(side*2.861,2,edge,side*3,5.32,edge-s*.016,LIP,0,"shell")
        m.box(side*2.89,2.02,edge-s*.016,side*2.99,5.302,edge-s*.027,SATIN,0,group)
    m.box(side*2.83,1.976,z-half,side*3.014,2.015,z+half,STEEL,0,"shell")
    m.box(side*2.855,5.296,z-half,side*3,5.32,z+half,LIP,0,"shell")
    width=.564 if crew else .542
    window(m,side,z,width,3.822 if crew else 4.048,1.095 if crew else .949,group)
    for s in (-1,1):
        a,b=sorted((z+s*width/2,z+s*(half-.027)))
        skin(m,side,a,b,2.,5.32,2.989,2.888,group)
    # The continuous outer rubber line crosses the two paint bands.
    for s in (-1,1):
        jamb=z+s*half
        panel(m,side,3.009,jamb-.012,jamb+.012,2.,5.32,0x536371,0,"shell")
    for top in (2.01,5.304):
        panel(m,side,3.009,z-half,z+half,top-.012,top+.012,0x536371,0,"shell")
    if crew:
        for inner in (False,True):
            decal(m,side,z,3.747,.509,.111,"crew",lettering("乗務員室",26),group,
                  2.877 if inner else 3.004,inner)
        decal(m,side,z,5.028,.365,.171,"set",lettering("J13",26),group,3.003)
        m.box(side*2.982,3.067,z-.402,side*3.034,3.398,z-.343,STEEL,0,group)
        m.box(side*2.858,3.015,z-.423,side*2.892,3.14,z-.197,SEAL,3,group)
        return
    side_lamps(m,side,z,half,ident)
    panel(m,side,2.878,z+half-.03,z-half+.03,2.03,2.191,0xA3A6A6,3,group)
    m.box(side*2.743,2.014,z-half,side*2.85,2.023,z+half,0xE5BE44,3,"shell")
    for s in (-1,1):
        m.box(side*2.858,2.89,z+s*(half+.128),side*2.756,4.29,z+s*(half+.087),SATIN,3,"shell")
    decal(m,side,z,3.767,.147,.147,"caution",symbol("caution"),group,3.006)
    decal(m,side,z,3.395,.757,.188,"notice",lettering("ドアにご注意",22,"#252a2d","#fed04e"),
          group,2.879,True)
    center=z+math.copysign(half+.404,-z)
    decal(m,side,center,4.761,.542,.542,n,symbol(n))
    decal(m,side,center,4.286,.25,.25,"smoke",symbol("no-smoking"))
    if n in (8,9,10,11):
        name="access" if n==11 else "green"
        decal(m,side,center,3.842,.455,.436,name,symbol(name))
    # Full colour destination matrix with an aluminium bezel and rubber reveal.
    display=z+math.copysign(half+1.736,-z)
    m.box(side*2.984,4.733,display-.796,side*3.017,5.193,display+.796,STEEL,0,"shell")
    m.box(side*3.016,4.75,display-.779,side*3.034,5.176,display+.779,SEAL,0,"shell")
    m.screen((side*3.037,4.963,display),(0,0,-side*1.49),(0,.388,0),10)



def sidewalls(m,n,side):
    first,pitch,count,doors=LAYOUT[n]
    start=START if m.cab else -END
    base=section(START)
    def roof_at(z):
        rise=blend((z-START)/5.12) if m.cab else 1
        return [(x,y+.316*rise*max(0,y-5.32)/.512,z) for x,y,_ in base]
    cuts=[start,-11.55,-10.91,-10.27,-9.63,-8.99,-8.35,-7.71,-7.06,END] if m.cab else [start,END]
    for a,b in zip(cuts,cuts[1:]):
        first_section,last_section=roof_at(a),roof_at(b)
        for i in range(23):
            loft(m,first_section[i:i+2],last_section[i:i+2],side,WHITE,7,"roof")
    end=roof_at(END)[:24]+lower_section(3.,1.514,.380,END)
    holes=[(first+i*pitch,.465,None,3.66,.98) for i in range(count)]
    for i,z in enumerate(doors):
        holes.append((z,.96 if n==11 else .72,i+(4 if side>0 else 0),0,0))
    if m.cab:
        holes.append((-11.50,.55,8 if side<0 else 9,0,0))
    if n==11 and side>0:
        holes.append((10.88,.465,None,3.66,.98))
    if n==7 and side>0:
        holes.append((13.02,.369,None,4.165,.707))
        holes.append((15.97,.255,None,4.004,.943))
    if n==8:
        holes.append((-20.13,.34,None,3.61,1.12))
    if n==10 and side>0:
        holes.append((19.74,.337,None,4.083,.74))
    cursor=start
    for z,half,ident,y,h in sorted(holes):
        assert cursor<=z-half+.001, (n,cursor,z)
        skin(m,side,cursor,z-half,2.,5.32)
        if ident is None:
            window(m,side,z,half*2,y,h)
        else:
            door(m,n,side,z,half,ident)
        cursor=z+half
    skin(m,side,cursor,END,2.,5.32)
    # Both sides of odd cars carry gold script on the blank lavatory bay.
    if n%2:
        decal(m,side,18.98,4.425,3.283,1.528,"script",supreme())
    if n==7 and side>0:
        for off in (-.514,.514):
            panel(m,side,3.014,15.97+off-.013,15.97+off+.013,2.,5.255,0x4B5360,0)
        panel(m,side,3.012,15.456,16.484,5.253,5.281,0x4B5360,0)
        panel(m,side,3.012,15.456,16.484,2.003,2.065,0x4B5360,0)
        panel(m,side,3.013,15.313,16.627,5.328,5.368,STEEL,0)
        # Staff-only door glazing and the small two-line boarding notice on J-series car 7.
        for word,y,width,height in (("業務用",4.669,.289,.094),("Private",4.58,.235,.077),
                                    ("このドアからは",4.502,.275,.047),("ご乗車になれません。",4.454,.335,.047),
                                    ("J13",4.151,.222,.103)):
            decal(m,side,15.97,y,width,height,"staff-"+word,lettering(word,22,"#cddfea"),x=2.987)
    code=NUMBERS[n-1]
    decal(m,side,4.90,1.788,1.212,.154,code,lettering(code,34,"#203454"))
    decal(m,side,3.932,1.80,.426,.157,"operator",lettering("JR",34,"#ef791b"))
    decal(m,side,20.892,1.747,.515,.19,"set-mark",lettering("J13",24))
    for z in ((END,) if m.cab else (-END,END)):
        for a,b in zip(end,end[1:]):
            x1,y1,_=a
            x2,y2,_=b
            def inner(x,y):
                # Close the entire end plate around the passage, including
                # the narrow vertical corners and underframe. The open area
                # matches the sliding partition and is inside the bellows.
                t=min(1,max(0,(y-1.514)/(5.32-1.514)))
                return x*.762/3,2.005+3.315*t,z
            m.quad((side*x1,y1,z),(side*x2,y2,z),inner(side*x2,y2),inner(side*x1,y1),0x48505A,0,"end")
        panel(m,side,3.002,z-math.copysign(.045,z),z,1.514,5.32,0xACB4BE,0,"end")


@lru_cache(None)
def hatch(kind):
    im=Image.new("RGBA",(154,72))
    d=ImageDraw.Draw(im)
    d.rounded_rectangle((1,1,152,70),4,outline="#818a93",width=2)
    d.line(((4,68),(148,68)),"#ffffff",1)
    for x in (7,76,146):
        for y in (6,65):
            d.ellipse((x-2,y-1,x+1,y+1),"#73808c")
    if kind=="vent":
        d.rectangle((15,10,138,61),"#8b959f")
        for y in range(12,59,6):
            d.rectangle((17,y,136,y+3),"#374251")
            d.line(((17,y+3),(136,y+3)),"#e8ebed")
        for x in (46,77,108):
            d.rectangle((x,10,x+2,61),"#bac1cb")
    elif kind=="tap":
        for x in (53,94):
            d.ellipse((x-15,18,x+15,48),"#e4e7ed","#687581",2)
            d.rectangle((x-4,27,x+4,39),"#44515d")
        d.rectangle((59,53,88,58),"#354658")
    elif kind=="cover":
        for x in (24,118):
            d.rounded_rectangle((x,18,x+12,22),2,"#6f7c88")
    elif kind=="bogie":
        for x in (22,116):
            d.rounded_rectangle((x,34,x+17,39),2,"#5b6877")
        for x in (9,127):
            d.rectangle((x,7,x+15,10),"#616975")
    return im


# Approximate centre locations of the service vents by equipment type.
VENTS = {1:(-6.8,8.4), 2:(-9.9,1.42,7.24), 3:(-6.91,.88), 4:(-.59,7.24),
         5:(-7.24,-3.34), 6:(-6.91,.88), 7:(-9.9,1.42,7.24), 8:(-7.24,-3.34),
         9:(-.88,6.91), 10:(-7.24,-1.42,9.9), 11:(-.88,6.91), 12:(3.34,7.24),
         13:(-7.24,.59), 14:(-.88,6.91), 15:(-7.24,-1.42,9.9),16:(-6.8,8.4)}


def skirts(m,n,side):
    start=START if m.cab else -END
    panel(m,side,3.,start,END,1.514,2.,WHITE)
    grid=[-END,-19.3,-16.77,-14.03,-11.5,-9.55,-7.65,-5.65,-3.4,-1.12,1.12,3.4,
          5.65,7.65,9.55,11.5,14.03,16.77,19.3,END]
    if m.cab:
        grid=[start]+[p for p in grid if p>start+.3]
    centres=[(a+b)/2 for a,b in zip(grid,grid[1:])]
    banks={min(centres,key=lambda v:abs(v-z*side)) for z in VENTS[n]}
    def skirt(z):
        return lower_section(3.,1.514,.380,z,m.cab)
    def fitted_x(z,y):
        ring=skirt(z)
        for (u,t,_),(v,q,_) in zip(ring,ring[1:]):
            if t>=y>=q and t>q:
                return u+(v-u)*(t-y)/(t-q)
        raise ValueError((z,y))
    for a,b in zip(grid,grid[1:]):
        mid=(a+b)/2
        truck=11.5<abs(mid)<19.3
        kind="bogie" if truck else "vent" if mid in banks and not 3.4<mid<5.65 else "tap" if n%2 and mid>19.3 else "cover"
        decal(m,side,mid,1.754,b-a-.014,.432,"hatch"+kind,hatch(kind),x=3.006)
        if kind=="vent":
            w=(b-a)*.36
            # Keep the recessed grille and support braces on the angled
            # fairing even where its curvature changes near the lower edge.
            for j in range(10):
                y=1.425-j*.078
                high=fitted_x(mid,y+.022)+.014
                low=fitted_x(mid,y-.025)+.021
                loft(m,[(high,y+.022,mid-w),(low,y-.025,mid-w)],
                     [(high,y+.022,mid+w),(low,y-.025,mid+w)],side,0x323C48,0,"skirt")
            for z in (mid-w,mid+w):
                brace=[(side*(fitted_x(z,y)+.015),y,z) for y in (1.46,1.279,.972,.64)]
                for bottom,top in zip(brace,brace[1:]):
                    m.rod(bottom,top,.022,STEEL,0,"skirt",6)
    stops=[start]+[z for z in (-19.31,-18.93,-11.87,-11.49,11.49,11.87,18.93,19.31) if z>start]+[END]
    for a,b in zip(stops,stops[1:]):
        for j,col in enumerate((LOW,0x70757F,0x686E79,0x606774,0x525B68)):
            loft(m,skirt(a)[j:j+2],skirt(b)[j:j+2],side,col,7,"shell")
        panel(m,side,3.004,a,b,1.508,1.542,0x364453,0,"skirt")
    for z in grid[1:-1]:
        section_points=skirt(z)
        for a,b in zip(section_points[:5],section_points[1:6]):
            loft(m,[(a[0]+.005,a[1],z-.009),(b[0]+.005,b[1],z-.009)],
                 [(a[0]+.005,a[1],z+.009),(b[0]+.005,b[1],z+.009)],side,0x4C5361,0,"skirt")
    for z in (-16.7,-14.10,14.10,16.70):
        x=profile(z)[0] if z<start else 3
        panel(m,side,x+.008,z-.013,z+.013,1.54,1.967,0x929AA2,0,"skirt")
    for pivot in (-15.4,15.4):
        x=profile(pivot)[0] if pivot<start else 3
        m.box(side*(x-.018),1.454,pivot-.286,side*(x+.024),1.659,pivot+.286,0xA8B0B9,0,"skirt")
        panel(m,side,x+.027,pivot-.256,pivot+.256,1.473,1.63,WHITE,7,"skirt")
    for a,b in ((-10.96,-7.24),(-7.18,-3.46),(-3.4,.03),(.09,3.51),(3.57,7.17),(7.23,10.96)):
        m.box(side*.016,.397,a,side*2.355,1.76,b,0x495460,0,"skirt")
        m.box(side*1.817,.382,a+.08,side*2.35,.409,b-.08,0x3B4550,0,"skirt")
    for end in ((1,) if m.cab else (-1,1)):
        m.box(side*.016,.389,end*19.57,side*2.356,1.878,end*21.78,0x47515D,0,"skirt")



def trucks(m,n):
    for index,pivot in enumerate((-15.4,15.4)):
        frame=f"bogie_{index}"
        m.box(-1.742,.705,pivot-.733,1.742,1.265,pivot+.733,0x35404B,0,frame)
        for side in (-1,1):
            m.box(side*1.575,.775,pivot-2.48,side*1.921,1.203,pivot+2.48,0x252F3A,0,frame)
            for y,r,c in ((1.18,.473,0x5E6D75),(1.272,.449,0x242935),
                          (1.368,.451,0x202833),(1.458,.447,0x2F3944),(1.549,.465,0x636E72)):
                m.rod((side*1.475,y,pivot),(side*1.475,y+.099,pivot),r,c,0,frame,10)
            m.rod((side*1.97,1.13,pivot-.872),(side*1.97,1.462,pivot+.979),.082,0x778693,0,frame)
        for j,z in enumerate((pivot-2.205,pivot+2.205)):
            wheel=f"wheel_{2*index+j}"
            y=.744
            m.rod((-1.79,y,z),(1.79,y,z),.148,0x495358,0,wheel,10)
            if n not in (1,16):
                d=1 if j==0 else -1
                m.rod((-.55,y,z+d*.86),(.55,y,z+d*.86),.478,0x3D4D58,0,frame,12)
                m.box(.591,.41,z-.244,.974,1.22,z+d*.96,0x3B4953,0,frame)
            for s in (-1,1):
                for x,w,r,c in ((1.249,.065,.791,0x65727C),(1.305,.167,.743,0xB0BCC2),
                                (1.47,.054,.705,0x596572),(1.52,.048,.578,0x808A91),
                                (1.567,.07,.262,STEEL),(.779,.098,.512,0x465058)):
                    m.rod((s*x,y,z),(s*(x+w),y,z),r,c,0,wheel,20 if r>.6 else 10)
                m.box(s*1.654,.549,z-.258,s*1.936,1.018,z+.258,0x54606B,0,frame)
                m.rod((s*1.93,y,z),(s*2.027,y,z),.163,0x323E49,0,wheel,8)
                m.box(s*2.026,y+.03,z-.033,s*2.037,y+.138,z+.033,0xDFC983,0,wheel)


def roof(m,n):
    start=-6.9 if m.cab else -END
    for s in (-1,1):
        for z in ((END,) if m.cab else (-END,END)):
            m.box(s*.01,6.07,z,s*1.082,6.157,z-math.copysign(.793,z),0xD3D8DE,7,"roof")
            m.box(s*.17,6.150,z-math.copysign(.115,z),s*.21,6.180,z-math.copysign(.69,z),STEEL,0,"roof")
        for z in (-16.25,-8.86,0,8.86,16.25):
            if z-1.55<start or n in (5,12) and z>5:
                continue
            m.box(s*1.16,5.935,z-1.53,s*1.705,6.087,z+1.53,0xCFD5DB,7,"roof")
            m.box(s*1.207,5.99,z-1.48,s*1.67,6.094,z+1.48,0xDFE3E8,7,"roof")
    if m.cab:
        for a,b in zip((14.61,15.41,15.91,16.36),(15.41,15.91,16.36,17.68)):
            def aerial(z):
                y={14.61:6.145,15.41:6.31,15.91:6.655,16.36:6.702,17.68:6.148}[z]
                return [(0,y,z),(.081,y-.012,z),(.21,6.106,z)]
            for s in (-1,1):
                for k in (0,1):
                    loft(m,aerial(a)[k:k+2],aerial(b)[k:k+2],s,0xD4DCE3,7,"aerial")


def collector(m):
    # Pair of low sound-proof walls around the common articulated pickup.
    # Shoe Z = +11.00, centre hinge Y = 6.67. Do not bake the moving arms.
    for s in (-1,1):
        rows=[(4.52,6.217,.06),(5.27,6.284,.13),(6.74,6.648,.207),(7.76,7.065,.22),
              (8.02,7.141,.226),(8.44,7.186,.223),(13.28,7.186,.223),(13.85,7.144,.216),
              (14.36,7.017,.203),(15.91,6.491,.149),(16.98,6.255,.072),(17.67,6.212,.052)]
        def edge(row):
            z,top,w=row
            return [(2.054-w,5.96,z),(2.014-w*.77,top-.103,z),(2.03-w*.55,top-.019,z),
                    (2.05,top,z),(2.082+w*.16,top-.039,z),(2.20+w*.41,5.94,z)]
        for a,b in zip(rows,rows[1:]):
            for k,c in enumerate((0x7D858A,0xB4BCC2,0xD7DDE1,0xC5CCD2,0xB8BFC6)):
                loft(m,edge(a)[k:k+2],edge(b)[k:k+2],s,c,7,"deflector")
        for z in (8.62,10.04,11.46,12.88):
            m.box(s*1.832,6.14,z-.042,s*1.968,7.048,z+.042,0x7F8B94,0,"insulators")
        for z in (9.82,11.06):
            m.rod((s*.514,6.12,z),(s*.514,6.647,z),.11,0x535F67,0,"insulators",10)
            for i in range(5):
                h=6.286+.072*i
                m.rod((s*.514,h,z),(s*.514,h+.037,z),.174,0xB7C6CB,0,"insulators",10)
    m.box(-.748,6.612,9.553,.748,6.673,11.343,0x677882,0,"insulators")
    for z in (7.41,15.12):
        m.box(-.42,6.120,z-.323,.42,6.381,z+.323,STEEL,0,"insulators")
        for i in range(7):
            h=6.38+i*.076
            m.rod((0,h,z),(0,h+.051,z),.179,SATIN,0,"insulators",10)
        m.rod((0,6.88,z),(0,6.64,9.69 if z<11 else 11.27),.031,LIP,0,"insulators",8)


def exterior(m,n):
    m.cab=n in (1,16)
    if m.cab:
        front(m)
    for side in (-1,1):
        sidewalls(m,n,side)
        skirts(m,n,side)
    m.box(-2.46,1.65,-15.65 if m.cab else -END,2.46,1.822,END,0x353D47,0,"skirt")
    for end in ((1,) if m.cab else (-1,1)):
        m.box(-.316,.906,end*21.736,.316,1.323,end*22.391,0x333E4A,0,"skirt")
        m.box(-.452,.849,end*22.157,.452,1.392,end*22.362,0x66737F,0,"skirt")
    trucks(m,n)
    roof(m,n)
    if n in (5,12):
        collector(m)


def model(n,atlas):
    from n700s_interior import interior
    m=Mesh(atlas)
    exterior(m,n)
    interior(m,n)
    return m


if __name__=="__main__":
    atlas=Palette()
    for number in range(1,17):
        model(number,atlas).write(ROOT/"mesh"/f"n700s_{number}.mesh.gz")
    atlas.write(ROOT/"textures/car/n700s.png")
