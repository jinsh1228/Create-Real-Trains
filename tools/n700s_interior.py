"""Tokaido / Sanyo N700S J13. Dimension and source notes in docs/n700s-interior.md."""
from math import cos, sin, pi

from n700s_fittings import (ALLOY, BLUE, CREAM, INK, PEARL, RUBBER, SHELL, SIDES,
                            plate, uv, work_partition)
from n700s_seating import seat

# Co-located with the windows in n700s_stock.py and the seat hits in N700SInteriorLayout.
COUNTS = (0,13,20,17,20,18,20,15,17,16,17,13,20,18,20,16,15)
FIRST = (0,-7.15,-17.1,-15.3,-17.1,-17.1,-17.1,-17.1,
         -15.9,-17.85,-16.9,-13.76,-17.1,-17.1,-17.1,-15.3,-7.15)
ORDINARY = (-2.34,-1.45,-.56,1.45,2.34)
GREEN = (-2.195,-1.105,1.105,2.195)
CAPACITY = (0,65,100,85,100,90,100,70,68,64,68,56,100,90,100,80,75)
BAGGAGE = (3,5,7,9,13,15)


def strip(m, a, b, start, end, color, layer=3):
    if a[0] > b[0]:
        a,b = b,a
    m.quad((a[0],a[1],start),(b[0],b[1],start),(b[0],b[1],end),(a[0],a[1],end),color,layer)


def ceiling(m, n, start, end, pitch, aisle):
    green = 8 <= n <= 10
    style = 'green' if green else 'standard'
    cab = n in (1,16)
    front = -10.66 if cab else -21.78
    tint = 0xfdf2d6 if green else 0xfffaed
    lining = 0xf1e8d7 if green else CREAM
    m.box(-2.856,1.843,front,2.856,1.999,21.78,0x93908c)
    m.box(-2.05,5.761,front,2.05,5.813,21.78,lining)
    # Two sloping coves follow the body profile. Light bounces onto the ceiling.
    for s in SIDES:
        for a,b in ((front,start),(end,21.775)):
            strip(m,(s*1.98,5.763),(s*2.786,5.151),a,b,lining)
            m.box(s*.914,5.698,a,s*1.09,5.76,b,0xd2cec4)
            m.box(s*.929,5.692,a,s*1.076,5.699,b,tint,6)
        # Each cove has a dark return, a slender lamp and a broad curved reflector.
        # Side light spills over the baggage shelf. Only the light strips are emissive.
        profile = [(0,5.757),(.041,5.754),(.074,5.75),(.52,5.722),(.747,5.687),
                   (.875,5.639),(.944,5.579),(.978,5.563),(1.064,5.562),
                   (1.12,5.584),(1.158,5.633),(1.27,5.685),(1.54,5.702),
                   (1.84,5.669),(2.081,5.596),(2.318,5.474),(2.529,5.311),
                   (2.684,5.12),(2.808,4.844)]
        colors = (0xc3beae,0xb6b2a8,lining,0xf8efda,0xfff6e5,0xfffaee,tint,tint,
                  0xd8d1c1,0xada697,0xc9c2b1,0xe1dbcc,lining,0xfff8e8,
                  0xfff9eb,0xfff5dc,0xe4dac3,0xc2b8a9)
        for k,(a,b) in enumerate(zip(profile,profile[1:])):
            strip(m,(s*a[0],a[1]),(s*b[0],b[1]),start,end,colors[k],6 if k in (6,7) else 3)
        # Continuous open shelf and its rolled metal edge.
        m.box(s*1.84,5.007,start,s*2.676,5.136,end,0xc7c1b2 if green else 0xc4c2bd)
        m.box(s*1.823,5.058,start,s*1.905,5.187,end,0xdcd8ce)
        m.box(s*1.813,5.087,start,s*1.832,5.113,end,ALLOY)
        m.box(s*1.90,5.139,start,s*2.634,5.154,end,0x807e74)
        m.box(s*2.424,5.286,start,s*2.539,5.313,end,tint,6)
        for k in range(3):
            p=s*(2.045+k*.039)
            m.box(p,4.994,start,p+s*.021,5.009,end,0x6b6f6e)
        m.box(s*2.795,2.035,start,s*2.853,2.127,end,0x777674)
        m.box(s*2.80,2.128,start,s*2.859,2.15,end,ALLOY)
    # Separate seat and centre aisle runners. Texture repeats once per bay.
    for i in range(COUNTS[n]):
        z = FIRST[n]+i*pitch
        a = z-pitch/2 if i else start
        b = z+pitch/2 if i+1 < COUNTS[n] else end
        for x0,x1 in ((-2.85,aisle-.58),(aisle-.58,aisle+.58),(aisle+.58,2.85)):
            m.quad((x0,2.002,b),(x1,2.002,b),(x1,2.002,a),(x0,2.002,a),uv(m,style,'rug' if x0==-2.85 or x1==2.85 else 'aisle'))
        for s in SIDES:
            m.box(aisle+s*.574,2.002,a,aisle+s*.582,2.006,b,0x9f9075 if green else ALLOY)
            # A vertical return between the windows is noticeably broader in the Green Car.
            if i:
                wall = 2.693 if green else 2.805
                w = .123 if green else .026
                m.box(s*wall,2.126,a-w,s*2.784,4.976,a+w,lining)
                if green:
                    for q in SIDES:
                        m.quad((s*wall,2.14,a+q*w),(s*2.82,2.14,a+q*.278),
                               (s*2.78,4.963,a+q*.311),(s*wall,4.963,a+q*w),SHELL)
                    m.box(s*2.55,4.722,a-.115,s*2.733,5.003,a+.115,0xeee7da)
                m.box(s*2.711,4.61,a-.034,s*2.804,4.702,a+.033,ALLOY)
            # Individual moulded liner around each window. The glass lies behind it.
            contour = [(.523,3.417),(.573,4.343),(.55,4.621),(.473,4.761),
                       (.377,4.828),(.19,4.851),(0,4.851)]
            for d in SIDES:
                for (v,h),(u,t) in zip(contour,contour[1:]):
                    m.quad((s*2.823,h,z+d*v),(s*2.823,t,z+d*u),
                           (s*2.855,t+.023,z+d*(u+.023)),(s*2.855,h+.023,z+d*(v+.023)),0xc3bfb6)
                m.box(s*2.834,2.132,z+d*.536,s*2.854,3.417,z+d*.521,0xccc8bf)
            m.box(s*2.792,3.635,z-.369,s*2.854,3.663,z+.369,0xccc9c1)
            # Roller blind grip, numbered position, hook, and light below the shelf.
            m.box(s*2.791,4.64,z-.506,s*2.853,4.692,z+.506,lining)
            m.box(s*2.779,4.60,z-.10,s*2.831,4.644,z+.10,ALLOY)
            m.box(s*2.54,4.994,z-.251,s*2.608,5.012,z+.251,0xded5be)
            m.box(s*2.545,4.991,z-.222,s*2.598,4.996,z+.222,0xefe7ce,6)
        if i:
            for side in SIDES:
                for c,d in zip(profile[:6],profile[1:7]):
                    strip(m,(side*c[0],c[1]-.002),(side*d[0],d[1]-.002),a-.004,a+.004,0xded9cb)


def row_signs(m,n,row,z,sgn,green):
    for side in SIDES:
        left = side*sgn == -1
        letters = ('A B' if left else 'D C') if green else ('A B C' if left else 'E D')
        if n == 11 and row>10:
            letters = 'A B' if left else 'E'
        if n == 7 and left and 6 <= row <= 10:
            letters = 'A P C'
        m.box(side*2.796,4.764,z-.219,side*2.856,4.876,z+.219,0xddd8cd)
        plate(m,(side*2.789,4.82,z),(-side,0),.411,.099,
              f'{row}  {letters}',bg=0xe8e3d9,ink=0x4d4d4c,size=(96,25))
        m.box(side*1.839,5.003,z-.084,side*1.867,5.076,z+.084,0x8d918d)
        plate(m,(side*1.835,5.039,z),(-side,0),.152,.071,str(row),
              bg=0x42494d,size=(36,19))


def seats(m,n,green,sgn,pitch):
    cols = GREEN if green else ORDINARY
    total = 0
    for i in range(COUNTS[n]):
        z = FIRST[n]+pitch*i
        row = COUNTS[n]-i if n==16 else i+1
        row_signs(m,n,row,z,sgn,green)
        accessible = n==11 and row>=11
        # One beam and two swivel legs support each bank.
        for bank in ((cols[:2],cols[2:]) if green else (cols[:2] if accessible else cols[:3],cols[3:])):
            if accessible and bank[0]>0:
                continue
            mid = sgn*(bank[0]+bank[-1])*.5
            half = abs(bank[0]-bank[-1])*.5+.306
            m.box(mid-half,2.414,z-.144,mid+half,2.536,z+.144,0x555957)
            for s in SIDES:
                a=mid+s*half*.60
                m.box(a-.056,2.078,z-.128,a+.056,2.417,z+.126,0x6b7275)
                m.box(a-.097,2.01,z-.275,a+.097,2.081,z+.276,0x505355)
            m.box(mid-.116,2.174,z-sgn*.306,mid+.117,2.211,z-sgn*.122,0x4b5053)
        for j,v in enumerate(cols):
            if accessible and j>1:
                continue
            if n==7 and j==1 and 6<=row<=10:
                work_partition(m,v,z)
                continue
            end = j==len(cols)-1 or cols[j+1]-v>1.4 or (accessible and j==1)
            # This running index also skips the empty bays in cars 7 and 11.
            # It must follow the passenger entries of N700SInteriorLayout.install.
            seat(m,v*sgn,z,j,green,sgn,end,total)
            total += 1
        if accessible:
            for x,w in ((-.512,.923),(1.847,1.688)):
                for s in SIDES:
                    m.box(x+s*w*.5-.01,2.005,z-.9,x+s*w*.5+.01,2.012,z+.9,PEARL)
                    m.box(x-w*.5,2.005,z+s*.89-.01,x+w*.5,2.012,z+s*.89+.01,PEARL)
            plate(m,(2.787,2.306,z),(-1,0),.224,.224,'',bg=BLUE,icon='wheel',size=(56,56))
            for x in (-.512,1.847):
                key = ('n7-sign','','',BLUE,PEARL,(56,56),'wheel')
                m.decal((x,2.016,z),(-.49,0,0),(0,0,.49),key,None)
    assert total==CAPACITY[n],(n,total)
    for part in ('j_back_', 'j_pad_'):
        assert {key for key in m.groups if key[0].startswith(part)} == {
            (f'{part}{i}',3) for i in range(total)}, (n,part)


def leaf(m,z,x,ident,cab=False,end=False,green=False):
    group = f'door_{ident}_a'
    h = 5.317 if end else 4.978
    width = .755 if end else .75
    paint = 0xb2a594 if green else 0xdedbd3
    a,b = x-width,x+width
    w = .27 if end else .185
    low,high = (3.08,4.813) if end else (2.957,4.724)
    # Narrow, nearly full-height rounded light in the sliding leaf.
    def part(l,t,r,u,c):
        m.box(l,t,z-.033,r,u,z+.033,c,3,group)
    for l,t,r,u in ((a,2.03,b,low),(a,low,x-w,high),(x+w,low,b,high),(a,high,b,h)):
        part(l,t,r,u,paint)
    m.box(a,2.027,z-.036,b,2.16,z+.036,ALLOY,3,group)
    m.box(a,2.036,z-.037,a+.035,h,z+.037,RUBBER,3,group)
    m.box(b-.034,2.036,z-.037,b,h,z+.037,ALLOY,3,group)
    m.quad((x-w,low,z),(x+w,low,z),(x+w,high,z),(x-w,high,z),0x688287,1,group)
    for s in SIDES:
        for u,v,ang in ((x+w,high,0),(x-w,high,1),(x-w,low,2),(x+w,low,3)):
            cx = u + (.115 if u<x else -.115)
            cy = v + (.115 if v==low else -.115)
            arc = [(cx+.116*cos((ang+k/4)*pi/2),cy+.116*sin((ang+k/4)*pi/2),z+s*.034)
                   for k in range(5)]
            for k in range(4):
                a0, a1 = arc[k],arc[k+1]
                m.quad((u,v,z+s*.034),a0,a1,(u,v,z+s*.034),paint,3,group)
                def rim(p,r):
                    return (cx+(p[0]-cx)*r,cy+(p[1]-cy)*r,z+s*.039)
                m.quad(rim(a0,1.117),rim(a1,1.117),rim(a1,.885),rim(a0,.885),RUBBER,3,group)
        for q in SIDES:
            m.box(x+q*(w-.013),low+.115,z+s*.033,x+q*(w+.013),high-.115,z+s*.041,RUBBER,3,group)
        for y in (high,low):
            m.box(x-w+.115,y-.013,z+s*.033,x+w-.115,y+.013,z+s*.041,RUBBER,3,group)
        if end:
            m.rod((x-.55,3.24,z+s*.075),(x-.55,3.9,z+s*.075),.024,ALLOY,3,group)
            plate(m,(x,5.059,z+s*.037),(0,s),.977,.229,'乗務員室' if cab else '自動ドア',
                  'Crew only' if cab else 'Automatic door',group=group)
        m.box(x-.24,h+.022,z+s*.075,x+.24,h+.077,z+s*.099,0x393b3d)
        m.box(x-.066,h+.031,z+s*.098,x+.066,h+.065,z+s*.104,0x151c24)
    m.box(a,2.004,z-.107,b,2.022,z+.107,ALLOY)


def bulkhead(m,n,z,s,x,green=False,end=False,cab=False):
    h = 5.32 if end else 4.99
    w = .76 if end else .75
    leaf(m,z,x,10 if cab or (end and s>0) else 11 if end else 13 if s>0 else 14,cab,end,green)
    veneer=uv(m,'green' if green else 'standard','veneer')
    for q in SIDES:
        a=x+w*q
        b=q*2.811
        m.box(a,2.005,z-.075,b,5.168,z+.075,SHELL)
        m.box(a,2.008,z-.086,a+.055*q,5.03,z+.086,ALLOY)
        m.box(a,2.007,z-.086,b,2.142,z+.086,0x949592)
        if not end:
            m.quad((a,2.144,z+s*.078),(b,2.144,z+s*.078),(b,5.0,z+s*.078),(a,5.0,z+s*.078),veneer)
            m.rod((a+q*.183,2.92,z-s*.146),(a+q*.183,4.255,z-s*.146),.031,ALLOY)
            for y in (2.92,4.255):
                m.rod((a+q*.183,y,z-s*.146),(a+q*.183,y,z-s*.06),.031,ALLOY)
        # The top corners taper inwards at the same rate as the exterior shoulder.
        for t in SIDES:
            m.quad((q*2.805,5.136,z+t*.075),(q*1.99,5.77,z+t*.075),
                   (q*1.742,5.77,z+t*.075),(q*1.742,5.136,z+t*.075),SHELL)
    m.box(-2.26,h,z-.075,2.26,5.539,z+.075,SHELL)
    m.box(-2.014,5.537,z-.075,2.014,5.769,z+.075,SHELL)
    if end:
        return
    # A large single colour LCD in the black curved cowl spans the aisle.
    m.box(-2.219,5.037,z-.097,2.219,5.547,z+.097,0x2c2a28)
    for q in SIDES:
        edge = [(2.217,5.038),(2.269,5.069),(2.314,5.122),(2.326,5.226),
                (2.309,5.398),(2.277,5.472),(2.218,5.51)]
        for (x0,y0),(x1,y1) in zip(edge,edge[1:]):
            m.quad((q*2.21,y0,z+s*.098),(q*x0,y0,z+s*.098),
                   (q*x1,y1,z+s*.098),(q*2.21,y1,z+s*.098),0x2c2a28)
            m.quad((q*x0,y0,z+s*.098),(q*x0,y0,z-s*.066),
                   (q*x1,y1,z-s*.066),(q*x1,y1,z+s*.098),0x373634)
    m.box(-1.917,5.051,z-.118,1.917,5.531,z+.118,0x0d1218)
    m.screen((0,5.292,z+s*.123),(s*3.70,0,0),(0,.48,0),9)
    for q in SIDES:
        m.box(q*1.93,5.044,z+s*.098,q*2.192,5.518,z+s*.112,0x393939)
        for i in range(6):
            m.box(q*1.967,5.147+i*.047,z+s*.113,q*2.158,5.168+i*.047,z+s*.117,0x212221)
    plate(m,(-s*2.016,4.718,z+s*.085),(0,s),.41,.41,str(n),bg=BLUE,size=(54,54))
    plate(m,(s*2.141,4.707,z+s*.085),(0,s),.277,.277,'',bg=PEARL,icon='stop',size=(48,48))
    plate(m,(x,5.283,z-s*.123),(0,-s),.39,.39,str(n),bg=BLUE,size=(54,54))
    if green:
        plate(m,(x-.551*s,5.285,z-s*.123),(0,-s),.353,.353,'',bg=0x458352,icon='clover',size=(52,52))
    if n==7:
        plate(m,(x-.826*s,5.285,z-s*.123),(0,-s),.952,.304,'S Work','Business',bg=0x285377)
    # Emergency panel, wayfinding, no-smoking sign, and the lavatory indicator.
    a=x-1.03
    m.box(a-.114,3.297,z-.098,a+.114,3.856,z+.098,0x9ba4a4)
    plate(m,(a,3.718,z+s*.106),(0,s),.202,.212,'SOS','STOP',bg=0xb6322b,size=(48,48))
    m.rod((a,3.462,z+s*.1),(a,3.462,z+s*.146),.055,0xc83630)
    plate(m,(x+1.027,4.74,z+s*.079),(0,s),.472,.229,'WC  ↑' if s<0 else '↑  WC',
          bg=0x36383b,ink=0xfac468,size=(84,36),layer=6)
    if n==11:
        plate(m,(1.77,4.03,z+s*.09),(0,s),.36,.36,'',bg=BLUE,icon='wheel',size=(56,56))
        plate(m,(-1.66,3.911,z+s*.089),(0,s),1.267,.366,'車いすスペース','Wheelchair spaces',BLUE)
        if s<0:
            m.box(1.86,3.048,z-.19,2.416,3.665,z-.076,0xbfbeb8)
            plate(m,(2.139,3.432,z-.194),(0,-1),.414,.171,'呼出','Call',bg=0xbf4335)
    if n==8 and s>0:
        m.box(-1.887,3.237,z-.186,-1.136,4.144,z-.078,0xddd7c8)
        plate(m,(-1.51,3.692,z-.191),(0,-1),.55,.44,'AED','Emergency',bg=0xcd342a,size=(74,64))


def room(m,side,start,end,jp,en,kind='staff'):
    """Closed service rooms, portals and the curved universal lavatory."""
    mid=(start+end)/2
    s=side
    r=min((end-start)*.415,.81)
    c = 0xaaa69f if kind=='universal' else 0xcccac2
    m.box(s*.973,2.01,start,s*2.798,5.131,end,c)
    m.box(s*.974,5.115,start,s*2.314,5.549,end,c)
    m.box(s*.974,5.512,start,s*1.97,5.731,end,c)
    a=mid-r
    b=mid+r
    if kind in ('universal','multi'):
        # Rounded returns on the two accessible installations.
        p = [(s*(.858+.156*t*t),mid+t*r) for t in (-1,-.77,-.5,-.25,0,.25,.5,.77,1)]
        for i,((x0,z0),(x1,z1)) in enumerate(zip(p,p[1:])):
            m.quad((x0,2.03,z0),(x1,2.03,z1),(x1,5.01,z1),(x0,5.01,z0),0xaaa396 if i<7 else 0x92928e)
            if kind=='multi':
                for y in (2.189,2.281,2.372):
                    m.rod((x0,y,z0),(x1,y,z1),.009,ALLOY,sides=5)
    else:
        m.box(s*.862,2.017,a,s*.98,5.002,b,0xddd9cd if kind=='wc' else 0xb4b3ad)
        m.box(s*.852,2.022,a,s*.865,2.131,b,ALLOY)
        for t in (a,b):
            m.box(s*.857,2.03,t-.025,s*1.011,5.032,t+.025,0x747571)
    m.box(s*.846,3.262,a+.109,s*.864,3.929,a+.153,0x535454)
    m.rod((s*.831,3.285,a+.132),(s*.831,3.83,a+.132),.022,ALLOY)
    if kind in ('universal','multi','booth'):
        m.box(s*.849,3.07,mid-.133,s*.952,4.439,mid+.133,0x515754)
        m.box(s*.842,3.095,mid-.113,s*.85,4.411,mid+.113,0x98a09b)
        m.box(s*.842,3.536,b-.276,s*.986,3.919,b-.09,0x4d4e50)
        for i,col in enumerate((0xa3544a,0x3c996e)):
            m.rod((s*.842,3.63+i*.16,b-.183),(s*.833,3.63+i*.16,b-.183),.049,col)
    if kind=='booth':
        # Clear light strip and card reader outside the soundproof booth.
        m.box(s*.837,2.147,a+.21,s*.85,4.98,a+.241,0x479c9b,6)
        m.box(s*.824,3.41,b-.546,s*.87,4.163,b-.232,0x393f40)
        plate(m,(s*.816,3.877,b-.389),(-s,0),.256,.24,'IN','Touch',bg=0x375575,size=(48,54))
    bg = 0x813c3b if jp.startswith('女性') else 0x314c65 if kind in ('wc','universal','booth') else INK
    plate(m,(s*.837,4.661,mid),(-s,0),min(r*1.5,1.14),.317,jp,en,bg=bg,size=(132,49))
    if kind in ('universal','multi'):
        plate(m,(s*.833,4.104,mid+.38),(-s,0),.239,.239,'',bg=BLUE,icon='wheel',size=(56,56))
    if kind in ('universal','wc'):
        m.box(s*.828,4.91,mid-.107,s*.863,4.966,mid+.107,0x68c0a0,6)


def basin(m,a,b):
    # Open mirror recess, curved counter, tap, towel box and waste slot.
    z=(a+b)/2
    w=min(.60,(b-a)*.414)
    m.box(-2.791,2.02,a,-1.65,3.301,b,0xc4c0b7)
    m.box(-2.801,3.296,a,-1.56,3.386,b,PEARL)
    m.box(-2.732,3.39,a,-2.68,5.045,b,0xabaca8)
    m.box(-2.674,3.511,a+.084,-2.653,4.846,b-.084,0x8d9da0)
    for p in (a,b):
        m.box(-2.801,2.016,p-.036,-1.555,5.064,p+.036,0xb8b6ac)
        m.box(-2.596,3.51,p-.058,-2.537,4.976,p+.058,0xfff1c5,6)
    m.box(-2.658,4.906,a,-1.533,5.079,b,0xcbc9bf)
    m.box(-2.293,4.893,a+.061,-1.883,4.907,b-.061,0xfff5d8,6)
    def loop(r,h):
        return [(-2.095+.372*r*cos(i*pi/10),h,z+w*.89*r*sin(i*pi/10)) for i in range(20)]
    p=loop(1.,3.39)
    for r,y,c in ((.88,3.44,0xf5f3ed),(.68,3.395,0xc6d1d0),(.12,3.393,0xdee3df)):
        q=loop(r,y)
        for i in range(20):
            m.quad(p[i-1],p[i],q[i],q[i-1],c)
        p=q
    m.rod((-2.095,3.392,z),(-2.095,3.397,z),.053,0x7d8586)
    m.rod((-2.53,3.39,z),(-2.53,3.666,z),.043,ALLOY)
    m.rod((-2.53,3.666,z),(-2.308,3.666,z),.042,ALLOY)
    m.box(-2.373,3.66,z-.04,-2.315,3.615,z+.04,0x545b59)
    m.box(-1.644,2.946,z-.262,-1.629,3.086,z+.262,0x3c403d)
    plate(m,(-1.626,2.832,z),(1,0),.577,.13,'くずもの入れ','Waste',bg=0x62625d,size=(87,24))
    plate(m,(-1.529,5.005,z),(1,0),.706,.134,'洗面所   Washroom',bg=0x4d5559,size=(127,22))


def rack(m):
    z=17.86
    m.box(-2.79,2.01,z-.63,-1.03,4.451,z-.573,0xb3afa7)
    m.box(-2.79,2.01,z+.573,-1.03,4.451,z+.63,0xb3afa7)
    m.box(-2.801,2.012,z-.604,-2.727,4.45,z+.604,0x7f817f)
    for y in (2.065,3.123,4.403):
        m.box(-2.756,y-.044,z-.619,-1.04,y+.049,z+.619,0x999b98)
        m.box(-2.72,y+.05,z-.573,-1.076,y+.062,z+.573,0x4b5051)
        m.box(-1.077,y-.038,z-.626,-1.025,y+.044,z+.626,0x46494c)
    for y in (2.331,3.471):
        for side in SIDES:
            q=z+side*.54
            m.box(-1.177,y-.134,q-.051,-1.053,y+.091,q+.051,0x4c5050)
            m.rod((-1.077,y,q),(-1.077,y+.18,q-side*.051),.025,ALLOY)
        m.rod((-1.077,y+.18,z-.492),(-1.077,y+.18,z+.492),.023,ALLOY)
        m.box(-1.075,y+.133,z-.106,-1.042,y+.198,z+.106,0x333b40)
        m.box(-1.041,y+.146,z-.061,-1.034,y+.186,z+.061,0xd1b563)
    plate(m,(-1.021,3.114,z),(1,0),.595,.10,'荷物置場  Baggage',bg=0x3e4651,size=(126,23))
    plate(m,(-1.021,4.391,z),(1,0),.967,.123,'荷物の落下にご注意ください',bg=0x474747,size=(184,22))


def deck_rooms(m,n,front,rear):
    if n in BAGGAGE:
        rack(m)
    if n in (3,15):
        for s in SIDES:
            room(m,s,-21.45,-18.96,'業務用','Staff only')
    if n==7:
        room(m,1,11.65,16.94,'ビジネスブース','Business booth','booth')
        room(m,-1,11.65,16.94,'業務用','Staff only')
    if n in (1,3,5,7,9,13,15):
        start = 16.05 if n==9 else 15.31 if n==15 else 17.14
        mid = (start+21.45)*.5
        room(m,1,start,mid,'洋式トイレ','Restroom','wc')
        room(m,1,mid,21.45,'女性専用','Women','wc')
        room(m,-1,20.05,21.45,'男性用','Men','wc')
        basin(m,start if n==1 else 18.55,20.05)
    if n==8:
        for s in SIDES:
            room(m,s,-21.45,front-.14,'車掌室','Conductor')
    if n==9:
        room(m,-1,-21.45,front-.14,'業務用','Staff only')
    if n==10:
        for s in SIDES:
            room(m,s,rear+.14,21.45,'業務用','Staff only')
    if n==11:
        for s in SIDES:
            room(m,s,-21.45,-17.85,'業務用','Staff only')
        room(m,1,rear+.14,12.84,'多目的室','Multi-purpose','multi')
        room(m,-1,rear+.14,12.84,'車内用車いす','Wheelchair')
        room(m,1,15.30,21.45,'多機能トイレ','Accessible WC','universal')
        basin(m,15.30,17.80)
        room(m,-1,17.80,21.45,'洋式トイレ','Restroom','wc')


def interior(m,n):
    from n700s_cab import cab
    green = 8 <= n <= 10
    nose = n in (1,16)
    pitch = 2.0 if green else 1.775 if n==1 else 1.73 if n==16 else 1.8
    sgn = -1 if n==16 else 1
    aisle = 0 if green else sgn*.445
    margin = 1.30 if green else 1.13
    front = FIRST[n]-margin
    rear = FIRST[n]+(COUNTS[n]-1)*pitch+(1.03 if n==1 else margin)
    ceiling(m,n,front,rear,pitch,aisle)
    bulkhead(m,n,front,1,aisle,green)
    bulkhead(m,n,rear,-1,aisle,green)
    bulkhead(m,n,-10.66 if nose else -21.72,1,0,False,True,nose)
    bulkhead(m,n,21.72,-1,0,False,True)
    seats(m,n,green,sgn,pitch)
    deck_rooms(m,n,front,rear)
    if nose:
        cab(m)
