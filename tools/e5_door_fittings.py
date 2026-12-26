"""E5 saloon access. All coordinates and fixed fittings are in the car-local frame."""
from math import cos, sin, pi, exp
from PIL import Image
from e5_interior import label
from e5_vestibule import tile
from e5_cabin_trim import finish


def lining(m):
    if m.car_number == 10:
        return 0x9e241d
    return 0x922f28 if m.car_number >= 9 else 0xe0c2a0


def gran_panel(m,kind):
    """Horizontal veneer and the continuous change of gloss across the E514 leaf."""
    key=("e514-deck",kind)
    if key in m.atlas.rects:
        return m.atlas.rects[key]
    w,h=96,160
    image=Image.new("RGB",(w,h))
    pixels=[]
    for j in range(h):
        y=j/(h-1)
        for i in range(w):
            x=i/(w-1)
            if kind=="wood":
                t=2*j+.57*cos(.12*i+.09*j)+.5*sin(.08*i-.31*j)
                grain=7*sin(.19*t)+4.8*sin(1.45*t)+3.9*sin(.8*t+.52)
                shade=grain+22*exp(-((y-.27)*5)**2)-18*(2*x-1)**8-14*y
                rgb=(93+shade,55+shade,35+shade)
            else:
                shade=19*cos(3.82*y)-22*abs(2*x-1)**5
                sheen=35*exp(-((y-.13)*4.9)**2)*(.38+.62*sin(pi*x))
                sheen+=20*exp(-((x-.12-.02*y)*30)**2)
                sheen+=12*exp(-((x-.84+.03*y)*33)**2)
                rgb=(164+shade+sheen*.44,34+.38*shade+sheen,25+.35*shade+sheen)
            pixels.append(tuple(round(c) for c in rgb))
    image.putdata(pixels)
    return m.atlas.decal(key,image)


def gran_trim(m,s,z,h,group):
    # Veneer on the existing, offset deck walls. Keep both throughways clear.
    wood=gran_panel(m,"wood")
    for k,x in [(-1,.844),(1,1.34 if s>0 else .243)]:
        t=-.332 if k<0 else 3.599
        m.quad((s*x,2.135,t),(s*2.832,2.135,t),(s*2.832,5.707,t),(s*x,5.707,t),wood)
        if k<0:
            for depth in (1.47,2.28):
                m.box(s*depth,2.132,t,s*(depth+.014),5.705,t+.005,0x362622)
            m.box(s*2.05,3.18,t,s*2.16,3.276,t+.028,0x8c7868)
    m.quad((s*2.854,2.135,z+h+.202),(s*2.854,2.135,3.598),
           (s*2.854,5.308,3.598),(s*2.854,5.308,z+h+.202),wood)
    glass_trim(m,s,z,h,group,gran_panel(m,"lacquer"))

def glass_trim(m,s,z,h,group,atlas):
    # Polished shoulder and dark rubber line around the moving door glass.
    def corners(x,inset):
        points=[]
        for cy,cz,q in ((3.877,-.219,2),(3.877,.219,3),(4.657,.219,0),(4.657,-.219,1)):
            for i in range(4):
                a=(q+i/3)*pi/2
                points.append((s*x,cy+(.19-inset)*sin(a),z+cz+(.19-inset)*cos(a)))
        return points
    # Continue the enamel into the four curved cut-outs without covering glass.
    # The atlas format has rectangular UVs, so sample each short corner fan
    # from its matching position in the sheet rather than stretching the image.
    u,v,U,V=atlas
    outer=corners(2.885,0)
    for i,point in enumerate(outer):
        if i%4==3: continue
        corner=(s*2.885,3.687 if i<8 else 4.847,z+(-.409 if i//4 in (0,3) else .409))
        y=(point[1]+outer[i+1][1]+corner[1])/3
        a=(point[2]+outer[i+1][2]+corner[2])/3-z
        pu=u+(a/h+1)*.5*(U-u)
        pv=v+(5.32-y)/3.32*(V-v)
        m.quad(point,outer[i+1],corner,corner,(pu,pv,pu,pv),3,group)
    previous=corners(2.884,-.008)
    for x,inset,tint in [(2.878,.001,0xa8a39a),(2.876,.014,0xf4ebd7),
                         (2.877,.031,0xc7c1b9),(2.884,.045,0x716f6c),(2.89,.059,0x312f2d)]:
        rim=corners(x,inset)
        for i in range(len(rim)):
            m.quad(previous[i-1],previous[i],rim[i],rim[i-1],tint,3,group)
        previous=rim
    if m.car_number != 10: return
    # Finger recess just below the tiny metal information plate.
    t=z+s*(h-.087)
    for x,r,depth,color in [(2.878,.037,.079,0xc7c1b9),(2.874,.025,.065,0x423635)]:
        m.box(s*x,3.76-depth,t-r,s*2.885,3.76+depth,t+r,color,3,group)
    center=z+s*.525
    m.box(s*2.878,4.422,center-.083,s*2.886,4.499,center+.083,0x60483c,3,group)
    for i in range(3):
        m.box(s*2.875,4.439+i*.015,center-.068,s*2.879,4.444+i*.015,center+.064,0xe0c7a4,3,group)


def gran_post(m,s,t):
    # Folded lacquered surround and recessed mirror-finish handrail.
    section=[(-.104,2.849),(-.104,2.708),(-.096,2.667),(-.08,2.653),(-.046,2.649),
             (.028,2.649),(.062,2.653),(.094,2.674),(.104,2.704),(.104,2.849)]
    colors=[0x841412,0xaa231a,0xdf6952,0xb43025,0x9c1d19,0xb9281f,0xd54531,0xa91b16,0x631111]
    for ((a,x),(b,xx)),color in zip(zip(section,section[1:]),colors):
        for y,top in [(2.023,2.764),(4.232,5.247)]:
            m.quad((s*x,y,t+a),(s*xx,y,t+b),(s*xx,top,t+b),(s*x,top,t+a),color)
    m.box(s*2.751,2.76,t-.102,s*2.865,4.237,t+.102,0x620f0f)
    for sign in (-1,1):
        m.box(s*2.654,2.76,t+sign*.089,s*2.756,4.237,t+sign*.103,0xaa1a16)
    for y in (2.754,4.222):
        m.box(s*2.65,y,t-.1,s*2.757,y+.013,t+.1,0xc6543c)
    for i,color in enumerate([0x999488,0xd6d1be,0xfff6df,0xaba299,0x544744,0x8d7971,
                              0xd6c9b8,0xfff9f0,0x918b85,0x46322f,0x9b8982,0xd1c5b1]):
        def point(j,y):
            a=j*pi/6
            return (s*(2.692+.024*cos(a)),y,t+.024*sin(a))
        m.quad(point(i,2.765),point(i+1,2.765),point(i+1,4.226),point(i,4.226),color)


def doorway_lamps(m,s,z,h,ident):
    # DQwq3OslB34: the warm downlight (18/209) stays white. The separate
    # warning bar (32/209) sits farther towards the door on the soffit.
    # Keep centres in sync with CabLampGlow.doorE5; dimensions in model units.
    for y,r,color,layer in [(5.221,.083,0x867e70,3),(5.216,.076,0xe4ddcc,3),
                            (5.211,.067,0xa29d92,3),(5.206,.058,0xfff9e6,6)]:
        m.rod((s*2.528,y+.006,z),(s*2.528,y,z),r,color,layer,"cabin",16)
    for x,y,w,d,color in [(2.762,5.221,.129,.051,0x99968e),
                          (2.762,5.215,.116,.044,0x514a43),
                          (2.762,5.196,.102,.035,0x69232a)]:
        m.box(s*(x-d),y,z-w,s*(x+d),5.227,z+w,color)
    key=f"doorlight_{ident}"
    m.box(s*2.724,5.193,z-.103,s*2.8,5.216,z+.103,0xed0a09,6,key)
    m.box(s*2.722,5.19,z-.096,s*2.791,5.209,z+.096,0xff3522,6,key)
    m.box(s*2.726,5.188,z-.091,s*2.781,5.19,z+.091,0xff8262,6,key)
    red=m.car_number>=9
    # The lower edge of the fixed header must clear the full opening to y=5.14.
    for y,top,x,color in [(5.154,5.227,2.826,0x6b1d1d if red else 0xba997a),
                          (5.145,5.159,2.82,0x431214 if red else 0x89735c),
                          (5.203,5.216,2.823,0x983831 if red else 0xe0c4a2)]:
        m.box(s*x,y,z-h,s*2.855,top,z+h,color)


def side_lens(m, s, z):
    # Flush housing over the end window. The illuminated portion is a separate batch.
    group = "locklight_0" if s < 0 else "locklight_4"
    for depth, w, h, paint in [(3.008,.218,.104,0x235653),(3.013,.204,.091,0x111e22),
                                (3.016,.186,.073,0x362c2f)]:
        m.box(s*3,4.91-h,z-w,s*depth,4.91+h,z+w,paint,0,"shell")
    for i in range(9):
        a=z-.178+i*.040
        for x, color, layer, name in [(3.018,0x463d40 if i%2 else 0x3b3437,0,"shell"),
                                      (3.021,0xf53529,6,group),(3.023,0xff8974,6,group)]:
            h = .023 if x>3.022 else .060
            b,c=(a,a+.034) if s==1 else (a+.034,a)
            m.quad((s*x,4.91-h,b),(s*x,4.91+h,b),(s*x,4.91+h,c),(s*x,4.91-h,c),color,layer,name)


def portal(m,s,z,h,ident,group):
    gran=m.car_number==10
    cream, dark = lining(m), 0x581722 if m.car_number>=9 else 0xac876b
    # Preserve one continuous reflection over all four cuts around the moving glass.
    u,v,U,V=gran_panel(m,"lacquer") if gran else tile(m,"claret" if m.car_number>=9 else "ochre")
    if gran:
        gran_trim(m,s,z,h,group)
    else:
        glass_trim(m,s,z,h,group,(u,v,U,V))
    def enamel(a,b,y,t):
        dx=s*2.885
        uv=(u+(a/h+1)*.5*(U-u), v+(5.32-t)/3.32*(V-v),
            u+(b/h+1)*.5*(U-u), v+(5.32-y)/3.32*(V-v))
        m.quad((dx,y,z+a),(dx,y,z+b),(dx,t,z+b),(dx,t,z+a),uv,3,group)
    for sign in (-1,1):
        enamel(sign*.409,sign*(h-.024),3.687,4.847)
        if gran: continue
        a=z+sign*(h+.207)
        b=a+sign*(.43 if m.car_number==1 and z<2 else .655)
        m.quad((s*2.856,2.038,a),(s*2.856,2.038,b),(s*2.856,5.31,b),(s*2.856,5.31,a),
               finish(m,"walnut" if m.car_number>=9 else "ash"))
        m.quad((s*2.85,4.939,a),(s*2.85,4.939,b),(s*2.85,5.26,b),(s*2.85,5.26,a),finish(m,"return"))
    enamel(-h+.024,h-.024,2.179,3.687)
    enamel(-h+.024,h-.024,4.847,5.2)
    # Gutter, seal, radiused plug corners and yellow sill edge.
    m.box(2.998*s,5.357,z-h-.128,3.04*s,5.382,z+h+.128,0x097b73,7,"shell")
    m.box(2.916*s,2.014,z-h+.12,3.012*s,2.028,z+h-.12,0xf8bb34,7,"shell")
    for sign in (-1,1):
        for top,r,y,paint in [(1,.205,5.317,0x07988f),(-1,.143,2,0)]:
            for i in range(5):
                def arc(j,rad):
                    a=j*pi/10
                    return (s*3.003,y+top*(rad*sin(a)-r),z+sign*(h-r+rad*cos(a)))
                corner=(s*3.003,y,z+sign*h)
                p,q=arc(i,r),arc(i+1,r)
                m.quad(p,q,corner,corner,paint or 0xf0f2ee,7,"shell")
                m.quad(p,q,arc(i+1,r-.017),arc(i,r-.017),0x374246,0,"shell")
        t=z+sign*(h+.103)
        if gran:
            gran_post(m,s,t)
            continue
        # The tan upright has a long inset pocket. The bar sits in the pocket,
        # level with the rounded jamb, rather than floating over a dark stripe.
        for low,high in [(2.023,2.799),(4.24,5.225)]:
            m.box(s*2.689,low,t-.105,s*2.863,high,t+.105,cream)
        m.box(s*2.791,2.798,t-.105,s*2.862,4.241,t+.105,dark)
        for lip in (-1,1):
            m.box(s*2.689,2.798,t+lip*.079,s*2.797,4.241,t+lip*.105,cream)
            m.box(s*2.688,2.024,t+lip*.096,s*2.691,5.222,t+lip*.1,dark)
        for y in (2.834,4.204):
            m.rod((s*2.794,y,t),(s*2.701,y,t),.033,0x8e8173,sides=8)
        m.rod((s*2.7,2.83,t),(s*2.7,4.21,t),.026,0xdad1bf,sides=10)
        m.box(s*2.876,2.194,t-sign*.15,s*2.889,5.183,t-sign*.16,dark,3,group)
    for y in (() if gran else (2.479,4.31)):
        t=z+s*(h-.145)
        m.box(2.865*s,y,t-.081,2.888*s,y+.032,t+.081,0x766c61,3,group)
        m.box(2.861*s,y+.015,t-.072,2.865*s,y+.027,t+.018,0xd6cdbf,3,group)
    # Rounded valance. The optics, speaker, notice and pilot light stay put as the leaf moves.
    span=h+.23
    profile=[(2.316,5.798),(2.316,5.458),(2.326,5.351),(2.36,5.284),
             (2.416,5.24),(2.444,5.226),(2.879,5.226),(2.879,5.798),(2.316,5.798)]
    for (x,y),(xx,yy),color in zip(profile,profile[1:],
                    [0xe6e2d9,0xded9d1,0xd6cfc4,0xcfc6ba,0xccc4b7,0xc4bcb0,0xb9ad9b,0xe0d5c4]):
        m.quad((x*s,y,z-span),(x*s,y,z+span),(xx*s,yy,z+span),(xx*s,yy,z-span),color)
        for sign in (-1,1):
            t=z+sign*span
            c=(2.59*s,5.518,t)
            m.quad((x*s,y,t),(xx*s,yy,t),c,c,0xc9c1b5)
    t=z+s*.242
    m.box(2.301*s,5.499,t-.097,2.321*s,5.685,t+.097,0x262526)
    m.rod((s*2.301,5.594,t),(s*2.297,5.594,t),.058,0x111820,sides=10)
    m.rod((s*2.296,5.611,t-.018),(s*2.293,5.611,t-.018),.013,0x536677,sides=6)
    for i in range(-3,4):
        for j in range(-3,4):
            if i*i+j*j > 10: continue
            a=z+s*.485+.022*j
            y=5.59+.022*i
            m.quad((2.312*s,y,a),(2.312*s,y+.012,a),(2.312*s,y+.012,a+.012),(2.312*s,y,a+.012),0x847d72)
    label(m,(2.308*s,5.546,z-s*.347),(-s,0),.345,.236,"防犯カメラ","Security camera",0x574d45,size=(78,48))
    doorway_lamps(m,s,z,h,ident)
