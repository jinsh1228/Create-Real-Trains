"""J13 driver position. Keep the live surfaces aligned with the Java renderer."""
from math import cos, sin, radians
from PIL import Image, ImageDraw
from n700s_fittings import ALLOY, INK, SIDES, plate, pad

CONSOLE = 0x88949b
TRIM = 0x58636b
BEZEL = 0x303b44
FASCIA = 0xb9c2c4


def instrument(m,i):
    # Stepped recess with inset glass. Dynamic area is .970 x .594.
    tilt,yaw=radians(-30),radians(-12*i)
    def point(x,y,d):
        h,t=y*cos(tilt)-d*sin(tilt),y*sin(tilt)+d*cos(tilt)
        return i*1.156+x*cos(yaw)+t*sin(yaw),3.834+h,-16.92+abs(i)*.122-x*sin(yaw)+t*cos(yaw)
    def ring(w,h,z):
        return [point(x*w,y*h,z) for x,y in ((-1,-1),(1,-1),(1,1),(-1,1))]
    back=ring(.564,.367,-.126)
    m.quad(*back[::-1],BEZEL)
    for w,h,d,c in ((.564,.367,-.013,BEZEL),(.545,.349,.003,TRIM),
                    (.509,.315,.015,0x222932),(.495,.305,.017,0x0e1720)):
        front=ring(w,h,d)
        for j in range(4):
            m.quad(back[j-1],back[j],front[j],front[j-1],c)
        back=front
    m.quad(*back,0x0c151c)
    for side in SIDES:
        for t in SIDES:
            m.rod(point(side*.533,t*.327,.004),point(side*.533,t*.327,.012),.009,ALLOY,sides=6)
    for j in range(8):
        a=-.378+.108*j
        m.quad(point(a,-.344,.008),point(a+.072,-.344,.008),
               point(a+.072,-.322,.008),point(a,-.322,.008),0x7e929b if j<7 else 0x80be9a)


def round_gauges(m):
    # The pocket watch sits on the divider just to the right of the speed display.
    # Limit the bezel to the space between the two active LCD rectangles.
    for i,(x,y,z) in enumerate(((-1.735,3.77,-16.48),(.557,3.737,-16.815))):
        key=('n7-dial',i)
        if key not in m.atlas.rects:
            face,ink=('#edece6','#2e343a') if i else ('#19212c','#f8efd9')
            bitmap=Image.new('RGBA',(96,96),(0,0,0,0))
            g=ImageDraw.Draw(bitmap)
            g.ellipse((1,1,94,94),fill=face,outline='#839093',width=3)
            def at(r,d):
                return 48+r*cos(radians(d)),48+r*sin(radians(d))
            # Only the dial is baked. E5Instruments draws live hands on the two faces.
            if i:
                for j in range(60):
                    g.line([at(41,6*j),at(33 if j%5==0 else 38,6*j)],fill=ink,width=2 if j%5==0 else 1)
                for j in range(1,13):
                    g.text(at(28,j*30-90),str(j),font=m.atlas.font(11),anchor='mm',fill=ink)
            else:
                # Shared 0..1000 kPa scale, 276 degrees from lower left to lower right.
                for j in range(51):
                    d=132+j*276/50
                    g.line([at(41,d),at(33 if j%5==0 else 38,d)],fill=ink,width=2 if j%5==0 else 1)
                    if j%10==0:
                        g.text(at(26,d),str(j//5),font=m.atlas.font(10),anchor='mm',fill=ink)
                g.text((48,71),'×100',font=m.atlas.font(9),anchor='mm',fill=ink)
                g.text((48,82),'kPa',font=m.atlas.font(9),anchor='mm',fill=ink)
            g.ellipse((44,44,52,52),fill=ink)
            m.atlas.decal(key,bitmap)
        r=.054 if i else .087
        m.rod((x,y,z-(.068 if i else .155)),(x,y,z-.038),r,BEZEL,sides=16)
        for d,t,h,color in [(-.038,-.025,.006,0x737e87),(-.025,-.011,.005,0xd6d7d2),
                            (-.011,-.006,.003,0x646c73),(-.006,0,.002,0xebefea)]:
            m.rod((x,y,z+d),(x,y,z+t),r+h,color,sides=16)
        m.decal((x,y,z+.003),(2*r,0,0),(0,2*r,0),key,None,3)
        if i:
            m.rod((x,y+r,z-.009),(x,y+r+.02,z-.009),.012,0xd5d8d3,sides=8)
            for j in range(8):
                def bail(k):
                    a=radians(45*k)
                    return (x+.021*cos(a),y+r+.034+.016*sin(a),z-.013)
                m.rod(bail(j),bail(j+1),.003,ALLOY,sides=6)
    # The left bank projects towards the driver, clear of the curved side lining.
    m.box(-1.836,3.472,-16.638,-1.683,4.082,-16.596,BEZEL)
    m.box(-1.827,3.835,-16.597,-1.661,4.054,-16.585,0x1d2b31)
    for x in (-1.742,-1.681):
        m.box(x-.028,3.852,-16.587,x+.028,4.039,-16.581,0x679184)
        for j in range(6):
            m.box(x-.023,3.869+j*.029,-16.580,x-.005,3.875+j*.029,-16.576,0xb0c7bd)
    m.box(-1.82,3.887,-16.583,-1.768,3.978,-16.576,0xe88e37,6)
    for z,r,tint,layer in [(-16.969,.046,0x212728,3),(-16.96,.038,0xe5891a,6),
                           (-16.955,.032,0xffce22,6),(-16.951,.022,0xffeb59,6)]:
        m.rod((.564,3.987,z-.055),(.564,3.987,z),r,tint,layer,sides=12)
    # Separate dark escutcheon below the display, five grey rotary selectors
    # with collars and indexing marks. The car-count plate is clear of the clip.
    m.box(-.665,3.479,-16.716,.596,3.565,-16.615,0x222b31)
    m.box(-.31,3.481,-16.62,.572,3.571,-16.602,0x414849)
    for j,x in enumerate((-.567,-.391,-.171,.045,.486)):
        z=-16.614 if j<2 else -16.601
        for d,w,tint in [(.018,.038,0x181e22),(.027,.033,0x838988),
                         (.053,.029,0xbcc0b9),(.056,.023,0xd2d2c8)]:
            m.rod((x,3.523,z),(x,3.523,z+d),w,tint,sides=10)
        m.box(x-.003,3.532,z+.055,x+.003,3.551,z+.058,0x4c5353)
        for dx in (-.029,0,.029):
            m.box(x+dx-.003,3.558,z,x+dx+.003,3.564,z+.003,0xdedbc7)
    m.box(.185,3.48,-16.609,.384,3.568,-16.591,0x8a9291)
    plate(m,(.285,3.525,-16.589),(0,1),.19,.08,'16 両',bg=0x274d43,size=(72,30))


def handle(m,side):
    x=.48 if side>0 else -1.198
    t=-16.22
    g='cab_handle' if side>0 else 'cab_brake'
    m.box(x-.206,3.45,t-.224,x+.206,3.498,t+.137,BEZEL)
    m.box(x-.065,3.495,t-.201,x+.065,3.506,t+.11,0x151e23)
    for i in range(8):
        z=t+.09-i*.039
        m.box(x+side*.088,3.499,z,x+side*(.165 if i%2 else .144),3.505,z+.008,
              (0xe4ad57 if side>0 else 0xe76e58) if i==7 else 0xd6dad2)
    m.rod((x-.094,3.51,t),(x+.094,3.51,t),.045,TRIM,3,g,10)
    if side<0:
        # Bright transverse brake lever with a black end grip.
        m.rod((x-.116,3.51,t),(x-.116,3.648,t),.036,0x949fa6,3,g,10)
        m.rod((x-.116,3.586,t),(x-.116,3.65,t),.049,0x343e41,3,g,10)
        m.rod((x-.122,3.638,t),(x+.18,3.638,t),.032,0xc8cccf,3,g,12)
        m.rod((x-.061,3.638,t),(x+.192,3.638,t),.046,0x252a2d,3,g,12)
        m.rod((x+.192,3.638,t),(x+.209,3.638,t),.039,0x8a8f89,3,g,10)
    else:
        m.rod((x,3.51,t),(x,3.672,t),.034,ALLOY,3,g,10)
        m.rod((x,3.607,t),(x,3.679,t),.049,BEZEL,3,g,10)
        m.rod((x-.117,3.678,t),(x+.117,3.678,t),.048,0x1e272e,3,g,12)
        for s in SIDES:
            m.rod((x+s*.117,3.678,t),(x+s*.128,3.678,t),.042,0x9b9f9a,3,g,10)
        # Shorter black lever to the right of the moving power grip.
        a=x+.348
        m.box(a-.069,3.476,t-.2,a+.069,3.498,t+.132,0x434e54)
        m.box(a-.036,3.498,t-.184,a+.036,3.502,t+.119,0x11191f)
        m.rod((a,3.499,t),(a,3.615,t-.033),.025,0x242a30,sides=10)
        m.rod((a-.06,3.616,t-.033),(a+.067,3.616,t-.033),.037,0x202529,sides=10)
        m.rod((a+.067,3.616,t-.033),(a+.07,3.616,t-.033),.018,0x315e83,sides=8)
    plate(m,(x,3.378,-16.048),(0,1),.436,.107,'主幹制御器' if side>0 else 'ブレーキ',
          bg=BEZEL,size=(98,26))


def cab(m):
    # Raised driving platform, two anti-slip steps and a visor below the glazing seal.
    m.box(-2.793,1.831,-12.51,2.793,2.002,-10.655,0x69737b)
    m.box(-2.477,1.982,-12.71,2.477,2.132,-12.205,0x69737b)
    m.box(-2.445,2.123,-12.26,2.445,2.138,-12.216,0xdec892)
    for s in SIDES:
        m.quad((0,2.258,-17.56),(s*1.995,2.258,-17.56),
               (s*2.674,2.258,-12.50),(0,2.258,-12.50),0x676e76)
        m.box(0,2.009,-12.572,s*2.674,2.259,-12.501,0x6c767f)
        m.box(0,2.251,-12.554,s*2.566,2.263,-12.51,0xe2c889)
        arc=((.78,5.145,-16.44),(1.16,5.35,-15.50),(1.35,5.50,-14.0),
             (1.419,5.672,-12.50),(1.584,5.749,-10.655))
        for (x0,y0,z0),(x1,y1,z1) in zip(arc,arc[1:]):
            m.quad((0,y0,z0),(s*x0,y0,z0),(s*x1,y1,z1),(0,y1,z1),0xa8afb1)
            m.quad((s*x0,y0,z0),(s*x0,y0-.064,z0),
                   (s*x1,y1-.064,z1),(s*x1,y1,z1),0x848f97)
        m.quad((s*1.418,5.57,-12.50),(s*2.367,5.116,-12.50),
               (s*2.709,5.14,-10.655),(s*1.58,5.644,-10.655),0xbcc1c2)
        m.rod((s*1.73,2.48,-10.836),(s*1.73,4.71,-10.836),.039,ALLOY)
        # Fold-up auxiliary seating and speaker grille.
        m.box(s*1.396,2.302,-15.721,s*1.469,3.512,-13.214,CONSOLE)
        m.box(s*1.118,3.034,-14.821,s*1.469,3.202,-14.145,0x4b6275)
        m.box(s*1.384,3.199,-14.821,s*1.469,3.929,-14.145,0x435b70)
        m.box(s*1.318,3.277,-10.844,s*1.642,4.013,-10.762,0x7e898d)
        for i in range(9):
            m.box(s*1.364,3.474+i*.043,-10.852,s*1.601,3.492+i*.043,-10.836,TRIM)
    m.box(-.744,5.479,-13.232,.744,5.59,-12.802,TRIM)
    m.box(-.689,5.475,-13.193,.689,5.495,-12.860,0xfff5dc,6)
    m.box(-.766,5.125,-16.453,.766,5.143,-16.189,0x404e5a)
    m.box(-.749,5.109,-16.272,.749,5.139,-16.178,0x16232a)
    plate(m,(.562,5.139,-16.097),(0,1),.361,.097,'J13',bg=0x344048,size=(86,28))
    # Driver seat, striped seat cover and footwell.
    m.box(-1.49,2.27,-16.115,.39,2.52,-14.797,0x50575c)
    m.box(-1.439,2.512,-14.824,.322,2.526,-14.795,0xe6d4a0)
    m.box(-.957,2.522,-15.811,-.163,2.593,-15.061,BEZEL)
    m.rod((-.56,2.583,-15.45),(-.56,3.174,-15.45),.162,TRIM,sides=10)
    m.box(-1.02,3.147,-15.89,-.10,3.305,-15.03,0x506275)
    pad(m,-.56,-15.45,.455,3.151,4.377,.301,.478,.14,'standard','shell')
    pad(m,-.56,-15.45,.335,4.35,4.65,.368,.572,.042,'standard','head')
    for j in range(13):
        m.box(-.933,3.364+j*.071,-14.949+j*.008,-.187,3.375+j*.071,-14.937+j*.008,0x99a2a6)
    for s in SIDES:
        a=-.56+s*.49
        m.box(a-.047,3.377,-15.619,a+.047,3.472,-15.055,0x404a54)
        m.box(a-.042,3.187,-15.243,a+.042,3.392,-15.097,TRIM)
        m.box(-.56+s*.12,2.524,-16.097,-.56+s*.402,2.563,-15.97,BEZEL)
    # Width follows the narrow cab glazing. Scale before calculating face normals.
    desk = type(m)(m.atlas)
    console(desk)
    for (group,layer), faces in desk.groups.items():
        for points, normal, color in faces:
            m.quad(*((x*.81,y,z) for x,y,z in points),color,layer,group)


def working_sheet(m):
    """Printed diagram under the clip. Station names illustrate the route, no live times."""
    key=('n7-cab','route-sheet')
    if key not in m.atlas.rects:
        sheet=Image.new('RGB',(226,162),'#fdfcf4')
        pen=ImageDraw.Draw(sheet)
        pen.text((9,4),'N700S',font=m.atlas.font(10),fill='#273240')
        pen.text((86,4),'乗務行路表',font=m.atlas.font(11),fill='#273240')
        pen.text((191,4),'J13',font=m.atlas.font(10),fill='#273240')
        stations=('東京','品川','新横浜','名古屋','京都','新大阪','新神戸','岡山','広島','小倉','博多')
        for i,station in enumerate(stations):
            y=21+i*12
            if i in (3,5,8):
                pen.rectangle((4,y,220,y+11),fill='#f8df47')
            pen.text((11,y-1),station,font=m.atlas.font(10),fill='#343a40')
            for x in (66,105,144,182):
                pen.line((x,y+6,x+11+((x+i)%3)*3,y+6),fill='#8a8b86')
            pen.line((5,y,219,y),fill='#8a9291')
        pen.line((5,153,219,153),fill='#5e6a6f')
        for x in (5,54,93,132,171,219):
            pen.line((x,21,x,153),fill='#697279')
        m.atlas.decal(key,sheet)
    m.box(-.783,3.477,-16.536,.126,3.485,-16.091,0x5b6061)
    m.box(-.756,3.485,-16.53,.104,3.492,-16.103,0xd2d1c6)
    m.decal((-.326,3.494,-16.319),(.86,0,0),(0,0,-.422),key,None)
    for side in SIDES:
        x=-.326+side*.417
        m.box(x-.027,3.49,-16.517,x+.027,3.504,-16.448,0x393e42)
        m.rod((x-.029,3.508,-16.477),(x+.029,3.508,-16.477),.01,ALLOY,sides=8)
    m.box(-.705,3.496,-16.115,-.03,3.509,-16.095,0x42484a)
    m.rod((-.697,3.515,-16.106),(-.121,3.515,-16.106),.009,0x252d32,sides=8)
    m.rod((-.121,3.515,-16.106),(-.064,3.515,-16.106),.009,ALLOY,sides=8)


def console(m):
    # Pale grey console, dark overhang, and three sloping panels.
    m.box(-1.808,2.265,-17.553,1.808,3.485,-16.593,0x737e83)
    m.box(-1.813,3.256,-17.467,1.813,3.471,-16.056,CONSOLE)
    m.box(-1.809,3.459,-17.456,1.809,3.478,-16.075,FASCIA)
    m.box(-1.816,3.475,-17.558,1.816,4.041,-17.156,0x313e48)
    m.box(-1.718,4.005,-17.38,1.718,4.15,-17.069,BEZEL)
    m.box(-1.728,4.122,-17.321,1.728,4.174,-16.982,0x49535e)
    for j in (-1,0,1):
        instrument(m,j)
    round_gauges(m)
    for s in SIDES:
        handle(m,s)
        m.box(s*1.299,2.337,-16.633,s*2.045,3.295,-16.108,CONSOLE)
        for j in range(9):
            m.box(s*1.399,2.577+j*.046,-16.108,s*1.949,2.597+j*.046,-16.094,TRIM)
    working_sheet(m)
    for row in range(2):
        for j in range(5):
            a=.99+j*.123
            d=-16.415+row*.186
            m.box(a-.056,3.478,d-.067,a+.056,3.519,d+.067,BEZEL)
            m.box(a-.038,3.519,d-.044,a+.038,3.552,d+.044,
                  (0xb8bdba,0x829888,0xe4c077,0xcd725d,0x8eacb8)[(j+row)%5])
    plate(m,(1.124,3.373,-16.051),(0,1),.762,.093,'灯具   ワイパー   確認   復帰',size=(193,24))
    plate(m,(-.326,3.372,-16.051),(0,1),.483,.117,'N700S   J13',size=(106,28))
    m.rod((-1.746,3.48,-16.32),(-1.746,3.573,-16.32),.129,0xe2c588,sides=12)
    m.rod((-1.746,3.573,-16.32),(-1.746,3.634,-16.32),.09,0xba3825,sides=12)
    plate(m,(-1.742,3.372,-16.051),(0,1),.297,.113,'非常',bg=0xad3d33,size=(56,24))
    m.box(1.565,3.475,-16.765,1.935,3.556,-16.133,BEZEL)
    m.rod((1.754,3.69,-16.7),(1.754,3.69,-16.209),.055,0x262f36)
    for z in (-16.7,-16.209):
        m.box(1.634,3.55,z-.082,1.869,3.718,z+.082,0x343c44)
    plate(m,(1.752,3.375,-16.051),(0,1),.427,.112,'列車無線',bg=INK,size=(81,24))
