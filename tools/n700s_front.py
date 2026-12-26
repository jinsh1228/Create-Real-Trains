"""J13 dual-wing fairing, canopy and low-set compound LED units.
All profiles are fitted to reference views in docs/n700s-exterior.md.
Local +Y goes up from the rails. The body meets the saloon at START.
"""
from bisect import bisect_right
from functools import lru_cache
import math

from e5_mesh import add, mul, sub

WHITE, BLUE = 0xEFF1F4, 0x173572
LOW, LIP, SEAL = 0x777A83, 0x525C69, 0x14202A
START = -12.18
# z, half beam, belly, grey/white split, outside shoulder, wing root, crown,
# transverse location of crown break, outside wing edge.
# The radii at the very front are resolved separately from the side curvature.
PROFILE = (
    (-25.94,0,1.53,1.530,1.530,1.530,1.530,0,0),
    (-25.916,.245,1.289,1.530,1.647,1.775,1.850,.072,.154),
    (-25.85,.638,1.105,1.529,1.824,1.97,2.088,.214,.401),
    (-25.73,1.075,.918,1.528,1.98,2.104,2.321,.384,.715),
    (-25.56,1.435,.766,1.525,2.085,2.231,2.527,.555,.937),
    (-25.32,1.737,.644,1.524,2.202,2.353,2.687,.693,1.184),
    (-24.96,1.996,.538,1.522,2.291,2.486,2.829,.832,1.334),
    (-24.44,2.205,.451,1.519,2.413,2.635,2.985,.934,1.445),
    (-23.78,2.384,.389,1.518,2.559,2.788,3.134,.982,1.554),
    (-22.94,2.524,.344,1.516,2.717,2.965,3.310,1.006,1.651),
    (-21.69,2.681,.295,1.514,2.909,3.172,3.527,.99,1.817),
    (-20.28,2.805,.251,1.514,3.071,3.399,3.789,.938,1.983),
    (-19.25,2.861,.232,1.514,3.183,3.566,4.19,.865,2.094),
    (-18.42,2.898,.239,1.514,3.262,3.711,4.516,.865,2.197),
    (-17.16,2.942,.265,1.514,3.403,3.856,5.011,.865,2.311),
    (-16.55,2.962,.282,1.514,3.475,3.932,5.25,.865,2.377),
    (-15.68,2.984,.321,1.514,3.686,4.126,5.538,1.138,2.445),
    (-14.69,2.996,.361,1.514,4.084,4.482,5.660,1.486,2.536),
    (-13.41,3.000,.380,1.514,4.821,5.032,5.747,1.820,2.677),
    (START,3.000,.380,1.514,5.32,5.565,5.832,1.97,2.803),
)
_KNOTS = tuple(p[0] for p in PROFILE)


def slopes(col):
    h = [b[0] - a[0] for a, b in zip(PROFILE, PROFILE[1:])]
    d = [(b[col] - a[col]) / dz for a, b, dz in zip(PROFILE, PROFILE[1:], h)]
    m = [d[0]]
    for i, (a, b) in enumerate(zip(d, d[1:])):
        p, q = 2*h[i+1]+h[i], h[i+1]+2*h[i]
        m.append(0 if a*b <= 0 else (p+q)/(p/a+q/b))
    return m + [0.]


_TANGENTS = {i: slopes(i) for i in range(1, len(PROFILE[0]))}


@lru_cache(None)
def profile(z):
    k = min(len(PROFILE)-2, max(0, bisect_right(_KNOTS, z)-1))
    a, b = PROFILE[k:k+2]
    h = b[0]-a[0]
    t = (z-a[0])/h
    return tuple(a[i] + (b[i]-a[i])*t*t*(3-2*t)
                 + h*t*(1-t)*((1-t)*m[k] - t*m[k+1]) for i,m in _TANGENTS.items())


def blend(t):
    t = min(1,max(0,t))
    return t*t*(3-2*t)


def lerp(a,b,t):
    return add(a, mul(sub(b,a), t))


def pane(x,z):
    return 4.19 + (1.06/2.70)*(z+19.25) - .062*(x/.865)**2


def wing_trough(z):
    return blend((z+25.565)/1.55)*(1-blend((z+21.45)/1.85))


def crown(z,u):
    w,_,_,_,wing,top,r,_=profile(z)
    canopy=blend((z+21.7)/2.45)*(1-blend((z+16.55)/1.84))
    if -19.25<=z<=-16.55:
        top=pane(0,z)
    # The nose has a single knife-edge down its centre, then two low channels
    # and broad outboard shoulders. Each half keeps its own normals at X=0.
    ridge=blend((z+25.94)/.675)*(1-blend((z+22.85)/3.60))
    groove=(.130*(1-math.cos(u*math.pi))*.5+.169*u)*ridge
    radius=.026667*canopy+.091*(1-canopy)*min(w/1.45,1)*(1-ridge)
    # Forehead of the fairing wraps into a vertical, knife-edged centreline.
    return r*u,top-radius*u*u-groove-.136*wing_trough(z)*blend(u),z+.09*canopy*u*u


def arch(z):
    # Upper side glass rises above the flat upper edge of the front pane.
    if z<=-16.55:
        return crown(z,1)
    t=min(1,(z+16.55)/.87)
    q=math.sqrt(max(0,1-t*t))
    x,y,h=crown(z,1)
    # Lying in the painted canopy tangent, the D-shaped rear quarter light
    # has a radiused rear edge but no ridge breaking the roof silhouette.
    return x+(1.556-x)*(.36*t+.64*(1-q)), y-(crown(-15.68,1)[1]-4.69)*(1-q)**1.24,h


def side_base(z):
    t=min(1,max(0,(z+19.25)/3.57))
    return (.865+.691*(1-(1-t)**2.55),
            4.16333+.183*t+.344*(1-math.sqrt(max(0,1-t**4))), crown(z,1)[2])


def lower_section(w,split,bottom,z,lead=False):
    # Pulled-in front apron, long oblique mid-body sill, tighter wheel cutouts.
    truck=blend((z+18.85)/2.51) if lead and z<START else max(0,min(1,(3.91-abs(abs(z)-15.4))/.38))
    front=1-blend((z+22.4)/3.20) if lead else 0
    bottom+=((.625 if lead and z<0 else .913)-bottom)*truck
    # Wrap the same curved lower lip back underneath the pressure vessel
    # across its full width, rather than fanning the belly out from one point.
    fore=1-blend((z+25.94)/5.74) if lead else 0
    depth=split-min(bottom,.393) if z<-23.78 else split-bottom
    taper=min(1,w/1.78)
    inset=(.636-.207*truck-.113*front)*taper
    out=[(w,split,z)]
    for u,t,dz in ((.062,.207,.033),(.217,.478,.177),(.478,.751,.609),(.77,.936,1.511),(1.,1.,2.15)):
        x=w-inset*((1-front)*(.53*t+.47*u)+front*u)
        out.append((x,split-t*depth,z+fore*dz))
    out.append((0,split-depth,z+fore*2.15))
    return out


@lru_cache(None)
def section(z):
    w,bottom,split,shoulder,wing,top,r,edge=profile(z)
    crown_edge=crown(z,1)
    h=crown_edge[2]
    if z < -19.25:
        cap=middle=crown_edge
    elif z <= -15.68:
        cap,middle=arch(z),side_base(z)
    else:
        t=(z+15.68)/(START+15.68)
        f=t*(1.52-.52*t)
        cap=lerp((1.556,4.69,h),(2.53,5.695,z),f)
        middle=lerp((1.556,4.69,h),(2.692,5.642,z),f)
    between=lerp(crown_edge,cap,.55)
    between=add(between,(0,.222*(crown_edge[1]-cap[1]),0))
    # Roll the shoulder into the widest point of the nose. Use one arc right
    # up to the centre so there is neither a flat front plate nor a pinch.
    fore=1-blend((z+25.94)/2.84)
    lower=(edge,wing,h)
    strip=[crown(z,u/12) for u in range(13)]+[between,cap,middle,lower]
    # The shoulder wraps up around a shallow channel on either side of the
    # centre ridge. Three extra rings keep the fillet away from the lamps.
    trough=wing_trough(z)
    if trough>0:
        for i in range(1,4):
            u=.25*i
            offset=(blend(u)-u)*(wing-crown_edge[1])-.018*trough*4*u*(1-u)
            strip[12+i]=add(lerp(crown_edge,lower,u),(0,offset,0))
    for u,v in ((.20,.038),(.405,.091),(.59,.175),(.76,.310),(.89,.494),(.97,.737),(1.,1.)):
        yy=wing-(wing-shoulder)*v
        roll=math.sqrt(max(0,1-u*u))**.82
        yy+=(split+(.105+.895*roll)*(wing-split)-yy)*fore
        strip.append((edge+(w-edge)*u,yy,h+(z-h)*u))
    skin=strip+lower_section(w,split,bottom,z,True)
    # Tighten the radius at the centre of the cap and feather its shoulders
    # back into the cheek before the front edge of the light housings.
    tuck=.105*blend((z+25.94)/.15)*(1-blend((z+25.59)/.563))
    if tuck:
        skin=[(x,y,h+tuck*(1-math.exp(-x/.38))) for x,y,h in skin]
    return skin


def signed(v,side):
    return (side*v[0],v[1],v[2])


def loft(m,a,b,side,color,layer=7,group="shell"):
    verts = [signed(v,side) for v in (a[0],b[0],b[1],a[1])]
    m.quad(*(verts if side>0 else verts[::-1]),color,layer,group)


# Front and intermediate fairings are removed by hand in succession.
# N700S J-set, Mishima training, Nov 2021, and Hamamatsu workshop:
# https://news.mynavi.jp/article/20211121-tokaidoshinkansen/
# https://locipo.jp/media/travel/entry-1633.html
JOIN=-24.90
CHEEK=-24.50
CAP="n700s_cap"
COLLAR="n700s_collar"
RECESS="n700s_recess"
DRAWBAR="n700s_coupler"


def cap_datum(p):
    return p[1]-(1.978-.451*(p[0]/profile(CHEEK)[0])**2)


def joint(y):
    """Upper lip projects over the recess, while the cheek retreats at mid-height."""
    return CHEEK-.40*blend((y-1.60)/.92)-.27*blend((1.60-y)/1.11)


def split_panel(pts,datum,curved=False):
    """Split a loft face at an existing seam, sharing all new vertices."""
    low,high=[],[]
    a=pts[-1]
    qa=datum(a)
    for b in pts:
        qb=datum(b)
        if qa*qb<0:
            if curved:
                # The underside turns aft; interpolating just the signed distances
                # produces a kink on those longer faces. Find the true crossing.
                lo,hi=0.,1.
                for _ in range(20):
                    t=(lo+hi)*.5
                    if datum(lerp(a,b,t))*qa>0:
                        lo=t
                    else:
                        hi=t
                p=lerp(a,b,(lo+hi)*.5)
            else:
                p=lerp(a,b,qa/(qa-qb))
            low.append(p)
            high.append(p)
        if qb<=0:
            low.append(b)
        if qb>=0:
            high.append(b)
        a,qa=b,qb
    return low,high


def panel_parts(m,pts,side,color,group,rim):
    def write(poly,name):
        seq=[signed(v,side) for v in poly]
        if side<0:
            seq.reverse()
        for i in range(1,len(seq)-1,2):
            m.quad(seq[0],seq[i],seq[i+1],seq[min(i+2,len(seq)-1)],color,7,name)
    loose,fixed=split_panel(pts,lambda p:p[2]-joint(p[1]),curved=True)
    # Insert the same cut vertices in the removable skin and the fixed edge.
    # The apron already turns aft, so its longitudinal section cannot be used
    # as a substitute for the actual surface intersection.
    for x,y,z in set(fixed).intersection(loose):
        rim[round(x,4),round(y,4)]=(x,y,z)
    write(fixed,group)
    low,high=split_panel(loose,cap_datum) if loose else ([],[])
    write(low,CAP)
    write(high,COLLAR)


def rescue_frame(m,rim,side):
    # Project the frame onto the actual cut in the lower apron. At the
    # floor the lip turns rearwards; the cut is not a circular cylinder.
    ring=sorted(rim.values(),key=lambda p:math.atan2(p[0],p[1]-1.53))
    def inner(p):
        x,y,z=p
        f=blend((y-1.6)/.69)
        shoulder=blend((x-.32)/.14)*(1-blend((x-.52)/.45))
        h=y-(y-1.53)*.082-(.052+.113*shoulder)*f
        return x*.947,h,z+.018
    def edge(p):
        x,y,z=inner(p)
        a=lerp(p,(x,y,z),.16)
        b=lerp(p,(x,y,z),.23)
        c=lerp(p,(x,y,z),.94)
        return [p,add(a,(0,0,-.012)),add(b,(0,0,-.014)),add(c,(0,0,-.012)),
                (x,y,z),(x*.981,1.53+(y-1.53)*.974,z+.115),
                (x*.948,1.53+(y-1.53)*.942,z+.314),
                (x*.89,1.53+(y-1.53)*.893,-23.49),(0,1.53,-23.49)]
    for a,b in zip(ring,ring[1:]):
        A,B=edge(a),edge(b)
        trim=0xE5E7EA if a[1]>1.52 else 0x747E86
        for j,c in enumerate((0x202932,0x4A545B,trim,0x9CA4AE,0x424C54,0x272D35,0x192027,0x12171B)):
            q=[signed(p,side) for p in (A[j],B[j],B[j+1],A[j+1])]
            m.quad(*(q if side>0 else q[::-1]),c,0,RECESS)
    # Marked fasteners and catches following the ivory upper rim.
    upper=sorted(p for p in ring if p[1]>2.35)
    for i,x in enumerate((.43,.61,.86,1.027,1.224,1.477)):
        j=bisect_right([p[0] for p in upper],x)
        a,b=upper[j-1],upper[j]
        p=lerp(a,b,(x-a[0])/(b[0]-a[0]))
        _,y,z=lerp(p,inner(p),.55)
        x*=side*.971
        if i in (1,2,4):
            c=0xC7432B if i==1 else 0x4E8EC9 if i==2 else 0xE1AC33
            m.box(x-.041,y-.015,z-.021,x+.041,y+.015,z-.011,c,0,RECESS)
        else:
            m.rod((x,y,z-.012),(x,y,z-.028),.036,0x848D95,0,RECESS,10)
            m.rod((x,y,z-.028),(x,y,z-.034),.021,0x242932,0,RECESS,8)
    bottom=sorted(p for p in ring if p[1]<1.02)
    for off in (1.631,1.054):
        j=bisect_right([p[0] for p in bottom],off)
        a,b=bottom[j-1],bottom[j]
        p=lerp(a,b,(off-a[0])/(b[0]-a[0]))
        x,y,z=lerp(p,inner(p),.56)
        x*=side
        m.box(x-.069,y-.036,z-.004,x+.069,y+.036,z+.042,0xA5B0B8,0,RECESS)
        m.rod((x,y,z-.004),(x,y,z-.010),.021,0x22292D,0,RECESS,8)


def surface(m,side):
    substeps=sorted(set(round(a+(b-a)*j/steps,7) for a,b in zip(_KNOTS,_KNOTS[1:])
                         for steps in [max(3,math.ceil((b-a)/.171))]
                         for j in range(steps)) | {START,-19.31,-18.93,-15.69,-15.72,-15.77,-15.85,
                                                  -16.535,-16.496,-16.42,JOIN,CHEEK,-21.10,-17.55})
    rim={}
    prev=section(substeps[0])
    for start,z in zip(substeps,substeps[1:]):
        end=section(z)
        for k in range(len(end)-1):
            if k<12 and -19.25<=start and z<=-16.55:
                layer,group,color=1,"windshield",SEAL
            elif k==14 and -19.25<=start and z<=-15.68:
                # Laminate bows out a little between the seal and the wide
                # pillar, fading to the exact sill line at either end.
                def bowed(row):
                    a,b=row[14:16]
                    dx,dy=b[0]-a[0],a[1]-b[1]
                    return [add(lerp(a,b,u),(.171*dy*u*(1-u),.171*dx*u*(1-u),0))
                            for u in (0,.2,.4,.6,.8,1)]
                front_glass,rear_glass=bowed(prev),bowed(end)
                for j in range(5):
                    loft(m,front_glass[j:j+2],rear_glass[j:j+2],side,SEAL,1,"cabside")
                continue
            else:
                group="shell" if side>0 or z>-19.25 else "ridge"
                layer,color=7,WHITE
                if k>=24:
                    color=(LOW,0x70757F,0x686E79,0x606774,0x525B68,0x3F4753)[k-24]
            if start<CHEEK:
                pieces=4 if 22<=k<=27 and z>=-25.85 else 1
                for v in range(pieces):
                    a,b=v/pieces,(v+1)/pieces
                    def at(row,t):
                        return lerp(row[k],row[k+1],t)
                    panel_parts(m,(at(prev,a),at(end,a),at(end,b),at(prev,b)),side,color,group,rim)
            else:
                loft(m,prev[k:k+2],end[k:k+2],side,color,layer,group)
        prev=end
    rescue_frame(m,rim,side)

    def line(points,radius,color,group="shell",layer=0):
        seq=[signed(p,side) for p in points]
        for p,q in zip(seq,seq[1:]):
            if math.dist(p,q)>.003:
                m.rod(p,q,radius,color,layer,group,6)
    grey=0x556070
    for z in (-19.25,-16.55):
        line(section(z)[:13],.038,grey)
    values=[z for z in substeps if -19.25<=z<=-15.68]
    line([side_base(z) for z in values],.043,grey)
    line([arch(z) for z in values if z>=-16.55],.044,grey)
    # Flush broad grey separators around the smaller forward windscreen.
    for a,b in zip(values,values[1:]):
        if b<=-16.55:
            def surround(z):
                x,y,h=arch(z)
                return [(x-.080,y+.009,h-.018),(x+.073,y+.006,h-.02)]
            loft(m,surround(a),surround(b),side,grey,0,"shell")
            if b>-19.15:
                line([add(arch(z),(-.078,.006,-.018)) for z in (a,b)],.009,0x293545)
    # Fairing inspection seams, with the join returning down the cheek.
    seam=0xBBC3CF
    border=sorted(rim.values(),key=lambda p:math.atan2(p[0],p[1]-1.53))
    line([p for p in border if p[1]>1.515],.0055,seam)
    # The faint lower join curls around the cap and terminates at the skirt.
    # Intersect each loft ring with the same quadratic datum so the line
    # follows the curved centreline and the near-vertical sides alike.
    lip=[]
    for z in [-25.94+i*(CHEEK+25.94)/100 for i in range(101)]:
        row=section(z)
        for a,b in zip(row[:24],row[1:25]):
            f,g=cap_datum(a),cap_datum(b)
            if f>=0>g:
                lip.append(add(lerp(a,b,f/(f-g)),(.001,0,-.001)))
                break
    lo,hi=-25.94,-25.73
    for _ in range(20):
        c=(lo+hi)*.5
        if crown(c,0)[1]<1.978:
            lo=c
        else:
            hi=c
    line([(0,1.978,hi-.001)]+lip,.004,seam,CAP)
    line([(profile(z)[0],1.541,z) for z in substeps if CHEEK<=z<=-22.94],.006,seam)
    line([(profile(z)[0],1.529,z) for z in substeps if -22.94<=z<=START],.007,0x7F8994)
    # Fasteners and narrow joints in the detachable forward fairing panels.
    # Use the same sections as the shell so the lines wrap below the lip.
    for z in (-21.69,-18.93,-16.70,-14.10):
        ring=section(z)
        line([add(p,(.004,-.002,0)) for p in ring[24:29]],.006,0x505A67)
        for x,y,h in ring[25:28:2]:
            m.rod((side*(x+.004),y,h),(side*(x+.012),y,h),.013,0x929BA7,0,"shell",6)
    line([add(section(z)[26],(.004,-.001,0)) for z in substeps if -21.69<=z<=-18.93],
         .006,0x606872)
    # Project the blue dart onto the widening shoulder instead of floating it
    # over a tangent plane. It ends in a hairline at the front.
    def blue(z,y):
        ring=section(z)
        for a,b in zip(ring[15:24],ring[16:25]):
            if a[1]>=y>=b[1] and a[1]>b[1]:
                return add(lerp(a,b,(y-a[1])/(b[1]-a[1])),(.013,.013,0))
        return (profile(z)[0]+.005,y,z)
    samples=[z for z in substeps if z>=-21.10]
    for a,b in zip(samples,samples[1:]):
        def edges(z):
            t=min(1,(z+21.10)/7.17)
            u=max(0,(z+13.93)/3.34)
            top=3.259+.685*t-.344*u
            base=3.259+.341*(z+21.10)/10.51
            return [blue(z,top+(base-top)*j/12) for j in range(13)]
        left,right=edges(a),edges(b)
        for j in range(12):
            loft(m,left[j:j+2],right[j:j+2],side,BLUE,7,"dart")
    zs=[z for z in substeps if z>=-13.01]
    for a,b in zip(zs,zs[1:]):
        def lower_tip(z):
            t=(z+13.01)/(START+13.01)
            return [(profile(z)[0]+.006,3.499+.026*t,z),(profile(z)[0]+.006,3.499-.119*t,z)]
        loft(m,lower_tip(a),lower_tip(b),side,BLUE,7,"dart")
    # Cabin liner below the side glass and the front console extension.
    zs=[z for z in substeps if z>=-17.55]
    for a,b in zip(zs,zs[1:]):
        def wall(z):
            x,y,h=section(z)[15]
            return [(x-.044,y-.027,h),(max(1.614,x-.039),2.231,h)]
        loft(m,wall(a)[::-1],wall(b)[::-1],side,0xA3ADB4,3,"cabin")
        loft(m,[section(a)[15],wall(a)[0]],[section(b)[15],wall(b)[0]],side,0x535F69,3,"cabin")
    for y,material in ((4.04,0x394750),(3.835,0x495962)):
        m.quad((0,y,-19.02),(side*.892,y,-19.02),(side*1.47,y,-17.55),
               (0,y,-17.55),material,3,"dashboard")
    m.quad((side*.892,3.835,-19.02),(side*.892,4.04,-19.02),
           (side*1.47,4.04,-17.55),(side*1.47,3.835,-17.55),0x455361,3,"dashboard")


def blade(m):
    # A single centrally hinged arm parks obliquely in front of the right pane.
    xs=(0,.11,.20,.28,.355,.425,.491,.56,.622)
    zs=(-19.28,-19.17,-19.03,-18.87,-18.70,-18.53,-18.36,-18.19,-18.02)
    points=[(x,pane(x,z)+.032,z-.018) for x,z in zip(xs,zs)]
    for a,b in zip(points,points[1:]):
        m.rod(a,b,.021,0x111B21,0,"n700s_wiper",6)
    arm=add(points[6],(-.112,.035,0))
    m.rod(arm,add(points[0],(0,.039,0)),.016,0x2C383E,0,"n700s_wiper",6)
    m.rod(arm,points[6],.016,0x67777E,0,"n700s_wiper",6)
    m.rod(add(points[0],(0,-.042,0)),add(points[0],(0,.073,0)),.042,0x3C4853,0,"shell",10)


def lamp(m, side):
    # J-series unit as seen in the Koito interim report, 2020, p. 3.
    # All the reflectors follow the changing pitch of the wing. The dark-off
    # state is an actual silver lens behind the switchable luminous faces.
    def point(x,z,lift):
        row=section(z)[14:24]
        k=max(0,min(len(row)-2,bisect_right([p[0] for p in row],x)-1))
        a,b=row[k:k+2]
        y=a[1]+(b[1]-a[1])*(x-a[0])/(b[0]-a[0])
        return side*x,y+lift,z

    def shape(t,u,lift):
        # The inboard tip tapers into the cover seam. The opposite end
        # goes around both projectors in a single, wider arc.
        width=.273*max(0,4*t*(1-t))**.45*(.54+.96*t)*t**.28*1.113
        x=1.609+.563*t-.199*blend((t-.56)/.40)-.058*math.sin(t*math.pi)**2+width*u
        rear=(.072+.046*width*u/.31)*blend((t-.685)/.297)
        return point(x,-24.697+1.307*t+.036*width*u,lift+rear)

    def gloss(pts,col,layer=0,group="shell"):
        m.quad(*(pts if side>0 else pts[::-1]),col,layer,group)

    # A thin rolled lip, a blue-black faceted bowl and a single curved clear
    # polycarbonate cover. Keep the glints off the main projector apertures.
    steps=26
    for i in range(steps):
        a,b=i/steps,(i+1)/steps
        def span(left,right,h1,h2,paint,layer=0,group="shell"):
            gloss([shape(a,left,h1),shape(b,left,h1),
                   shape(b,right,h2),shape(a,right,h2)],paint,layer,group)
        for edge in (-1,1):
            for j,k,ha,hb,c in ((1,.976,.008,.011,0x55636F),
                                (.976,.929,.011,.023,0xBEC9D0),
                                (.929,.884,.023,.022,0x667684)):
                if edge<0:
                    span(-j,-k,ha,hb,c)
                else:
                    span(k,j,hb,ha,c)
        for j in range(-6,6):
            u=.884*j/6
            v=.884*(j+1)/6
            if i>=12:
                paint=(0x1C3048,0x21374F,0x25384C,0x192D40)[(i//5+j//3)%4]
            elif j<=-2:
                paint=(0x6C787E,0x66727E,0x83888A,0x687881)[(j//2+i//5)%4]
            else:
                paint=(0x36495D,0x3D4D5F,0x455567,0x2B3B50)[(j//2+i//5)%4]
            def mirror(u):
                return .022-.009*(1-u*u)
            span(u,v,mirror(u),mirror(v),paint)
        def visor(t,u):
            depth=.028+.162*max(0,4*t*(1-t)*(1-u*u))**.64
            return shape(t,u,depth)
        for j in range(-6,6):
            u,v=.97*j/6,.97*(j+1)/6
            gloss([visor(a,u),visor(b,u),visor(b,v),visor(a,v)],0xB2CADF,1,"lampglass")

    # Twin round projector elements. An annular aluminium reflector, internal
    # facets and asymmetric highlights remain visible through the glazing.
    def projector(x,z,outer):
        def vertex(angle,radius,lift):
            dz=radius*math.sin(angle)
            dx=radius*math.cos(angle)-.16*dz
            return point(x+dx,z+(1.83 if outer else 2.00)*dz,lift+(.031 if outer else -.008)
                         +(.239 if outer else .141)*dx+.202*dz)
        for i in range(20):
            a,b=i*math.tau/20,(i+1)*math.tau/20
            def ring(ra,rb,ha,hb,paint,layer=0):
                gloss([vertex(a,rb,hb),vertex(b,rb,hb),vertex(b,ra,ha),vertex(a,ra,ha)],
                      paint,layer,"headlights" if layer else "shell")
            ring(.127,.119,.038,.051,0x142032)
            ring(.119,.113,.051,.062,(0x8999A9,0x49596E,0x64768B,0x9AA7B6)[i%4])
            ring(.113,.102,.062,.058,(0x415B74,0x677F94,0x273D56,0x536676)[(i//3)%4])
            ring(.102,.090,.058,.055,0x233B54 if i<10 else 0x374C60)
            ring(.090,.079,.055,.058,(0x47566D,0xA4B1B6,0x3E536E,0x667A8B)[(i//2)%4])
            ring(.079,.043,.058,.061,(0x7C8A9A,0x53657E,0x233850,0x8A9CA6)[(i//2)%4])
            ring(.043,0,.061,.064,0xB4BCC2 if i<7 else 0x536C81)
            ring(.06565,0,.066,.075,0xFFFDEB if i%3 else 0xFFFDF6,2)
    projector(1.818,-23.904,False)
    projector(2.078,-23.812,True)

    # The small bridge between the two luminous points stays dark.
    # Only luminous surfaces are grouped with the switches.
    def disk(x,z,w,h,lift,paint,layer=0,group="shell"):
        def rim(i):
            theta=i*math.tau/16
            return point(x+w*math.cos(theta),z+h*math.sin(theta),lift+.29*w*math.cos(theta))
        center=point(x,z,lift+.005)
        for i in range(0,16,2):
            gloss([rim(i+2),rim(i+1),rim(i),center],paint,layer,group)
    disk(1.948,-23.858,.013,.047,.059,0x506074)
    for i in range(5):
        x=1.900+(i-2)*.052
        z=-24.202+(i-2)*.044
        tilt=.009*i
        disk(x,z,.031,.056,.034+tilt,0x334355)
        disk(x,z,.026,.049,.045+tilt,0x354656)
        disk(x,z,.024,.045,.054+tilt,0xFFFFFA,2,"taillights")


def rescue_coupler(m):
    """Under the two bolted covers, an extensible tight-lock rescue head.

    The bearing stays at (0,1.81,-24.10). Slide DRAWBAR towards -Z by .22
    to bring the contact plane to -25.20. Its asymmetric guide mates with
    the opposite bore; only the guide extends beyond the contact plane.
    """
    y,z=1.81,-24.98
    def fixed(a,b,c,d,e,f,col):
        m.box(a,b,c,d,e,f,col,0,RECESS)
    def bolt(x,y,z,r=.022):
        m.rod((x,y,z+.013),(x,y,z-.011),r,0x9A9C9D,0,RECESS,6)
        m.rod((x,y,z-.011),(x,y,z-.015),r*.53,0x41454A,0,RECESS,8)
    # Deep bulkhead, headstock, yoke and the lateral air connections.
    fixed(-1.42,1.799,-24.23,1.42,2.225,-23.595,0x282F35)
    fixed(-.517,1.568,-24.47,.517,2.349,-23.616,0x41464B)
    fixed(-.413,1.56,-24.52,.413,2.257,-24.452,0x1A2027)
    fixed(-.367,1.576,-24.575,.367,2.068,-24.515,0x59616B)
    fixed(-.329,1.608,-24.59,.329,2.038,-24.57,0x20272B)
    # Tapered equipment cover under the shank and its bent front shoulder.
    fixed(-.454,.763,-24.051,.454,1.478,-23.57,0x22282C)
    sections=[(.688,.48,-24.335),(.773,.461,-24.295),(1.272,.421,-24.24),
              (1.338,.416,-24.178),(1.342,.412,-24.035)]
    for (h,w,d),(t,v,e) in zip(sections,sections[1:]):
        m.quad((-w,h,d),(-v,t,e),(v,t,e),(w,h,d),0x252E39,0,RECESS)
        for sign in (-1,1):
            m.quad((sign*w,h,d),(sign*v,t,e),(sign*v,t,-23.92),(sign*w,h,-23.92),0x1D2227,0,RECESS)
    fixed(-.153,.642,-24.692,.153,.679,-24.412,0x50565F)
    for x in (-.072,0,.072):
        fixed(x-.018,.668,-24.639,x+.018,.692,-24.548,0xA5985A)
    fixed(-.386,2.137,-24.31,-.157,2.26,-24.08,0x4B4D4E)
    fixed(-.289,2.704,JOIN-.016,.289,2.748,JOIN-.008,0xDDA544)
    for j in range(16):
        x=-.253+j*.033
        fixed(x,2.718,JOIN-.019,x+.021,2.732,JOIN-.016,0x584D35)
    for s in (-1,1):
        # The two thin pipes terminate above the rescue head on this car.
        # Their elbows stay on the headstock when the drawbar moves.
        pipe=((.316,2.311,-24.240),(.316,2.406,-24.339),
              (.319,2.438,-24.432),(.319,2.438,-24.772),
              (.308,2.426,-24.883),(.271,2.382,-24.933),(.216,2.281,-24.933))
        for a,b in zip(pipe,pipe[1:]):
            m.rod(signed(a,s),signed(b,s),.025,0x5B656A,0,RECESS,10)
        for d in (-24.483,-24.751):
            m.rod((s*.319,2.438,d+.017),(s*.319,2.438,d-.017),.034,0xBDC0BE,0,RECESS,10)
        m.rod((s*.223,2.294,-24.933),(s*.209,2.268,-24.933),.034,0x393D42,0,RECESS,10)
        fixed(s*.522,1.738,-24.331,s*.98,2.117,-24.056,0x464D52)
        fixed(s*.614,1.828,-24.415,s*.87,2.024,-24.301,0x22282D)
        fixed(s*.863,1.582,-24.264,s*.995,1.797,-24.215,0x888C8F)
        for j in range(4):
            fixed(s*.88,1.607+.043*j,-24.269,s*.97,1.624+.043*j,-24.263,0x474D53)
        m.rod((s*.77,1.884,-24.337),(s*.77,1.884,-24.497),.077,0x303639,0,RECESS,12)
        m.rod((s*.77,1.884,-24.486),(s*.77,1.884,-24.518),.051,0x6B747C,0,RECESS,12)
        m.rod((s*.77,1.884,-24.518),(s*.77,1.884,-24.523),.038,0x151C20,0,RECESS,12)
        m.rod((s*.976,1.872,-24.34),(s*.982,1.872,-24.402),.028,0xDFAD37,0,RECESS,8)
        for x,h,r in ((.455,2.193,.032),(.449,1.692,.029),(.932,2.056,.023),(.621,1.784,.022)):
            bolt(s*x,h,-24.469 if x<.5 else -24.332,r)
        # Fixed lateral pipes emerge from shadow on either side of the beam.
        hose=[(.997,2.016,-24.04),(1.16,2.02,-24.105),(1.39,1.612,-24.063),
              (1.55,1.452,-24.014),(1.63,1.435,-23.872)]
        for a,b in zip(hose,hose[1:]):
            m.rod(signed(a,s),signed(b,s),.041,0x161C22,0,RECESS,9)
        for j in range(3):
            x=s*(1.34+j*.102)
            fixed(x-.031,1.115,-24.20,x+.031,2.005,-23.795,0x292E36)
        # Curved lock handle below the head and its pair of bearing blocks.
        m.box(s*.272,1.522,-24.814,s*.334,1.835,-24.675,0x43494D,0,DRAWBAR)
        m.rod((s*.247,1.601,-24.763),(s*.348,1.601,-24.763),.041,0x838989,0,DRAWBAR,10)
        handle=[(.296,1.605,-24.763),(.296,1.395,-24.778),(.274,1.356,-24.792),
                (.234,1.332,-24.791),(0,1.332,-24.791)]
        for a,b in zip(handle,handle[1:]):
            m.rod(signed(a,s),signed(b,s),.015,0x828681,0,DRAWBAR,8)
    # Rectangular telescopic member with raised top flange, head and collar.
    m.rod((0,y,-24.761),(0,y,-22.346),.137,0x3E4246,0,DRAWBAR,12)
    m.box(-.142,1.871,-24.726,.142,1.963,-22.348,0x555A5C,0,DRAWBAR)
    for s in (-1,1):
        # Paired slideways and locating-pin bores on the extensible shank.
        m.box(s*.124,1.758,-24.613,s*.151,1.846,-22.419,0x52575D,0,DRAWBAR)
        m.box(s*.151,1.815,-24.558,s*.153,1.830,-22.423,0x737776,0,DRAWBAR)
        for d in (-24.505,-24.416,-24.327,-23.135,-23.046):
            m.rod((s*.149,1.789,d),(s*.155,1.789,d),.019,0x2B3036,0,DRAWBAR,8)
    for d in (-24.513,-24.307,-23.688,-23.21,-22.95):
        m.rod((0,1.96,d),(0,1.968,d),.046,0x30363A,0,DRAWBAR,10)
    m.box(-.208,1.636,-24.799,.208,1.991,-24.614,0x484C4D,0,DRAWBAR)
    m.box(-.252,1.619,-24.851,.252,1.993,-24.733,0x606365,0,DRAWBAR)
    m.box(-.264,1.604,-24.871,.264,2.006,-24.839,0x474B50,0,DRAWBAR)
    # Build the contact plate around a genuine circular socket. A cylindrical
    # pilot on the opposing face can enter it without hitting an opaque cap.
    for side in (-1,1):
        cx=.126*side
        cy=1.844
        def ring(i,r,h):
            theta=i*math.tau/32
            return (cx+r*math.cos(theta),cy+r*math.sin(theta),z+h)
        def corner(i,h):
            theta=i*math.tau/32
            c,d=math.cos(theta),math.sin(theta)
            x=.126*c/max(abs(c),abs(d))
            b=.153 if d>0 else .222
            return (cx+x,cy+b*d/max(abs(c),abs(d)),z+h)
        def ribbon(a,b,c,d,paint):
            m.quad(a,b,c,d,paint,0,DRAWBAR)
        for i in range(32):
            j=i+1
            ribbon(corner(i,0),ring(i,.119,0),ring(j,.119,0),corner(j,0),0x8C8B84)
            ribbon(ring(i,.119,0),ring(i,.104,.012),ring(j,.104,.012),ring(j,.119,0),
                   0xB1AEA8 if i<16 else 0x6E706F)
            if side<0:
                ribbon(ring(i,.104,.012),ring(i,.105,.119),ring(j,.105,.119),ring(j,.104,.012),
                       0x2B3034 if i<16 else 0x292C2D)
            if abs(corner(i,0)[0])+abs(corner(j,0)[0])>.001:
                ribbon(corner(j,0),corner(j,.119),corner(i,.119),corner(i,0),0x56585A)
    # The pilot has a short taper and a stepped, dark guide opening.
    for i in range(24):
        def pin(k,r,d):
            theta=k*math.tau/24
            return (.126+r*math.cos(theta),1.844+r*math.sin(theta),z-d)
        for r,s,da,db,col in ((.103,.096,-.013,.058,0x6D7274),(.096,.079,.058,.101,0x898986),
                              (.079,.048,.101,.101,0xA7A6A0),(.048,.045,.101,.063,0x555656),
                              (.045,0,.063,.061,0x343637)):
            m.quad(pin(i,r,da),pin(i,s,db),pin(i+1,s,db),pin(i+1,r,da),col,0,DRAWBAR)
    # Lower rounded lock detail is flush with the meeting plane.
    for r,d,c in ((.055,.004,0x535A5D),(.035,.002,0x313538)):
        m.rod((0,1.617,z+.085),(0,1.617,z+d),r,c,0,DRAWBAR,12)


def front(m):
    for side in (-1,1):
        surface(m,side)
        lamp(m,side)
    blade(m)
    rescue_coupler(m)
    # Thin roof-mounted antenna with a swept rear fairing and a drain lip.
    for side in (-1,1):
        pts=[(-16.48,.013,.015),(-16.34,.022,.031),(-16.23,.041,.05),
             (-16.16,.064,.071),(-16.12,.049,.029),(-16.04,.016,.012)]
        def fair(p):
            z,w,h=p
            y=crown(z,0)[1]
            return [(0,y+h,z),(.78*w,y+.72*h,z),(w,y-.012,z)]
        for a,b in zip(pts,pts[1:]):
            for i in range(2):
                loft(m,fair(a)[i:i+2],fair(b)[i:i+2],side,0xD5D9DD,7,"aerial")
