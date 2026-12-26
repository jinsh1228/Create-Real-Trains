"""Author the E5 in CRT model coordinates (car centre, rail head, forward = -Z).

Run python tools/e5_stock.py to rebuild all ten cars and their shared paint palette.
The profile stations are fitted by eye. No photos, stock meshes or logos are embedded.
"""
import math
from PIL import Image, ImageDraw
from pathlib import Path

from e5_mesh import Mesh, Palette, add
import e5_door_fittings as fittings

ROOT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/create_real_trains"
GREEN, PEARL, PINK = 0x07988F, 0xF0F2EE, 0xFF2186
SEAL, JOINT, BRUSH, DARK, TRIM = 0x16232B, 0x77858D, 0xA9BAC0, 0x293A40, 0xD7E0DF
INSIDE, REVEAL = 0xEEEAE1, 0xB2B6B7
WINDOWS = {
    1: (5.60, 1.73, 6), 3: (-16, 1.73, 17), 5: (-13, 1.73, 12),
    7: (-16, 1.73, 17), 9: (-12.8, 1.98, 14), 10: (4.9, 2.29, 6)
}
DOORS = {1: (17.2,.62), 3: (-18.9, 14.4), 5: (-15.8, 13.75), 7: (-18.9, 14.4),
         9: (16.3,), 10: (.50,)}
END, AXLE = 21.8, 15.4
# z, half breadth, lower edge, belt centre, crown, cross-sectional fullness.
# The cap is an oblate ellipsoid with a finite-radius tip, not a tapered cone.
SEAM = -23.43
STATIONS = []
for i in range(16):
    t = (i+.12)*math.pi/(2*15.12)
    a = math.sin(t)
    STATIONS.append((SEAM-1.17*math.cos(t), 2.058*a, 1.909-1.269*a,
                     1.909, 1.909+1.263*a, 0))
STATIONS.extend([
    (-23.28,2.073,.637,1.916,3.196,0),
    (-23.00,2.098,.627,1.930,3.242,0),
    (-22.50,2.141,.610,1.953,3.310,0),
    (-22.00,2.167,.584,1.981,3.370,0),
    (-21.00,2.204,.524,1.981,3.475,.024),
    (-20.00,2.230,.461,1.990,3.552,.066),
    (-19.00,2.282,.392,2.007,3.604,.12),
    (-18.50,2.336,.353,2.033,3.628,.15),
    (-18.00,2.405,.32,2.127,3.645,.18),
    (-17.50,2.492,.278,2.363,3.66,.23),
    (-17.00,2.585,.25,2.589,3.68,.29),
    (-16.50,2.674,.234,2.695,3.70,.37),
    (-16.00,2.751,.225,2.764,3.719,.46),
    (-15.00,2.855,.22,2.86,3.76,.61),
    (-14.00,2.906,.22,2.930,3.82,.70),
    (-13.00,2.936,.22,2.99,3.893,.74),
    (-12.00,2.96,.22,3.030,3.982,.766),
    (-11.00,2.978,.22,3.061,4.10,.789),
    (-10.50,2.981,.22,3.078,4.199,.796),
    (-10.27,2.983,.22,3.085,4.264,.800),
    (-10.15,2.984,.22,3.088,4.305,.803),
    (-10.04,2.985,.22,3.092,4.345,.807),
    (-9.87,2.986,.22,3.096,4.409,.811),
    (-9.55,2.986,.22,3.103,4.527,.818),
    (-9.13,2.987,.22,3.110,4.686,.827),
    (-8.70,2.989,.22,3.116,4.874,.836),
    (-8.20,2.990,.22,3.124,5.107,.846),
    (-7.70,2.991,.22,3.132,5.342,.856),
    (-7.40,2.992,.22,3.136,5.482,.864),
    (-7.29,2.992,.22,3.138,5.530,.867),
    (-7.15,2.993,.22,3.139,5.591,.871),
    (-6.95,2.994,.22,3.142,5.678,.879),
    (-6.70,2.994,.22,3.145,5.790,.889),
    (-6.30,2.995,.22,3.15,5.942,.904),
    (-5.90,2.996,.22,3.154,6.067,.918),
    (-5.40,2.997,.22,3.156,6.185,.935),
    (-4.90,2.998,.22,3.158,6.281,.951),
    (-4.20,2.999,.22,3.159,6.365,.971),
    (-3.30,3,.22,3.16,6.431,.993),
    (-2.10,3,.22,3.160,6.48,1),
])



def shade(rgb, factor):
    return sum(min(255, round(((rgb >> n) & 255)*factor)) << n for n in (0, 8, 16))


def loft(m, a, b, side, rgb, layer=7, group="shell"):
    if side > 0:
        m.quad(a[0], a[1], b[1], b[0], rgb, layer, group)
    else:
        m.quad(a[0], b[0], b[1], a[1], rgb, layer, group)


def section(row, side):
    z, width, bottom, belt, crown, full = row
    w = width*side
    stripe = .136 * min(1, max(0, (z+17.6)/6.8)**.72)
    # Centreline heights fitted to the side elevations of E514 / E523. These
    # are model coordinates for the longitudinal sections, before the sweep.
    bonnet = {-23.28:3.244, -23:3.344, -22.5:3.426, -22:3.476,
              -21:3.561, -20:3.649, -19:3.716, -18.5:3.752, -18:3.780,
              -17.5:3.801, -17:3.821, -16.5:3.838, -16:3.852, -15:3.879,
              -14:3.910, -13:3.937, -12:3.966, -11:4.002, -10.5:4.025}
    crown = bonnet.get(z,crown)
    if z < -16.5:
        # Give the green/pearl split a gentle continuous curve over the cover.
        belt += .09 * max(0,min(1,(z+24.6)/1.17)) * min(1,(-16.5-z)/4)

    # Side elevations of E514 and E523: low bonnet, raised cab blister,
    # a shallow saddle behind the lamps, then the second rise to the roof.
    # The hinge ring and coupling socket retain their exact dimensions.
    if -10.27 <= z <= -7.40:
        crown = {-10.27:4.047,-10.15:4.093,-10.04:4.138,-9.87:4.206,
                 -9.55:4.339,-9.13:4.510,-8.7:4.697,-8.2:4.898,
                 -7.7:5.091,-7.4:5.211}[z]
    if -7.40 < z < -2.1:
        drop = min(1, (z+10.27)/3.0)
        crown -= drop * (.255 + .379*math.exp(-((z+4.77)/1.13)**2)) * min(1,(-2.1-z)/1.45)
    # Fit one shoulder line, avoiding a second crest on the bonnet.
    belt = {-22:2.066,-21:2.070,-20:2.075,-19:2.115,-18.5:2.220,
            -18:2.362,-17.5:2.495,-17:2.604,-16.5:2.694}.get(z,belt)

    h, g = belt-stripe-bottom, crown-belt-stripe
    t = min(1,max(0,(z+21.65)/5.60))
    full = max(full,t*t*(3-2*t))
    # The nose has a broad belly, recessed beneath the white side cheek.
    low = [(0,0),(.81,0),(.9,.026),(.949,.091),(.971,.203),
           (.983,.40),(.995,.62),(1,.84),(1,1)]
    points = []
    for i, (x,y) in enumerate(low):
        theta = math.pi*.5*i/8
        u,v = math.sin(theta), 1-math.cos(theta)
        if z <= -18.0:
            # Flatten the centre of the lower seam. The side arcs turn into
            # short radiused corners just below the coupling equipment door.
            blend = max(0,min(1,(-18-z)/4))
            v += (max(0,(v-.135)/.865)-v)*blend
        points.append((w*(u+full*(x-u)),bottom+h*(v+full*(y-v)),z))
    points.append((w,belt+stripe,z))
    roof = [(1,.213),(1,.432),(1,.655),(.976,.727),
            (.941,.798),(.891,.85),(.838,.88),(.782,.908),
            (.679,.944),(.559,.969),(.409,.987),(.211,.997),(0,1)]
    # The side glazing is part of the canopy itself. Lift the middle of the roof
    # considerably earlier than the sides to reproduce the windscreen blister.
    canopy = [(.993,.141),(.972,.281),(.937,.418),(.895,.506),
              (.839,.58),(.767,.644),(.691,.707),(.62,.777),
              (.522,.859),(.424,.924),(.306,.966),(.159,.992),(0,1)]
    for index,((rx,ry),(cx,cy)) in enumerate(zip(roof,canopy)):
        theta = (index+1)*math.pi*.5/13
        u, v = math.cos(theta), math.sin(theta)
        k = max(0, min(1, (z+18)/5))
        k = k*k*(3-2*k)
        t = max(0, min(1,(z+8)/5.9))
        t = t*t*(3-2*t)
        target_x, target_y = cx+t*(rx-cx), cy+t*(ry-cy)
        u,v = u+k*(target_x-u),v+k*(target_y-v)
        # Fair the window surround into the glass, using a rounded outside corner,
        # a narrow rubber reveal and a brow that continues round to the sides.
        if -10.27 <= z <= -5.9 and index >= 4:
            edge,frame = {
                -10.27:(.36,.334), -10.15:(.421,.383), -10.04:(.465,.405),
                -9.87:(.510,.414), -9.55:(.544,.415), -9.13:(.571,.417),
                -8.70:(.591,.410), -8.20:(.601,.395), -7.70:(.599,.382),
                -7.40:(.593,.372), -7.29:(.588,.369), -7.15:(.58,.368),
                -6.95:(.565,.37), -6.70:(.534,.386), -6.3:(.485,.398),
                -5.9:(.445,.44)
            }[z]
            frame = min(edge-.026,frame*1.082)
            u = (edge+(1-edge)*.32,edge,frame+.020,frame,
                 frame*.80,frame*.634,frame*.45,frame*.225,0)[index-4]
            v = math.sqrt(1-u*u)*(.994+.006*(1-u))
            if index == 4:
                v -= .064*max(0,min(1,(z+10.04)/1.92,(-6.70-z)/.80))
        elif -11.0 <= z < -10.27 and index >= 4:
            t = (z+11)/.73
            u = u+( (.57,.366,.355,.334,.26,.21,.15,.075,0)[index-4]-u)*t
            v = v+(math.sqrt(1-u*u)-v)*t
        elif -5.9 < z < -2.1 and index >= 4:
            k = (z+5.9)/3.8
            u0 = (.6226,.445,.439,.419,.3352,.2656,.1886,.0943,0)[index-4]
            u = u0+(rx-u0)*k
            v = math.sqrt(1-u0*u0)+(ry-math.sqrt(1-u0*u0))*k
        k = max(0,min(1,(z+21)/10.73,(-2.1-z)/3.80))
        # Ease the sweep into the vertical shoulder and remove the abrupt
        # reflection break on either side of the cab.
        shoulder = min(1, (index+1)/6)
        sweep = 4.50 * k * shoulder*shoulder*(3-2*shoulder)
        points.append((w*u,belt+stripe+g*v,z-sweep))
    return points


def nose(m):
    for side in (-1, 1):
        rings = [section(row, side) for row in STATIONS]
        by_z = {a[0][2]: a for a in rings}
        hood = "door_12_a" if side < 0 else "door_12_b"
        for a, b in zip(rings, rings[1:]):
            z = (a[0][2]+b[0][2])*.5
            for i in range(len(a)-1):
                if i == 0 and z > -19:
                    continue
                group = hood if z < SEAM else "shell"
                layer = 7
                if i < 8:
                    mask = (.58,.72,.805,.871,.914,.962,.992,1)[i]
                    material = shade(PEARL, 1 if z < SEAM else (mask if z < -17 else min(1,mask+.04)))
                elif i == 8:
                    material,layer = 0xFFFFFF,11
                else:
                    material = shade(GREEN, (.81,.85,.89,.935,.985,1.04,1.119,1.163,
                                             1.186,1.187,1.179,1.155,1.137)[i-9])
                    if z < SEAM:
                        material = GREEN
                    # Thin centre pillar at i=16, then a transparent quarter
                    # window following the shoulder. Its lower edge rolls up
                    # behind the last glass section instead of a painted wedge.
                    if -10.27 < z < -7.29 and i >= 17:
                        if -10.15 < z < -7.4:
                            material,layer,group = SEAL,1,"windshield"
                        else:
                            material,layer = SEAL,0
                    if -10.15 < z < -7.40 and i == 16:
                        material,layer = SEAL,0
                    if (-10.15 < z < -6.3 and i == 15
                        or -10.04 < z < -6.7 and i == 14
                        or -7.40 < z < -6.3 and i == 16):
                        material,layer,group = SEAL,1,"cabside"
                loft(m, a[i:i+2], b[i:i+2], side, material, layer, group)
                if z < SEAM:
                    # Line the inside of the two doors with black acoustic
                    # insulation. This is visible from the opposite side only.
                    def liner(p):
                        return p[0]*.991,1.909+(p[1]-1.909)*.984,p[2]+.028
                    loft(m,[liner(a[i]),liner(a[i+1])],[liner(b[i]),liner(b[i+1])],
                         -side,0x303337,0,hood)
                if -11.0 < z < -2.1 and i >= 6 and layer != 1:
                    # Continuous inner lining follows the swept sides and roof. Leave
                    # both the front and the side panes open to the driver.
                    def lining(p):
                        return p[0]*.972, p[1]-.016-.015*max(0,p[1]-3.2), p[2]+.028
                    colour = 0x313C40 if i < 10 or z < -10.27 else (
                        0x6A7679 if i < 15 else 0x434D50 if z < -5.90 else 0xA5ABAB)
                    loft(m,[lining(a[i]),lining(a[i+1])],[lining(b[i]),lining(b[i+1])],
                         -side,colour,3,"dashboard")
                if group in ("windshield", "cabside"):
                    # The driver sees through lightly smoked glazing. The exterior observer
                    # also sees the reflected surface of the laminated outer pane.
                    def outer(p):
                        # Share the centreline exactly, including after millimetre quantization.
                        return add(p,(p[0]*.002,.005,-.003))
                    loft(m,[outer(a[i]),outer(a[i+1])],[outer(b[i]),outer(b[i+1])],side,SEAL,1,"visor")
        # Glazing gaskets share the edge vertices of the opening. The
        # inner wall has the same cut-out, leaving the side view unobstructed.
        for r0,r1 in zip(STATIONS,STATIONS[1:]):
            z0,z1 = r0[0],r1[0]
            if z0 < -10.15 or z1 > -6.30:
                continue
            j = 14 if -10.04 <= z0 and z1 <= -6.7 else 15
            p, q = by_z[z0][j], by_z[z1][j]
            m.rod(p, q, .019, SEAL, 0, "shell", 6)
            # Return from the quarter-light gasket to the cockpit liner.
            def sill(v):
                return (v[0]*.927, v[1]-.061, v[2]+.023)
            m.quad(p, q, sill(q), sill(p), 0x263136, 3, "dashboard")
            # Close the depth of the A pillar where it meets the headliner.
            def reveal(v):
                return v[0]*.972, v[1]-.016-.015*max(0,v[1]-3.2), v[2]+.028
            for k in ((16,17) if z1<=-7.40 else (17,)):
                a,b=by_z[z0][k],by_z[z1][k]
                m.quad(a,b,reveal(b),reveal(a),0x263136,3,"dashboard")
            m.quad(sill(p), sill(q), (sill(q)[0],1.94,z1), (sill(p)[0],1.94,z0),
                   0x424d50,3,"dashboard")
            if z0 >= -7.40:
                m.rod(by_z[z0][17], by_z[z1][17], .025, SEAL, 0, "shell", 6)
        m.rod(by_z[-6.3][15], by_z[-6.3][17], .023, SEAL, 0, "shell", 6)
        for z,first,last in ((-7.4,17,22),(-10.15,15,22),(-6.30,15,17)):
            for k in range(first,last):
                a,b=by_z[z][k:k+2]
                m.quad(a,b,reveal(b),reveal(a),0x263136,3,"dashboard")
        tip = rings[0]
        centre = (0,1.909,tip[0][2])
        for a,b in zip(tip,tip[1:]):
            m.quad(a,b,centre,centre,GREEN if a[1] >= 1.909 else PEARL,0,hood)
        # Add a pale edge and the dark return on the moving halves. The bright
        # edge sits below the outer skin and only appears during the stroke.
        edge = [row[0] for row in reversed(rings[:16])]+[centre]+[row[-1] for row in rings[:16]]
        for a,b in zip(edge,edge[1:]):
            def lip(p, thickness):
                return (side*.001,1.909+(p[1]-1.909)*(1-thickness),p[2]+thickness)
            m.quad(lip(a,.009),lip(b,.009),lip(b,.031),lip(a,.031),0xE2E3D7,0,hood)
            m.quad(lip(a,.031),lip(b,.031),lip(b,.075),lip(a,.075),0x374141,0,hood)
        opening = by_z[SEAM]
        for a,b in zip(opening,opening[1:]):
            if a == b:
                continue
            m.rod(a,b,.021,0x0A202B,0,"shell",8)
            def recess(p,scale,depth):
                return (p[0]*scale,1.909+(p[1]-1.909)*scale,SEAM+depth)
            back_a,back_b = recess(a,.89,1.32),recess(b,.89,1.32)
            m.quad(a,b,recess(b,.97,.04),recess(a,.97,.04),0xB4B8B8,0,"shell")
            m.quad(recess(a,.97,.04),recess(b,.97,.04),back_b,back_a,0x2B3032,0,"shell")
            m.quad(back_a,back_b,(0,1.909,SEAM+1.32),(0,1.909,SEAM+1.32),0x15191D,0,"shell")
        # Support uprights, lower box channels, bell cranks and limit stops.
        def pillar(x0,y0,z0,x1,y1,z1,c):
            m.box(side*x0,y0,z0,side*x1,y1,z1,c,0,"shell")
        pillar(.722,1.023,-23.42,.945,2.492,-23.13,0x424845)
        pillar(.786,1.158,-23.434,.859,2.372,-23.40,0x73776D)
        pillar(.491,1.014,-23.69,.928,1.126,-22.09,0x434648)
        pillar(.294,1.248,-23.61,.981,1.316,-22.18,0x555D5D)
        pillar(.381,1.313,-23.715,.472,1.369,-22.25,0x757C79)
        pillar(.681,2.437,-23.48,1.097,2.525,-22.32,0x666B68)
        pillar(.038,2.677,-23.511,.61,2.916,-22.12,0x474C4C)
        pillar(.076,2.69,-23.532,.478,2.872,-23.513,0xA7A79C)
        for y in (1.099,1.278,1.549,2.283,2.485):
            m.rod((side*.818,y,-23.405),(side*.818,y,-23.475),.047,0xA2A39B,0,"shell",6)
        for x,z in ((.19,-23.595),(.712,-23.398),(1.124,-22.934)):
            m.rod((side*x,2.456,z),(side*x,2.578,z),.096,0x616663,0,"shell",12)
            m.rod((side*x,2.578,z),(side*x,2.611,z),.055,0xAAB0A9,0,"shell",6)
        for y in (2.487,2.547):
            m.rod((side*.195,y,-23.591),(side*.721,y,-23.397),.042,0x88928D,0,"shell")
            m.rod((side*.705,y,-23.411),(side*1.125,y,-22.934),.038,0x686D68,0,"shell")
        pillar(.491,2.316,-23.053,.618,2.586,-22.909,0x666961)
        # A shallow belly under the lower seam blends into the broad cheeks.
        for j in range(7):
            def lower(p,dy,dz,k):
                t=min(1,max(0,(1.64-p[1])/.63))
                return p[0]*k*t+p[0]*(1-t)*1.008,p[1]-dy*t,p[2]+dz
            a,b=opening[j:j+2]
            last=[a,b]
            for dy,dz,k,rgb in ((.106,.024,1.003,0xC9CED6),(.159,.146,1.004,0xB7BFCB),
                                 (.218,.523,.996,0xABB5C5),(.2,.952,.93,0xB4BED0)):
                nxt=[lower(a,dy,dz,k),lower(b,dy,dz,k)]
                loft(m,last,nxt,-side,rgb,0)
                last=nxt
        fairing(m,side)
        # Tapered inner tray closes the footwell up to the wheel arch on either side.
        for a, b in zip(rings, rings[1:]):
            z0, z1 = a[0][2], b[0][2]
            if z0 < -11 or z1 > -5.90:
                continue
            m.quad((0,1.806,z0), (a[6][0]*.985,1.806,z0),
                   (b[6][0]*.985,1.806,z1), (0,1.806,z1), 0x282f32,3,"dashboard")
        # Fill the cowl behind the lower edge of the windscreen, above the equipment bay.
        for j in range(14,22):
            p,q = by_z[-10.27][j:j+2]
            m.quad(p,q,(q[0],3.87,-9.32),(p[0],3.87,-9.32),0x273A40,3,"dashboard")
        m.box(0,1.81,-10.22,side*1.74,3.838,-9.30,0x242e32,3,"dashboard")
        # Two nearly upright blades, arms and pivots. Fit each shoe to the curved glass.
        def point(z, ix, f):
            p,q = by_z[z][ix:ix+2]
            return tuple(x+(y-x)*f+d for x,y,d in zip(p,q,(side*.016,.030,-.018)))
        root = point(-10.27,17,.12)
        m.rod(root,add(root,(0,.056,0)),.066,0x102B34,0,"shell")
        blade = "e5_wiper" if side < 0 else "shell"
        previous = root
        for z in (-10.15,-10.04,-9.87,-9.55,-9.13,-8.7,-8.2,-7.7,-7.4):
            shoe = point(z,17,.13)
            m.rod(previous,shoe,.031,0x111B21,0,blade,8)
            previous = shoe
        m.rod(add(root,(0,.047,0)),point(-8.7,17,.85),.028,0x29333A,0,blade)
        m.rod(point(-8.7,17,.85),point(-8.7,17,.13),.029,JOINT,0,blade)
        if side == 1:
            m.decal(point(-7.7,18,.50),(-.402,.041,-.04),(0,.084,.181),
                    "windscreen-unit",lettering(m,"U 4",30,"white"),5,"visor")

    from e5_coupler import coupler
    coupler(m)
    lights(m)


def fairing(m, side):
    # The lower edge of the snow guard tucks under the coupler. It
    # sweeps out into separate white cheeks, then feathers into the skirt.
    # Two thin outer lips meet under the cover with a scalloped central notch.
    # The inset blade behind them retains a metallic edge just above rail level.
    ribs = [ # longitudinal station, half-width, lip, cheek, exposed recess
        (-23.38,.95,.335,.608,.0),(-23.27,1.159,.310,.618,.0),
        (-22.92,1.389,.290,.672,.0),(-22.3,1.75,.288,.706,.12),
        (-21.58,1.996,.283,1.177,.23),(-20.84,2.167,.275,1.248,.44),
        (-20.,2.299,.276,1.287,.56),(-19.35,2.404,.281,1.373,.69),
        (-18.70,2.514,.307,1.510,.8),(-18.19,2.599,.343,1.787,.89),
        (-17.86,2.654,.38,1.932,.96),(-17.61,2.705,.386,2.038,1),
        (-17.34,2.756,.37,2.148,.95),(-17.09,2.793,.318,2.223,.82),
        (-16.88,2.822,.219,2.285,.45),(-16.73,2.843,.142,2.333,.02),
        (-16.44,2.867,.122,2.385,0),(-16.0,2.877,.13,2.412,0),
        (-15.22,2.880,.164,2.294,0),(-14.73,2.878,.195,2.216,0),
        (-14,2.837,.206,2.157,0),(-13.2,2.682,.221,2.108,0)]
    previous = None
    def flare(z):
        t = max(0,min(1,(z+21.1)/3.4))
        return 1-.25*t*t*(3-2*t)
    for z,w,edge,high,recess in ribs:
        def coord(x,y,offset=0):
            # Narrow the flare rearward so it disappears into the body before the first axle.
            return (side*x*w*flare(z),y,z+offset)
        blend=min(1,max(0,(z+21.7)/5))
        # The plough rises into the nose, with daylight below the leading lip.
        taper = max(0, min(1, (-17.25-z)/6.13))
        bottom=.132+.31*taper
        edge=bottom+.024+.078*(1-taper)
        high=max(min(high,.65+.075*max(0,z+22.30)),edge+.11)
        p = [coord(0,bottom,.661),coord(.58,bottom+.014,.563),
             coord(.88-.137*recess,bottom+.007,.446),
             coord(.962-.065*recess,bottom,.277),
             coord(.981-.035*recess,bottom+.033,.179),
             coord(.925-.105*recess,edge*.6+.4*bottom,.129),
             coord(.978-.002*recess,edge-.033,.04),coord(1,edge),
             coord(.999,edge+.016),coord(.993,edge+.047),
             coord(.968+.029*blend,edge+.148*(high-edge)),
             coord(.91+.086*blend,edge+.332*(high-edge)),
             coord(.826+.165*blend,edge+.584*(high-edge)),
             coord(.715+.255*blend,edge+.853*(high-edge)),
             coord(.579+.341*blend,min(high,.566) if z<-22 else high),
             coord(0,min(high,.556) if z<-22 else high)]
        if previous:
            for i,c in enumerate((0x435058,0x556371,0x78828D,0x97A0B1,0xB4BFCD,
                                  0x555E6E,0xDDE6F2,0xF4F6FD,0xEFF3FB,PEARL,
                                  PEARL,0xE3EAF5,0xDCE4F1,0xD3DEEA,0xB8C0CB)):
                loft(m,previous[i:i+2],p[i:i+2],side,c,7 if i>5 else 0)
        else:
            # Notch under the central socket and separate side lobes.
            last=None
            for u,offset,rise in [(0,.38,.218),(.183,.27,.191),(.31,.173,.125),(.4,.05,.033),
                                  (.51,0,.002),(.71,0,0),(.915,.026,0),(1,.082,.037)]:
                lead=[coord(u,bottom+.008,.72),coord(u,bottom+.02,.693),
                      coord(u,bottom-.015+.12*rise,.488),coord(u,edge-.026+rise,offset+.039),
                      coord(u,edge+.007+rise,offset),
                      coord(u,.53+.116*rise,.08),coord(u,.608,.08)]
                if last:
                    for j,c in enumerate((0x5A677B,0x747E91,0x4F5765,0xD2DDE9,PEARL,0xCED6DF)):
                        loft(m,last[j:j+2],lead[j:j+2],side,c,0 if j<3 else 7)
                last=lead
            # Small cheek closure. Its long upper edge runs under the hood.
            for a,b in zip(p[:14],p[1:15]):
                center=coord(.91,.49,.141)
                m.quad(*(a,b) if side<0 else (b,a),center,center,0xB4BECA,0,"skirt")
            m.box(side*.10,.094,-22.98,side*.946,.413,-22.61,0x48515D,0,"skirt")
        previous = p
    for a,b in zip(ribs[10:15],ribs[11:16]):
        def seam(row,d):
            z,w,y,h,_=row
            return side*(w*flare(z)+.006),.578+d,z
        m.quad(seam(a,0),seam(a,.015),seam(b,.015),seam(b,0),0x49525D,0,"skirt")


def lights(m):
    # Four projector lamps behind a dark visor immediately above the cab glass.
    for sign in (-1,1):
        hood = [(0,5.908,-6.937),(.458,5.899,-6.895),(.779,5.838,-6.88),
                (.979,5.746,-6.85),(1.081,5.604,-6.799)]
        for a,b in zip(hood,hood[1:]):
            def at(p):
                x,y,z = p
                return [(sign*x,5.094-x*x*.07,-11.93+x*x*.061),
                        (sign*x,y-.28,z-4.50),(sign*x,y-.18,-9.78)]
            r,s = at(a),at(b)
            for i, color, layer in ((0,0x112331,0),(1,0x005B60,7)):
                face = (r[i],r[i+1],s[i+1],s[i])
                m.quad(*(face if sign > 0 else face[::-1]),color,layer,"shell")
        for i,x in enumerate((.185,.521,.839)):
            y,z = 5.361-x*x*.138,-11.687-x*x*.068
            r = .139 if i<2 else .091
            def lamp(d,radius,rgb,layer,group):
                m.rod((sign*x,y+.48*d,z-d),(sign*x,y+.48*d+.027,z-d-.032),
                      radius,rgb,layer,group,12)
            lamp(.018,r+.043,0x20343D,0,"shell")
            lamp(.053,r+.018,JOINT,0,"shell")
            lamp(.087,r,0xF4FFFF if i<2 else 0xFFF6EE,2,"headlights" if i<2 else "taillights")



def panel(m, side, distance, z0, z1, y0, y1, color, layer=7, group="shell"):
    x = side*distance
    p, q = (z0, z1) if side > 0 else (z1, z0)
    m.quad((x,y0,p), (x,y1,p), (x,y1,q), (x,y0,q), color, layer, group)


def skin(m, side, z0, z1, y0, y1, outer, inner, group="shell"):
    if z0 >= z1 or y0 >= y1:
        return
    for a, b, paint in ((2, 3.024, PEARL), (3.024, 3.296, PINK), (3.296, 5.32, GREEN)):
        if y1 > a and y0 < b:
            panel(m, side, outer, z0, z1, max(y0,a), min(y1,b),
                  0xFFFFFF if paint == PINK else paint, 11 if paint == PINK else 7, group)
    lining = (0xc8cccb if group in ("door_8_a","door_9_a") else fittings.lining(m)) if group.startswith("door_") else INSIDE
    panel(m, side, inner, z1, z0, y0, y1, lining, 3, group)


def window(m, side, z, width=.98, base=3.405, height=.968, outer=3, inner=2.86, group="shell", blank=False):
    # Four pierced radiused corners and a bevel through the wall, not a dark
    # decal. Narrow radial bands are all clipped to the same rectangular opening.
    l, r, top = z-width*.5, z+width*.5, base+height
    skin(m, side, l, r, 2, base, outer, inner, group)
    skin(m, side, l, r, top, 5.32, outer, inner, group)
    radius = min(.19, width*.29)
    def ring(x, inset):
        result = []
        for cy, cz, q in ((base+radius,l+radius,2),(base+radius,r-radius,3),
                          (top-radius,r-radius,0),(top-radius,l+radius,1)):
            for i in range(4):
                t = (q+i/3)*math.pi/2
                result.append((side*x, cy+math.sin(t)*(radius-inset), cz+math.cos(t)*(radius-inset)))
        return result
    border = ring(outer, 0)
    if blank:
        # E5 U4: on the D/E side of bay 1 the original rounded window and
        # its shadow line survive under the body-colour covering. The wall
        # inside the new luggage rack is flush. There is no transparent pane.
        seal = ring(outer-.010, .023)
        fill = ring(outer-.022, .040)
        for i, a in enumerate(border):
            j = (i+1) % len(border)
            if j % 4:
                k = i//4
                corner = (side*outer, base if k < 2 else top, l if k in (0,3) else r)
                m.quad(a, border[j], corner, corner, GREEN, 7, group)
            m.quad(a, border[j], seal[j], seal[i], 0x156768, 7, "luggage_window")
            m.quad(seal[i], seal[j], fill[j], fill[i], 0x254649, 0, "luggage_window")
        for i in range(7):
            m.quad(fill[i], fill[i+1], fill[-i-2], fill[-i-1], 0x0A7C81, 7, "luggage_window")
        panel(m,side,inner,r,l,base,top,INSIDE,3,"luggage_liner")
        return
    bevel = ring(outer-.016, .036)
    gasket = ring(outer-.019, .064)
    backing = ring(inner, .059)
    liner = ring(inner, 0)
    trim = fittings.lining(m) if group.startswith("door_") and group.split("_")[1] not in ("8","9") else INSIDE
    for i, a in enumerate(border):
        j = (i+1) % len(border)
        if j % 4:
            k = i//4
            corner = (side*outer, base if k < 2 else top, l if k in (0,3) else r)
            m.quad(a, border[j], corner, corner, GREEN, 7, group)
            edge = (side*inner, corner[1], corner[2])
            m.quad(liner[j], liner[i], edge, edge, trim, 3, group)
        m.quad(liner[i], liner[j], backing[j], backing[i], trim, 3, group)
        m.quad(a, border[j], bevel[j], bevel[i], 0x07685D, 7, group)
        m.quad(bevel[i], bevel[j], gasket[j], gasket[i], SEAL, 0, group)
        m.quad(gasket[i], gasket[j], backing[j], backing[i], REVEAL, 3, group)
    for i in range(7):
        m.quad(gasket[i], gasket[i+1], gasket[-i-2], gasket[-i-1], SEAL, 1, group)


def entrance(m, n, side, z, half, ident, toward_front):
    group = f"door_{ident}_{'a' if toward_front else 'b'}"
    crew = ident >= 8
    for sign in (-1,1):
        edge = z+sign*half
        m.box(side*2.859, 2, edge, side*3.001, 5.32, edge-sign*.013, DARK, 0, "shell")
        m.box(side*2.866, 2.025, edge-sign*.013, side*2.994, 5.30, edge-sign*.022, BRUSH, 0, group)
    m.box(side*2.85, 1.982, z-half, side*3.014, 2.017, z+half, BRUSH, 0, "shell")
    m.box(side*2.854, 5.285, z-half, side*3, 5.32, z+half, SEAL, 0, "shell")
    width = .625 if crew else .818
    window(m, side, z, width, 3.662 if crew else 3.687, 1.16, 2.991, 2.888, group)
    for sign in (-1, 1):
        skin(m, side, min(z+sign*(half-.022), z+sign*width*.5),
             max(z+sign*(half-.022), z+sign*width*.5), 2, 5.32, 2.991, 2.888, group)
    if crew:
        crew_labels(m,side,z,group)
        m.box(side*2.98, 3.015, z-.399, side*3.033, 3.36, z-.333, BRUSH, 0, group)
        m.box(side*2.836, 3.12, z-.424, side*2.891, 3.21, z-.187, DARK, 3, group)
        return
    # Exterior car number plate, interior lock cover and door warning lens.
    m.box(side*2.745,2.011,z-half,side*2.855,2.023,z+half,0xe3b742,3,"shell")
    panel(m,side,2.883,z+half-.024,z-half+.024,2.024,2.168,0x9a9b97,3,group)
    panel(m,side,2.881,z+half-.024,z-half+.024,2.163,2.176,0xd5dbda,3,group)
    plate = z + (1 if z < 0 or n == 10 or n == 1 and z < 3 else -1)*(half+.382)
    m.box(side*2.991,4.668,plate-.152,side*3.02,4.934,plate+.152,0x788086,0,"shell")
    passenger_labels(m, n, side, z, plate, group)
    fittings.portal(m,side,z,half,ident,group)
    strip = z+(.29 if n == 10 else -.29)
    panel(m, side, 2.995, strip-.03, strip+.03, 2.32, 2.47, JOINT, 0, group)


def straight(m, n):
    cab = n in (1,10)
    start = -2.1 if cab else -END
    first, pitch, count = WINDOWS.get(n, (-16.435, 1.73, 20))
    doors = DOORS.get(n, (-19.45, 19.45))
    wide = n in (5, 9)
    half = .95 if wide else .66 if n == 10 else .76
    for side in (-1, 1):
        template = section(STATIONS[-1], side)
        # Join roof, skirt, passenger wall and under-floor deck at the same
        # tangent points as the last transition ring on the driving cars.
        a = [(x, y, start) for x,y,_ in template]
        b = [(x, y, END) for x,y,_ in template]
        for i in range(1, len(a)-1):
            if i in range(5,12):
                continue
            if i < 5:
                material = shade(PEARL, (.55,.67,.73,.81,.90)[i])
            else:
                material = shade(GREEN, (1.065,1.09,1.07,1.045,1.022,1.012,1,.99,.986,.98)[i-12])
            loft(m,a[i:i+2],b[i:i+2],side,material)
        loft(m,[a[5], (side*3, 2, start)], [b[5], (side*3, 2, END)],side,PEARL)
        loft(m,[(side*3, 5.32, start),a[12]], [(side*3, 5.32, END),b[12]],side,GREEN)
        slots = [(first+pitch*i, .49, None) for i in range(count)]
        slots += [(z, half, index+(0 if side < 0 else 4)) for index, z in enumerate(doors)]
        if cab:
            slots.append((-1.55,.55,8 if side<0 else 9))
        cursor = start
        for z, span, ident in sorted(slots):
            assert cursor <= z-span+.0001, (n, z, span, cursor)
            skin(m,side,cursor,z-span,2,5.32,3,2.86)
            if ident is None:
                window(m,side,z,blank=n<9 and side>0 and z==first)
            else:
                # A plug leaf slides into a solid service bay, away from the adjacent window.
                front = z < 0
                entrance(m,n,side,z,span,ident,front)
            cursor = z+span
        skin(m,side,cursor,END,2,5.32,3,2.86)
        # LED and separate raised stainless rim. The face receives the live route.
        z = max(doors)-2.643 if n!=10 else 4.90
        # E514-9: 33 x 10 px above a window, versus an 86 px high passenger door.
        m.box(side*2.981,4.842,z-.655,side*3.014,5.252,z+.655,0x0A6357,5,"shell")
        m.box(side*3.014,4.855,z-.63,side*3.028,5.239,z+.63,SEAL,0,"shell")
        m.screen((side*3.031,5.047,z),(0,0,-side*1.196),(0,.33,0),10)
        fittings.side_lens(m, side, first if n != 10 else 14.06)
        stock_labels(m, n, side)
        equipment_labels(m,n,side)
        for end in ([END] if cab else [-END, END]):
            for j in range(2, len(a)-1):
                p, q = a[j:j+2]
                m.quad((p[0],p[1],end),(q[0],q[1],end),(q[0]*.96,q[1],end),
                       (p[0]*.96,p[1],end), DARK,0,"skirt")
    # Structural beams, access hatches and inner coupling faces.
    m.box(-2.63,1.69,-8.1 if cab else -END,2.63,1.894,END, DARK,0,"skirt")
    for z in (0, 5.7, -5.7):
        m.box(-2.32,.461,z-2.75,2.32,1.695,z+2.75, 0x4F5D63,0,"skirt")
    for end in ([1] if cab else [-1,1]):
        m.box(-.372,.912,end*21.76,.372,1.39,end*22.385, DARK,0,"skirt")
        m.box(-.49,.886,end*22.18,.49,1.407,end*22.33, JOINT,0,"skirt")

def lettering(m, text, height, ink, bg=None, padding=3):
    font = m.atlas.font(height)
    x, y, right, bottom = font.getbbox(text)
    image = Image.new("RGBA", (right-x+2*padding, bottom-y+2*padding), bg)
    ImageDraw.Draw(image).text((padding-x,padding-y), text, fill=ink, font=font)
    return image


def label(m, side, z, y, w, h, key, image, group="shell", inside=False, x=None):
    d = x if x is not None else (2.876 if inside else 3.013)
    m.decal((side*d,y,z), (0,0,side*(w if inside else -w)), (0,h,0),
            "outside-"+str(key), image, 3 if inside else 5, group)


def crew_labels(m, side, z, group):
    for inside in (False, True):
        image = lettering(m, "乗務員室", 30, "#2a373f" if inside else "white")
        label(m,side,z,3.427,.66,.168,"crew-"+str(inside),image,group,inside,x=2.876 if inside else 3.002)
    label(m,side,z,2.724,.511,.118,"staff",lettering(m,"CREW ONLY",18,"#42525a"),group,x=3.002)
    label(m,side,z,4.992,.289,.163,"formation",lettering(m,"U4",25,"white"),group,x=3.002)


def pictogram(m, name):
    plate = Image.new("RGBA", (96,96))
    d = ImageDraw.Draw(plate)
    if name == "smoke":
        d.ellipse((1,1,94,94),"white",outline="#e62439",width=9)
        d.rectangle((19,53,69,61),"#20282a")
        d.rectangle((72,53,77,61),"#f25739")
        d.line([(72,46),(66,39),(70,31),(62,24)],"#22252b",4)
        d.line([(18,18),(78,78)], "#e62439", 10)
    elif name == "access":
        d.rounded_rectangle((0,0,95,95),9,"#135499","white",3)
        d.ellipse((29,8,46,25),"white")
        d.arc((15,35,66,86),6,279,"white",7)
        d.line([(39,26),(44,56),(65,56),(76,78),(85,74)],"white",7)
        d.line([(40,39),(62,39)],"white",6)
    elif name == "green":
        for x,y in ((25,22),(71,22),(25,59),(71,59)):
            d.rounded_rectangle((x-20,y-17,x+20,y+17),10,"#95eb60", "white", 3)
        d.polygon([(48,19),(69,39),(48,61),(26,39)],"#95eb60")
        d.line([(18,12),(78,67)], "white", 3)
        d.line([(78,12),(18,67)], "white", 3)
        d.text((48,86),"GREEN CAR",anchor="mm",font=m.atlas.font(14),fill="white")
    elif name == "gran":
        # The gold class emblem is beside the car number, above the tourism decal.
        for i in range(6):
            a=i*math.pi/3
            def p(r,ang):
                return (48+r*math.cos(a+ang),37+r*math.sin(a+ang))
            d.polygon([p(15,-.14),p(34,-.54),p(34,.39),p(18,.81)],"#e7c784")
            d.line([p(15,-.14),p(34,-.54),p(34,.39)],"#fff2c4",2)
        d.text((48,82),"GranClass",anchor="mm",font=m.atlas.font(16),fill="#f1d69a")
    elif name == "tohoku":
        plate=Image.new("RGBA",(192,96))
        d=ImageDraw.Draw(plate)
        d.rounded_rectangle((0,0,191,95),9,"white",outline="#e8e7e6",width=2)
        d.ellipse((131,31,166,69),"#A52035")
        d.ellipse((137,32,170,62),"white")
        d.polygon([(145,51),(154,47),(171,50),(166,56),(156,54),(143,65)],"#A52035")
        d.polygon([(138,39),(164,18),(154,38),(162,35),(141,56),(151,40)],"#D6AC5C")
        d.polygon([(166,46),(181,36),(171,52)],"#D4A959")
        for word,y,size in (("Treasureland",26,15),("TOHOKU",47,24),("J A P A N",69,16)):
            d.text((63,y),word,anchor="mm",font=m.atlas.font(size),fill="#58433c")
    elif name == "hand":
        d.rounded_rectangle((0,0,95,95),8,"#ffdf37", "#162631",4)
        d.polygon([(48,6),(87,77),(9,77)],"#232629")
        d.polygon([(48,18),(78,72),(18,72)],"#ffdf37")
        d.rectangle((45,32,52,56),"#27282c")
        d.ellipse((44,59,53,68),"#27282c")
    return plate


def passenger_labels(m, n, side, z, plate, group):
    direction = 1 if plate > z else -1
    label(m,side,plate,4.80,.255 if n == 10 else .153,.217,n,lettering(m,str(n),55,"white"),x=3.031)
    label(m,side,plate+direction*.286,4.807,.172,.172,"smoke",pictogram(m,"smoke"))
    if n in (5,9):
        label(m,side,plate,3.925,.375,.375,"access",pictogram(m,"access"))
    if n in (9,10):
        kind = "green" if n == 9 else "gran"
        if n == 10:
            label(m,side,plate+direction*.695,4.798,.42,.42,kind,pictogram(m,kind))
        else:
            label(m,side,plate+direction*.82,3.912,.768,.768,kind,pictogram(m,kind))
    # Small jamb-side pictogram only on the inner face of the moving leaf.
    if n == 10:
        label(m,side,z-side*.485,4.458,.075,.086,"hand",pictogram(m,"hand"),group,True)
    else:
        label(m,side,z-.48,3.865,.122,.122,"hand",pictogram(m,"hand"),group,True)


def stock_labels(m, n, side):
    data = ("523-4","526-104","525-4","526-204","525-404",
            "526-304","525-104","526-404","515-4","514-4")
    label(m,side,9.3 if n in (1,10) else 1.45,2.47,1.666,.272,"unit"+str(n),
          lettering(m,"E"+data[n-1],32,"#465968"))
    if n in (1,10):
        label(m,side,2.64 if n==10 else 3.12,3.729,1.75,.90,"tohoku",pictogram(m,"tohoku"))
        falcon(m,side,n)


def roof_trim(m,n):
    start = -1.3 if n in (1,10) else -21.64
    for side in (-1,1):
        for x0,x1,paint in ((.275,.736,0x47515F),(.736,.77,0x273D4F),(2.007,2.061,0x345A5E)):
            def strip(x,z):
                ring = section(STATIONS[-1],1)
                for a,b in zip(ring[12:],ring[13:]):
                    if a[0] >= x >= b[0]:
                        return (x*side,a[1]+.011+(b[1]-a[1])*(x-a[0])/(b[0]-a[0]),z)
            lo,hi = (x0,x1) if side > 0 else (x1,x0)
            m.quad(strip(lo,start),strip(lo,21.63),strip(hi,21.63),strip(hi,start),paint,7,"roof")
    for z in (15.31,20.84):
        m.box(-1.65,6.42,z-.173,1.65,6.509,z+.173,0x84959A,0,"roof")
        for x in (-1.48,-1,-.54,0,.54,1,1.48):
            m.box(x-.048,6.50,z-.108,x+.048,6.535,z+.108,0x45545B,0,"roof")


# U1 / U9 / U38 side elevations in RailFile. Z coordinates in the same local frame
# as the doors. The E514 is reversed. Repeat the photographed side on the far side
# where a matching photograph of the other bank was unavailable.
E526 = [-21.8,-20.82,-18.94,-16.84,-14.25,-12.1,-9.25,-7.25,-5.3,-3.98,-2.82,
        -1.39,.6,1.77,2.71,3.95,5.19,6.13,6.92,7.82,9.81,11.95,14.21,16.76,18.91,20.82,21.8]
E525 = [-21.8,-20.82,-18.94,-16.84,-14.25,-12.1,-9.25,-7.29,-5.71,-3.8,-2.37,-1.35,
        1.09,2.07,3.12,4.1,4.96,7.37,9.81,11.95,14.21,16.76,18.91,19.66,20.3,21.8]
E515 = [-21.8,-20.82,-18.94,-16.84,-14.25,-12.1,-9.25,-7.25,-5.49,-4.51,-3.27,
        -2.07,-1.09,.86,2.37,3.12,4.1,4.96,7.37,9.81,11.95,14.21,16.76,18.91,19.66,20.3,21.8]
E514 = [(x-632.3)/25.18 for x in (162,211,223,277,332,383,431,481,533,569,595,
        656,679,742,766,815,867,938,991,1056,1106,1160,1180)]
E523 = [(566-x)/25.14 for x in (1040,988,925,870,809,760,709,671,637,623,601,
        542,495,452,426,400,354,318,264,210,145,89,71,19)]


def skirt_layout(n):
    # Boundary stations, vent ranges, flanged doors. Remaining bays are plain.
    if n == 1:
        return E523, [(2,6),(8,9),(10,11),(20,21)], [6,7,17]
    if n == 10:
        return E514, [(4,7),(8,9),(10,11),(12,13),(14,16),(20,21)], [7,16]
    if n in (3,9):
        return E515, [(1,2),(6,8),(9,11),(12,14),(15,16),(17,19),(23,24)], [5,8,11,19]
    if n in (5,7):
        return E525, [(1,2),(6,10),(11,12),(14,15),(16,18),(22,23)], [5,10,12,18]
    return E526, [(1,2),(6,13),(14,16),(18,20),(24,25)], [5,13,16,20]


def apron_plate(kind, width):
    # Opaque original paint with recessed seams, quarter-turn locks and punched slots.
    w,h = width,104
    img = Image.new("RGBA",(w,h),"#c1cbd3")
    d = ImageDraw.Draw(img)
    for y in range(h):
        c = int(199 - 34*(y/h)**1.6)
        d.line((0,y,w-1,y), (c-6,c+2,c+9))
    d.line((0,0,w-1,0),"#4b5966",2)
    d.line((0,3,w-1,3),"#eef5fa")
    d.line((0,0,0,h-1),"#5f6a73",2)
    d.line((3,2,3,h-1),"#e3ebef")
    d.line((0,h-4,w,h-4),"#667582",2)
    d.line((0,h-2,w,h-2),"#d3dee8")
    for x in range(8,w-4,29):
        d.rounded_rectangle((x,1,x+4,6),1,"#75808a")
        d.point((x+2,2),"#eef4f9")
    if kind in ("slots","rim"):
        col = "#50616a" if kind=="rim" else "#98a8af"
        d.rounded_rectangle((6,13,w-6,93),4,outline=col,width=3)
        d.rectangle((9,16,w-9,90),outline="#e6eef3",width=2)
        for y in range(20,90,5 if kind=="slots" else 13):
            d.line((11,y,w-11,y),col,2)
            d.line((11,y+2,w-11,y+2),"#bec9d2")
        if w>136:
            d.line((w//2,17,w//2,91),"#87959e",4)
            d.line((w//2+2,17,w//2+2,91),"#dbe1e6",2)
    else:
        for x in (10,w-10):
            for y in (20,81):
                d.ellipse((x-2,y-2,x+2,y+2),"#5c6973")
                d.line((x-1,y,x+1,y),"#edf5fb")
        if kind in ("bogie","small"):
            # U9 has three narrow intakes over each truck. The middle one is taller.
            x = max(6,(w-136)//2)
            bottom = 68 if kind=="bogie" else 46
            d.rectangle((x,24,w-x,bottom),fill="#acbac4",outline="#94a0ab")
            for y in range(26,bottom-1,4):
                d.line((x+2,y,w-x-2,y),"#687984")
                d.line((x+2,y+1,w-x-2,y+1),"#e0e8ed")
        else:
            d.rounded_rectangle((w//2-6,30,w//2+6,37),2,"#e5edf0","#68747f")
            d.line((w//2-3,34,w//2+3,34),"#323e49",2)
        d.line((6,12,w-6,12),"#a2afb9")
    return img


def skirt_panels(m, n, side):
    bounds, vents, framed = skirt_layout(n)
    # Follow the taper and rounded cross section so the plate cannot disappear
    # inside the skirt when seen from the side. UVs are continuous across rings.
    rings = [section(r,side) for r in STATIONS if r[0] >= -19] if n in (1,10) else []
    def strip(z):
        if not rings or z >= -2.1:
            ring = section(STATIONS[-1],side)
        else:
            a,b = next((a,b) for a,b in zip(rings,rings[1:]) if a[0][2]<=z<=b[0][2])
            t = (z-a[0][2])/(b[0][2]-a[0][2])
            ring = [(p[0]+(q[0]-p[0])*t,p[1]+(q[1]-p[1])*t,z) for p,q in zip(a,b)]
        result=[]
        base=max(.258,ring[1][1]+.012)
        for level in (.258,.315,.446,.623,.829,1.047,1.234):
            y=base+(level-.258)*(1.234-base)/.976
            for p,q in zip(ring[:8],ring[1:9]):
                if p[1] <= y <= q[1] and q[1]>p[1]:
                    x=p[0]+(q[0]-p[0])*(y-p[1])/(q[1]-p[1])
                    result.append((x+side*.018,y,z))
                    break
        return result
    for i,(start,end) in enumerate(zip(bounds,bounds[1:])):
        kind = "slots" if any(a<=i<b for a,b in vents) else "rim" if i in framed else "plate"
        center = abs((start+end)/2)
        if kind=="plate" and 12.4<center<18.8 and end-start>1.5:
            kind = "bogie" if abs(center-15.45)<1.1 else "small"
        width = max(48,min(256,round((end-start)*5)*16))
        key = ("apron",kind,width)
        u0,v0,u1,v1 = m.atlas.rects.get(key) or m.atlas.decal(key,apron_plate(kind,width))
        zs=[start]+[r[0][2] for r in rings if start<r[0][2]<end]+[end]
        def u(z): return u0+(u1-u0)*(z-start)/(end-start)
        def v(y): return v1+(v0-v1)*(y-.258)/.976
        for a,b in zip(zs,zs[1:]):
            left,right=strip(a),strip(b)
            for j in range(min(len(left),len(right))-1):
                lo,hi=left[j][1],left[j+1][1]
                mat=(u(a),v(hi),u(b),v(lo))
                m.quad(left[j],right[j],right[j+1],left[j+1],mat,0,"skirt")



def equipment_labels(m,n,side):
    cab = n in (1,10)
    skirt_panels(m,n,side)
    # The wide accessible doors on E525-400 occupy part of the standard
    # inspection panel locations. Keep both hatch rims and studs on the body.
    centers = (-8.05,-4.27,6.24,15.66) if cab else (-16.6,-4.37,5.39,12.77)
    if n == 5:
        centers = (-17.32,-4.37,5.39,12.23)
    for center in centers:
        width = .935 if center != -4.27 else 1.387
        x = 3.005 if center >= -2 else 2.99
        for edge in (-1,1):
            panel(m,side,x,center+edge*width/2-.006,center+edge*width/2+.006,2.061,2.596,BRUSH,0,"skirt")
        for y in (2.061,2.59):
            panel(m,side,x,center-width/2,center+width/2,y,y+.011,BRUSH,0,"skirt")
            for dz in (-width*.41,width*.41):
                v = y+.048 if y<2.3 else y-.037
                panel(m,side,x+.005,center+dz-.013,center+dz+.013,v,v+.019,JOINT,0,"skirt")
        panel(m,side,x+.006,center+.187,center+.254,2.311,2.332,JOINT,0,"skirt")
    if n == 10:
        # A narrow galley hatch behind the GranClass saloon is not a passenger entrance.
        for edge in (17.78,18.71):
            panel(m,side,3.007,edge-.008,edge+.008,2.035,5.236,JOINT,0)
        for y in (2.046,5.236):
            panel(m,side,3.008,17.78,18.71,y,y+.018,JOINT,0)
        panel(m,side,3.011,18.02,18.47,3.66,4.816,SEAL,0)
        panel(m,side,3.017,18.061,18.424,3.71,4.765,0x38565B,0)
        panel(m,side,3.013,17.846,18.61,2.026,2.08,0x627483,0)


def emblem_art(hokkaido):
    """Metal inlays and lettering in front-view coordinates. The mesh sets the reading direction."""
    size, aa = (596, 236), 3
    image = Image.new("RGBA", tuple(k * aa for k in size))
    draw = ImageDraw.Draw(image)
    # Each badge has its own drawing grid. Leave a gutter for point sampling in the train atlas.
    left, top, w, h = (110, 246, 1340, 580) if hokkaido else (49, 42, 598, 227)
    sx, sy = image.width / w, image.height / h

    def point(x, y):
        return round((x - left) * sx), round((y - top) * sy)

    def path(start, *segments):
        """A list of straight endpoints or cubic controls followed by an endpoint."""
        out = [start]
        for segment in segments:
            if len(segment) == 2:
                out.append(segment)
                continue
            x, y = out[-1]
            a, b, c, d, u, v = segment
            for i in range(1, 37):
                t = i / 36
                s = 1 - t
                out.append((s**3*x + 3*s*t*(s*a + t*c) + t**3*u,
                            s**3*y + 3*s*t*(s*b + t*d) + t**3*v))
        return out

    def paint(points, colour):
        draw.polygon([point(*p) for p in points], colour)

    def edge(points, colour, width=1):
        draw.line([point(*p) for p in points], colour, round(width * aa), joint="curve")

    def metal(points, stops):
        # A reflection across the pressed metal. Restrict each ramp to its own silhouette.
        mask = Image.new("L", image.size)
        ImageDraw.Draw(mask).polygon([point(*p) for p in points], 255)
        ramp = Image.new("RGB", image.size)
        lines = ImageDraw.Draw(ramp)
        for (y0, c0), (y1, c1) in zip(stops, stops[1:]):
            y0, y1 = point(0, y0)[1], point(0, y1)[1]
            for y in range(max(0, y0), min(y1, image.height)):
                t = (y - y0) / (y1 - y0)
                rgb = tuple(round((1-t)*a + t*b) for a, b in zip(c0, c1))
                lines.line((0, y, image.width, y), fill=rgb)
        image.paste(ramp, mask=mask)

    def title(x, y, width, height, name, box, shadow):
        # Separate joined JR monogram. Using ordinary type for J and R breaks the top crossbar.
        jr = path((0, 10), (6, 10), (6, 17), (6, 23, 19, 23, 19, 17), (19, 0),
                  (40, 0), (50, 0, 51, 15, 40, 15), (49, 26), (40, 26),
                  (30, 12), (30, 10), (39, 10), (43, 10, 43, 6, 39, 6),
                  (25, 6), (25, 18), (25, 30, 0, 30, 0, 18))
        shape = [(x+a*width/49, y+b*height/27) for a, b in jr]
        paint([(a+aa/sx, b+aa/sy) for a, b in shape], shadow)
        paint(shape, "#f5f4f2")
        font = Palette.font(68)
        a, b, c, d = font.getbbox(name)
        glyphs = Image.new("L", (c-a, d-b))
        ImageDraw.Draw(glyphs).text((-a, -b), name, fill=255, font=font)
        x0, y0 = point(*box[:2])
        x1, y1 = point(*box[2:])
        mask = glyphs.resize((x1-x0, y1-y0), Image.Resampling.LANCZOS)
        image.paste(shadow, (x0+aa, y0+aa, x1+aa, y1+aa), mask)
        image.paste("#f0eff0", (x0, y0, x1, y1), mask)

    if hokkaido:
        shade, rim, light = "#50354e", "#96839f", "#f3eff6"
        # The elliptical frame is interrupted at both wings.
        arc = path((178, 696), (3, 451, 464, 248, 849, 285), (840, 298),
                   (479, 275, 23, 456, 178, 696))
        paint(arc, "#5d516b")
        paint(path((178, 696), (3, 451, 464, 248, 849, 285), (840, 292),
                   (458, 264, 12, 452, 178, 696)), "#b8bbd3")
        paint(path((934, 304), (939, 294), (1111, 315, 1348, 403, 1387, 533),
                   (1334, 409, 1127, 332, 934, 304)), shade)
        paint(path((935, 301), (939, 294), (1111, 315, 1348, 403, 1387, 533),
                   (1332, 400, 1128, 328, 935, 301)), "#dad6e1")

        # Two ridges on the upper wing with a deep, rounded saddle between them.
        wing = path((397, 572), (402, 565), (461, 542, 546, 526, 608, 443), (650, 436),
                    (569, 577, 747, 448, 868, 274), (941, 261),
                    (918, 310, 862, 409, 908, 459), (966, 530, 1169, 555, 1318, 554),
                    (1298, 576))
        paint([(x+4, y+5) for x, y in wing], "#443547")
        metal(wing, [(250,(72,54,74)), (359,(94,77,99)), (444,(174,153,175)),
                     (495,(226,214,230)), (582,(169,163,183))])
        face = path((397, 572), (402, 565), (461, 542, 546, 526, 608, 443), (626, 448),
                    (544, 606, 766, 478, 894, 286), (897, 286),
                    (861, 361, 823, 433, 883, 479), (962, 541, 1162, 558, 1304, 561),
                    (1293, 575))
        metal(face, [(250,(183,207,232)), (366,(137,167,204)), (454,(189,192,218)),
                     (524,(221,211,232)), (584,(242,237,245))])
        paint(path((402, 565), (461, 542, 546, 526, 608, 443), (621, 450),
                   (581, 521, 489, 547, 402, 565)), "#d3d3e4")
        paint(path((650, 436), (569, 577, 747, 448, 868, 274), (893, 285),
                   (756, 482, 544, 606, 626, 448)), "#d2d5e8")
        edge(path((621, 449), (554, 604, 757, 483, 894, 286)), light, 1.2)
        paint([(609,443),(650,436),(625,450)], light)
        paint([(868,274),(941,261),(894,286)], light)
        paint([(1293,575),(1304,561),(1318,554),(1298,576)], rim)

        def ribbon(outline, colour="#e3e1ef"):
            paint([(x+4, y+6) for x, y in outline], shade)
            paint(outline, colour)
        # Short beak, paired streamlines and the three tapering lower feathers.
        ribbon(path((231,660),(235,614),(244,606),(259,602),(271,585),(480,587),
                    (424,595,339,615,287,653),(255,647)), "#c9c2d8")
        paint([(231,660),(244,606),(271,585),(276,601),(257,621)], light)
        paint(path((231,660),(255,622),(332,623),(287,653),(255,647)), "#86718d")
        ribbon(path((152,752), (354,621,429,585,649,585), (1289,588), (1277,599),
                    (636,599), (443,598,350,658,206,740)))
        ribbon(path((195,765), (407,648,465,609,655,611), (1268,613), (1254,625),
                    (641,625), (470,625,394,676,246,755)))
        ribbon(path((229,780), (455,642,497,637,681,636), (1250,632), (1237,647),
                    (1066,666,810,718,661,808), (647,789), (804,699,960,672,1124,649),
                    (980,664,780,707,641,775), (616,741), (719,690,894,658,1047,646),
                    (870,653,748,675,607,728), (564,681,565,661,490,677),
                    (438,690,411,708,375,721), (450,735)), "#d5cfe2")
        for x,y,dx,dy in [(607,728,-29,-33),(641,775,-25,-34),(661,808,-14,-19)]:
            paint([(x,y),(x+6,y-9),(x+dx+7,y+dy-7),(x+dx,y+dy)],light)
        for row, (x,y,span,depth) in enumerate(((1329,556,28,20),(1302,588,27,12),
                                                 (1282,612,27,12),(1262,631,26,11))):
            for j in range(3):
                a = x + (0, 41, 79)[j]
                b = a + span - 4*j
                k = depth * .82
                ribbon([(a,y),(b,y),(b-k,y+depth),(a-k,y+depth)])
                paint([(a,y),(b,y),(b-6,y+5),(a-4,y+5)], "#aba2bc")
        title(789,786,48,27,"HOKKAIDO RAILWAY COMPANY",(885,781,1408,812),shade)
    else:
        blue, rim = "#064e84", "#a5b5ce"
        paint(path((67,191),(31,98,240,49,391,68),(360,70),
                   (216,60,50,121,76,183)), blue)
        paint(path((64,185),(33,99,235,49,391,68),(356,67),
                   (214,58,42,117,72,182)), rim)
        paint(path((424,73),(479,82,546,107,577,131),(565,130),
                   (539,106,475,85,424,73)), blue)
        paint(path((432,73),(476,80,535,99,577,131),(570,129),
                   (536,101,477,81,432,73)), "#d4d6df")
        wing = path((62,194), (95,174,129,164,157,157), (243,87,321,87,472,57),
                    (464,63), (379,88,298,113,275,126), (239,166),
                    (325,145,358,204,599,126), (608,139),
                    (377,210,328,155,245,173), (255,181),
                    (322,162,394,218,598,152), (622,167),
                    (406,228,320,173,265,188), (282,195),
                    (348,181,424,231,610,178), (635,195),
                    (432,231,371,199,287,203), (328,224), (171,222,104,211,62,194))
        paint(wing,blue)
        blade = path((65,193),(93,176,125,166,157,157),(244,88,320,86,472,57),
                     (367,83,295,105,257,121),(219,166),(317,145,355,206,588,126),
                     (599,138),(390,206,312,149,223,172),(241,181),
                     (308,163,385,213,598,152),(612,165),
                     (393,223,321,169,248,185),(266,194),
                     (324,182,402,227,610,178),(626,192),
                     (426,225,359,193,273,198),(322,219),(158,217,109,203,65,193))
        metal(blade, [(52,(218,228,235)), (107,(173,188,210)), (159,(228,225,229)),
                      (191,(197,201,211)),(222,(160,178,202))])
        paint(path((65,193),(125,184),(210,169),(254,198),(311,218),
                   (199,215,117,205,65,193)),"#aab9d0")
        paint([(133,179),(150,162),(158,158)],blue)
        edge(path((67,193),(95,175,130,164,152,162)), "#e6eef4",1)
        paint([(162,223),(326,227),(275,256),(283,243)],blue)
        paint([(162,223),(325,227),(276,254),(289,240)],"#bec8d9")
        title(332,212,20,12,"EAST JAPAN RAILWAY COMPANY",(356,211,585,224),blue)
    return image.resize(size, Image.Resampling.LANCZOS)


def falcon(m,side,n):
    for purple,key in ((False,"east"),(True,"hokkaido")):
        # Keep the entire badge between the rearmost movable door and the fairing.
        # E514 has a further service hatch ending at 18.71.
        label(m,side,19.86 if n==1 else 20.21,4.32,3.62 if n==1 else 2.83,1.51 if n==1 else 1.18,
              key,emblem_art(purple),group="emblem_"+key)


def trucks(m):
    for i,pivot in enumerate((-AXLE,AXLE)):
        frame = f"bogie_{i}"
        m.box(-1.74, .817, pivot-.75, 1.74, 1.272, pivot+.75, 0x303C40, 0, frame)
        m.box(-.844, .445, pivot-.816, .844, 1.384, pivot+.816, 0x414C50, 0, frame)
        for side in (-1,1):
            m.box(side*1.566,.753,pivot-2.52,side*1.837,1.211,pivot+2.52,DARK,0,frame)
            m.rod((side*1.461,1.23,pivot), (side*1.461,1.62,pivot), .438, SEAL, 0, frame, 10)
            m.rod((side*1.461,1.523,pivot), (side*1.461,1.626,pivot), .468, JOINT, 0, frame, 10)
        for j,z in enumerate((pivot-2.205,pivot+2.205)):
            wheel = f"wheel_{2*i+j}"
            y = .744
            m.rod((-1.786,y,z),(1.786,y,z),.161,0x475154,0,wheel,10)
            for s in (-1,1):
                # The tread is centred on the fixed Create gauge. The flange faces in.
                for x, w, r, c in ((1.249, .065, .791, JOINT), (1.305,.167,.743,BRUSH),
                                   (1.47,.056,.697,0x48555A), (1.523,.036,.541,0x344247),
                                   (1.56,.07,.265,JOINT), (.761,.103,.51,DARK)):
                    m.rod((s*x,y,z),(s*(x+w),y,z),r,c,0,wheel,20 if r > .6 else 10)
                m.box(s*1.65,.528,z-.236,s*1.94,.998,z+.236,0x505B60,0,frame)
                m.rod((s*1.927,y,z),(s*2.037,y,z),.159,BRUSH,0,wheel,8)
                m.box(s*2.036,y+.003,z-.041,s*2.047,y+.146,z+.041,0xF0D698,0,wheel)


def collector(m):
    # Fairings sit outside the swept envelope of the PS208. The arms and carbon
    # segments themselves are rendered by E5Renderer against the live wire.
    for side in (-1,1):
        sections = [(5.98,6.32),(6.60,6.442),(7.43,6.89),(8.05,7.292),(8.48,7.404),
                    (13.625,7.404),(14.065,7.24),(15.219,6.574),(16.12,6.32)]
        for (z0,h0),(z1,h1) in zip(sections,sections[1:]):
            def edge(z,h):
                return [(side*1.844,6.21,z), (side*1.973,h-.04,z),
                        (side*2.06,h,z), (side*2.128,h-.076,z), (side*2.316,6.184,z)]
            a,b = edge(z0,h0),edge(z1,h1)
            for k,paint in enumerate((JOINT,0xA9BAC1,0xDBE0E5,0xBECAD2)):
                loft(m,a[k:k+2],b[k:k+2],-side,paint,7,"deflector")
        for z in (9.75,11.164):
            m.rod((side*.479,6.383,z),(side*.479,6.647,z),.107,0x526668,0,"insulators")
            for dy in (.415,.485,.555,.625):
                m.rod((side*.479,6+dy,z),(side*.479,6.037+dy,z),.166,0x9DADB0,0,"insulators",10)
    m.box(-.683,6.611,9.547,.683,6.672,11.383,JOINT,0,"insulators")
    for z in (7.61,15.41):
        m.box(-.437,6.441,z-.322,.436,6.581,z+.357,0x526366,0,"insulators")
        for h in range(6):
            y=6.58+h*.071
            m.rod((0,y,z),(0,y+.054,z),.174,BRUSH,0,"insulators",10)
    m.rod((0,7,7.61),(0,6.66,9.8),.035,DARK,0,"insulators")
    m.rod((0,7,15.41),(0,6.66,14.673),.035,DARK,0,"insulators")


def model(n, atlas):
    from e5_interior import interior
    m = Mesh(atlas)
    m.car_number = n
    if n in (1,10):
        nose(m)
    straight(m,n)
    roof_trim(m,n)
    trucks(m)
    if n in (3,7):
        collector(m)
    interior(m,n)
    if n in (1,10):
        # Fit the padded headlining, blinds and light housing under the cab saddle.
        for (group,layer), faces in m.groups.items():
            if group != "cabin":
                continue
            for i,(face,normal,rgb) in enumerate(faces):
                if max(y for _,y,_ in face) <= 4.87 or min(z for _,_,z in face) >= -3.2:
                    continue
                def tuck(p):
                    x,y,z=p
                    f = max(0, min(1, (-3.2-z)/2.0))
                    return x*(1-.235*f), y-.685*f*max(0,y-4.87), z
                faces[i] = tuple(map(tuck,face)), normal, rgb
    return m


if __name__ == "__main__":
    palette = Palette()
    for number in range(1,11):
        model(number,palette).write(ROOT / "mesh" / f"e5_{number}.mesh.gz")
    palette.write(ROOT / "textures/car/e5.png")
