"""Original E5 fittings for the saloon end walls and boarding vestibules."""
from math import cos, pi, sin, ceil
from random import Random
from PIL import Image, ImageDraw
from e5_cabin_trim import finish


def tile(m,key):
    name=("entrance",key)
    if name in m.atlas.rects:
        return m.atlas.rects[name]
    rng=Random(548)
    if key in ("birch","bronze","steel","rubber","paint","claret","ochre"):
        paint={"birch":(195,177,143),"steel":(191,185,170),"bronze":(169,144,128),"rubber":(95,82,67),
               "paint":(225,218,201),"claret":(153,44,35),"ochre":(224,194,160)}[key]
        w,h=72,96
        img=Image.new("RGB",(w,h))
        pixels=[]
        for j in range(h):
            l=j/h
            for i in range(w):
                x=i/w
                if key=="rubber":
                    shade=rng.uniform(-14,13)+(24 if rng.random() < .04 else 0)
                elif key in ("paint","claret","ochre"):
                    shade=8*cos(l*3.9)-18*(abs(2*x-1)**5)-35*abs(2*l-1)**4
                    if key!="paint":
                        shade+=10*cos(6.28*x-2)+27*max(0,1-23*abs(x+.036*l-.177))
                        shade+=17*max(0,1-32*abs(x+.036*l-.82))
                    shade+=rng.uniform(-1,1)
                else:
                    shade=26*cos(l*2.94)-16*l+5*cos(7*x+2*l)+rng.uniform(-2,2)
                    shade+=12*max(0,1-5*abs(x+.27*l-.36))+.9*sin(j)
                    shade-=10*(abs(2*x-1)**7)
                pixels.append(tuple(round(c+shade) for c in paint))
        img.putdata(pixels)
    else:
        dusk=key=="evening"
        img=Image.new("RGB",(128,78),"#162647" if dusk else "#da8d56")
        g=ImageDraw.Draw(img)
        for i,c in enumerate((("#364e69","#274060","#0c1f30") if dusk else ("#db723a","#90522e","#412f29"))):
            g.polygon([(x,43+i*10+9*sin(x*.055+i*2)+rng.randrange(5)) for x in range(129)]+[(128,78),(0,78)],c)
        g.ellipse((90,11,112,33),fill="#fff3c7")
        g.text((6,3),"東北の旅" if dusk else "北海道へ",font=m.atlas.font(16),fill="white")
        g.text((7,24),"TOHOKU" if dusk else "HOKKAIDO",font=m.atlas.font(8),fill="#f5e6c7")
        g.rectangle((0,70,128,78),fill="#efeade")
        for i in range(12):
            g.rectangle((6+i*6,73,10+i*6,74),fill="#6b655b")
    return m.atlas.decal(name,img)


def bay(m,n,a,b):
    if b-a < .18: return
    count=max(1,ceil((b-a)/2.34))
    for step in range(count):
        low=a+(b-a)*step/count
        high=a+(b-a)*(step+1)/count
        mid=(low+high)*.5
        for side in (-1,1):
            x=side*1.373
            m.quad((x-1.373,2.006,high),(x+1.373,2.006,high),
                   (x+1.373,2.006,low),(x-1.373,2.006,low),tile(m,"rubber"))
        for x,r,y,c,l in [(0,.196,5.787,0xc3baad,3),(0,.16,5.781,0x897e72,3),
                            (0,.139,5.776,0xfff1cc if n>=9 else 0xfff7e2,6)]:
            m.rod((x,y,mid),(x,y+.018,mid),r,c,l,sides=12)
        m.box(-2.65,5.795,low,2.65,5.805,low+.011,0xb3ab9d)
        m.quad((.333,5.794,mid-.19),(.87,5.794,mid-.19),(.87,5.794,mid+.19),
               (.333,5.794,mid+.19),finish(m,"return"))
    for s in (-1,1):
        m.box(2.46*s,5.76,a,2.536*s,5.8,b,0xffecc6 if n>=9 else 0xccc8bd,6 if n>=9 else 3)


def saloon_end(m,n,z,f,aisle):
    from e5_interior import label
    # Emergency call station and small inset acoustic grille.
    x=aisle-f*.989
    def screen(x,y,w,h,depth,color):
        t=z+f*depth
        m.quad((x-f*w/2,y-h/2,t),(x+f*w/2,y-h/2,t),(x+f*w/2,y+h/2,t),(x-f*w/2,y+h/2,t),color)
    m.box(x-.113,3.953,z+f*.076,x+.113,4.878,z+f*.095,0x8e7d68)
    screen(x,4.413,.207,.91,.098,0xc4ac88)
    screen(x,4.227,.158,.228,.101,0xa62f22)
    label(m,(x,4.796,z+f*.103),(0,f),.2,.155,"SOS",bg=0xbd3223,size=(40,28))
    for i in range(3):
        screen(x,4.66-i*.033,.12,.013,.105,0x5d5147)
    m.rod((x,4.3,z+f*.104),(x,4.3,z+f*.131),.061,0xe13c25,sides=8)
    screen(x,4.03,.154,.049,.102,0xffca54)
    m.box(x-f*.184,4.467,z+f*.076,x-f*.435,4.884,z+f*.118,0xd6bea0)
    for i in range(4):
        screen(x-f*.31,4.519+i*.048,.136,.018,.122,0x58493b)
    if n<9:
        for sign in (-1,1):
            if n==5 or n==7 and sign<0: continue
            x=aisle+sign*f*(1.656 if sign*f<0 else 1.594)
            y=4.23 if sign>0 else 3.67
            w=1.092 if sign*f<0 else .96
            screen(x,y,w+.052,.652,.083,0x655748)
            screen(x,y,w+.029,.629,.087,0xc2b6a1)
            screen(x,y,w,.602,.092,tile(m,"evening" if sign<0 else "morning"))
    elif n==9:
        screen(f*1.68,4.031,.701,.492,.099,tile(m,"morning"))
        screen(f*1.68,3.81,.755,.052,.105,0x71553b)
    else:
        for side in (-1,1):
            x=aisle+side*.861
            m.box(x-.018,2.188,z-f*.126,x+.018,4.906,z-f*.095,0xffdfac,6)
