"""N700S seats. Section lofts, curved armrest shells and stowed fittings."""
from functools import lru_cache
from math import cos, sin, pi, exp
from random import Random
from PIL import Image

from n700s_fittings import SIDES, ALLOY, INK, tone, uv


def crop(t, a, b, c, d):
    x,y,u,v=t
    return x+(u-x)*a,y+(v-y)*b,x+(u-x)*c,y+(v-y)*d


@lru_cache(maxsize=12)
def fabric(green,kind):
    # All colour modulation is computed once per material and shared by the car set.
    w,h=(176,288) if kind=='back' else (144,144)
    image=Image.new('RGBA',(w,h))
    px=image.load()
    noise=Random('J13'+str(green)+kind)
    for y in range(h):
        v=y/(h-1)
        for x in range(w):
            u=x/(w-1)
            grain=noise.uniform(-.067,.067)
            if green:
                patch=exp(-((v-.428)/.153)**2) if kind=='back' else .035
                c=(99+79*patch,59+67*patch,43+38*patch)
                # Woven diamond lattice. Pale stitches meet at each intersection.
                step=10 if kind=='back' else 12
                e=(x+y)%step
                f=(x-y)%step
                grain+=.23*((e==0)+(f==0))-.08*((e==1)+(f==1))
                grain+=.18*(e==0 and f==0)
            else:
                c=(29,104,173)
                grain+=.075*sin(y*.75)+.054*sin(y*2.14)+.042*sin(y*.301+u*2)
                grain+=.12*((x+y//13)%14<6 and y%8<2)
                grain-=.085*((x+y//6)%18<12 and y%13<3)
            shade=1+grain
            if kind=='back':
                shade*=1.12-.36*v-.14*(abs(2*u-1)**3)
                shade-=.17*exp(-((abs(u-.5)-.301)/.021)**2)
                shade+=.12*exp(-((abs(u-.5)-.359)/.026)**2)
                shade-=.15*exp(-((v-.305)/.023)**2)*exp(-((u-.5)/.29)**8)
                if green:
                    shade-=.13*exp(-((abs(u-.5)-.177)/.018)**2)*v
            elif kind=='sitting':
                shade*=.98-.28*v**6-.24*abs(2*u-1)**6
                shade+=.109*exp(-((v-.184)/.084)**2)
            else:
                shade*=.88-.23*v+.098*sin(u*pi)
            px[x,y]=(*tone(c,shade),255)
    return image


def cloth(m,green,kind):
    return m.atlas.decal(('n7-weave',green,kind),fabric(green,kind))


def chair_back(m,x,z,g,sign,half,work=False):
    """The waist dips at mid height, and the top wings roll out from the backrest."""
    weave=cloth(m,g,'back')
    piping=cloth(m,g,'side')
    h=4.205 if g else 4.115
    # height, width factor, centre depth, wing depth, rear shell depth
    rings = ((2.585,.84,.19,.19,.356),(2.79,.97,.157,.102,.407),
             (3.084,.98,.151,.063 if g else .117,.418),
             (3.398,.95,.222,.19,.455),
             (3.662,.98,.260,.183 if g else .244,.502),
             (h-.176,1.,.231,.062 if g else .103,.557),
             (h-.072,.985,.241,.079 if g else .135,.571),
             (h-.012,.918,.298,.164 if g else .194,.539),
             (h,.792,.381,.297,.472))
    def p(a,y,d):
        return (x+sign*a,y,z+sign*d)
    def arc(y,b,c,f,d):
        b*=half
        return [p(a*b,y,t) for a,t in ((-1,f+.076),(-.917,f+.014),(-.753,f),(-.579,c-.019),
                 (.579,c-.019),(.753,f),(.917,f+.014),(1,f+.076),(.986,d-.06),(.89,d),
                 (-.89,d),(-.986,d-.06))]
    prev=arc(*rings[0])
    for a,b in zip(rings,rings[1:]):
        cur=arc(*b)
        y0=(h-b[0])/(h-2.585)
        y1=(h-a[0])/(h-2.585)
        cuts=(0,.045,.119,.207,.793,.881,.955,1)
        for j in range(12):
            k=(j+1)%12
            if j<7:
                material=crop(weave,cuts[j],y0,cuts[k],y1)
            else:
                material=crop(piping,0,y0,1 if j==9 else .37,y1)
            m.quad(prev[k],prev[j],cur[j],cur[k],material)
        prev=cur
    m.quad(prev[0],prev[10],prev[9],prev[7],piping)
    m.quad(prev[3],prev[0],prev[7],prev[4],weave)
    if not work:
        # Loose linen falls down the front. A narrower return wraps over the crest.
        scarf=uv(m,'green' if g else 'standard','head')
        cover=((h-.492,.208,.463 if g else .409),(h-.433,.214,.476 if g else .426),
               (h-.232,.20,.493 if g else .443),(h-.061,.213,.493 if g else .443),
               (h+.005,.29,.448 if g else .427),(h+.016,.419,.425 if g else .399),
               (h-.007,.507,.39))
        for j,((y,d,w),(y2,d2,w2)) in enumerate(zip(cover,cover[1:])):
            m.quad(p(w*.5,y,d),p(-w*.5,y,d),p(-w2*.5,y2,d2),p(w2*.5,y2,d2),
                   crop(scarf,0,1-(j+1)/6,1,1-j/6))
    # Projecting stowed tray with moulded corners and a mechanical retaining catch.
    tray=uv(m,'green' if g else 'standard','table')
    width=half*.842
    def at(a,y,t=0):
        return p(a,y,.451+(y-2.69)*.124+t)
    for lo,hi,a,b,p0,p1 in ((2.685,2.743,.85,.975,1,.947),
                              (2.743,3.239,.975,.975,.947,.59),
                              (3.239,3.774,.975,.975,.59,.114),
                              (3.774,3.82,.975,.869,.114,.071)):
        m.quad(at(-width*a,lo),at(width*a,lo),at(width*b,hi),at(-width*b,hi),
               crop(tray,0,p1,1,p0))
        for side in SIDES:
            aa,bb=width*a*side,width*b*side
            m.quad(at(aa,lo,-.068),at(aa,lo),at(bb,hi),at(bb,hi,-.068),0xa99a82 if g else 0x9d9c94)
    m.quad(at(-width*.869,3.82),at(width*.869,3.82),at(width*.869,3.82,-.071),
           at(-width*.869,3.82,-.071),0xd7cbb4 if g else 0xcfcdc5)
    m.box(x-.039,3.776,z+sign*.565,x+.039,3.903,z+sign*.622,0xeee2cc if g else 0xdeddd8)
    y=3.239
    m.rod(at(-width*.98,y,.014),at(width*.98,y,.014),.018,ALLOY,sides=6)


def cushion(m,x,z,half,g,sign):
    cloth_top=cloth(m,g,'sitting')
    side=cloth(m,g,'side')
    # Waterfall nose and slight rise at the front of the cushion.
    slices=((-.389,2.546,.879,0),(-.463,2.613,.944,.055),(-.461,2.733,.96,.115),
            (-.401,2.794,.984,.202),(-.263,2.81,1.,.348),(.03,2.777,1.,.686),(.272,2.792,.958,1.))
    for (a,h,b,v),(c,t,d,w) in zip(slices,slices[1:]):
        lo,hi=z+a*sign,z+c*sign
        m.quad((x-half*b,h,lo),(x+half*b,h,lo),(x+half*d,t,hi),(x-half*d,t,hi),
               crop(cloth_top,0,v,1,w))
        for s in SIDES:
            m.quad((x+s*half*b*.946,2.548,lo),(x+s*half*d*.946,2.548,hi),
                   (x+s*half*d,t,hi),(x+s*half*b,h,lo),crop(side,v,.46,w,1))
    m.box(x-half+.032,2.515,z-.376,x+half-.032,2.564,z+.302,0x4e4642 if g else 0xb9b6ad)


def lateral(m,x,z,sign,w,profile,edge,side):
    """Armrest shell built from successive vertical sections, rounded at both ends."""
    for (a,lo,hi),(b,low,top) in zip(profile,profile[1:]):
        u,v=z+a*sign,z+b*sign
        m.quad((x-w,hi,u),(x+w,hi,u),(x+w,top,v),(x-w,top,v),edge)
        m.quad((x-w,lo,u),(x-w,low,v),(x+w,low,v),(x+w,lo,u),side)
        for s in SIDES:
            m.quad((x+s*w,lo,u),(x+s*w,hi,u),(x+s*w,top,v),(x+s*w,low,v),side)


def arm(m,a,z,g,sign,wall):
    if g:
        # U-shaped cream moulding surrounding a separate brown insert.
        shell=((-.358,2.946,2.946),(-.332,2.67,3.021),(-.24,2.518,3.037),
               (-.106,2.48,3.03),(.193,2.498,2.987),(.329,2.54,2.935),(.356,2.822,2.822))
        lateral(m,a,z,sign,.062,shell,0xeee0c7,0xdcc9a8)
        inset=((-.29,2.823,2.823),(-.265,2.696,2.897),(-.19,2.62,2.927),
               (.164,2.607,2.907),(.300,2.662,2.878),(.312,2.782,2.782))
        lateral(m,a,z,sign,.064,inset,0x684336,cloth(m,g,'side'))
        leather=((-.207,3.034,3.034),(-.177,3.036,3.087),(-.038,3.021,3.105),
                 (.205,2.986,3.066),(.304,2.958,3.02),(.328,2.959,2.959))
        lateral(m,a,z,sign,.062,leather,0xa56755,0x794232)
        m.box(a-.033,3.034,z-sign*.306,a+.033,3.05,z-sign*.24,0xa78352)
        m.box(a-.021,3.051,z-sign*.298,a+.021,3.055,z-sign*.272,0xe6cfa0)
        if not wall:
            # Slim dark panel and illuminated reading-light control in the hand recess.
            u=a+sign*.066
            m.box(u,2.725,z-sign*.265,u+sign*.005,2.895,z-sign*.216,0x322c26)
            for j,c in enumerate((0xdfd7c9,0x76bd86,0xdfd7c9)):
                y=2.742+j*.057
                m.box(u+sign*.006,y,z-sign*.25,u+sign*.01,y+.022,z-sign*.232,c)
    else:
        p=((-.347,2.97,2.97),(-.322,2.934,3.023),(-.24,2.942,3.042),
           (.04,2.97,3.056),(.246,2.949,3.027),(.314,2.931,2.993),(.339,2.964,2.964))
        lateral(m,a,z,sign,.044,p,0xe0ddd2,0xc3c0b5)
        m.box(a-.034,2.602,z+sign*.194,a+.034,2.977,z+sign*.293,0xbebbb1)
    if not wall:
        front=z-sign*(.36 if g else .325)
        y=2.871 if g else 2.975
        m.box(a-.031,y-.034,front,a+.031,y+.034,front-sign*.007,0x474747)
        for d in SIDES:
            m.box(a+d*.014-.004,y-.016,front-sign*.008,a+d*.014+.004,y+.017,front-sign*.013,0xdad7ce)


def seat(m,x,z,col,green,sign,end,index):
    # Keep every moving part in a single opaque batch. Reuse the shared atlas
    # and preserve the normals, UVs and face order of the rest pose.
    half=.489 if green else .40
    back=type(m)(m.atlas)
    pad=type(m)(m.atlas)
    chair_back(back,x,z,green,sign,half)
    cushion(pad,x,z,half,green,sign)
    if col in ((1,2) if green else (2,3)):
        side=sign if col==(1 if green else 2) else -sign
        a=x+side*half*.762
        y=4.203 if green else 4.113
        # The aisle-side knob is round, with a shallow flat on its underside.
        def knob(r,height):
            return [(a+r*cos(k*pi/4),y+height,z+sign*.394+r*sin(k*pi/4)) for k in range(8)]
        prev=knob(.031,-.034)
        for r,t in ((.031,.009),(.053,.032),(.052,.067),(.033,.088),(0,.095)):
            edge=knob(r,t)
            for j in range(8):
                back.quad(prev[j-1],prev[j],edge[j],edge[j-1],0xf3ead7 if t>.04 else 0xd5ccbc)
            prev=edge
    for name,part in (('j_back',back),('j_pad',pad)):
        assert set(part.groups)=={('cabin',3)} and not part.screens
        m.groups[f'{name}_{index}',3]=part.groups['cabin',3]
    # The arms and footrest stay with the fixed seat frame.
    for s in (SIDES if end else (-1,)):
        arm(m,x+s*sign*(.545 if green else .445),z,green,sign,s==1)
    if green:
        # Hinged foot board slopes up towards the occupant of the next row.
        a=x-.32
        b=x+.32
        m.box(a,2.069,z+sign*.441,b,2.122,z+sign*.745,INK)
        m.quad((a,2.124,z+sign*.731),(b,2.124,z+sign*.731),(b,2.414,z+sign*.515),
               (a,2.414,z+sign*.515),uv(m,'green','rug'))
        for s in SIDES:
            u=x+s*.318
            m.quad((u,2.121,z+sign*.447),(u,2.122,z+sign*.741),(u,2.414,z+sign*.515),
                   (u,2.413,z+sign*.447),0x322c29)
        m.rod((a,2.417,z+sign*.511),(b,2.417,z+sign*.511),.015,ALLOY,sides=6)
