"""Rebuild the block geometry for the native electrification equipment."""
import json
from pathlib import Path

if __package__:
    from .roof_pantograph import generate as generate_pantograph
else:
    from roof_pantograph import generate as generate_pantograph

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources'
ID = 'create_real_trains:'
ART = ROOT / 'assets/create_real_trains'
DATA = ROOT / 'data/create_real_trains'
models = []
colors = dict(case='light_gray_concrete', plate='smooth_stone', steel='iron_block',
              porcelain='white_concrete', socket='gray_concrete', dark='polished_deepslate',
              copper='exposed_copper', warning='yellow_concrete', badge='red_concrete',
              pad='polished_andesite')


def save(path, content, compact=False):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(content, indent=None if compact else 2) + '\n', encoding='utf-8')


def box(texture, x, y, z, dx, dy, dz, angle=0):
    low, high = [x,y,z], [x+dx,y+dy,z+dz]
    faces = {f: {'texture': '#' + texture, 'uv': [1,1,15,15]}
             for f in ['up','down','east','west','north','south']}
    element = {'from': [round(v,3) for v in low], 'to': [round(v,3) for v in high], 'faces': faces}
    if angle:
        element['rotation'] = {'axis': 'z', 'origin': [x+dx/2,y+dy/2,z+dz/2], 'angle': angle}
    models.append(element)


def block(name, scale=.57):
    ref = ID+'block/'+name
    save(ART/f'blockstates/{name}.json', {'variants': {'': {'model': ref}}})
    save(ART/f'models/item/{name}.json', {'parent': ref})
    textures = {k: 'minecraft:block/'+v for k,v in colors.items()}
    textures['particle'] = textures['case']
    model = {'parent': 'minecraft:block/block', 'textures': textures,
             'display': {'gui': {'rotation':[30,225,0], 'translation':[0,-2,0], 'scale':[scale]*3}},
             'elements': models}
    save(ART/f'models/block/{name}.json', model, True)
    models.clear()
    block_loot(name)


def block_loot(name):
    loot = {'type':'minecraft:block', 'pools':[{'rolls':1,'entries':[{'type':'minecraft:item','name':ID+name}],
            'conditions':[{'condition':'minecraft:survives_explosion'}]}]}
    save(DATA/f'loot_table/blocks/{name}.json', loot)


def bushing(x,y,z,discs):
    box('socket',x-1.1,y,z-1.1,2.2,.7,2.2)
    box('steel',x-.48,y+.6,z-.48,.96,discs*.75+1.2,.96)
    for i in range(discs):
        w = 1.13-.04*i
        # Three interlocking slices give the skirt an octagonal plan and a shadowed underside.
        base = y+1+i*.75
        box('case',x-w*.74,base-.09,z-w*.74,1.48*w,.12,1.48*w)
        box('porcelain',x-w,base,z-w*.46,2*w,.23,.92*w)
        box('porcelain',x-.46*w,base+.006,z-w,.92*w,.24,2*w)
        box('porcelain',x-.79*w,base+.012,z-w*.79,1.58*w,.26,1.58*w)
        box('steel',x-.57*w,base+.27,z-.57*w,1.14*w,.116,1.14*w)
    box('socket',x-.43,y+discs*.75+1.65,z-.43,.86,.64,.86)


def plant_model():
    # A 3 x 3 x 4 transformer split across two baked models. Never exceed
    # vanilla's -16..32 model bounds, including the top of the bushings.
    parts = models.copy()
    models.clear()
    for layer in (0,1):
        for element in parts:
            a, b = element['from'], element['to']
            lo = max(0, a[1]*2.65 - 32*layer)
            hi = min(32, b[1]*2.65 - 32*layer)
            if lo >= hi:
                continue
            pos = lambda n: round(8+(n-8)*2.96,3)
            models.append({**element, 'from':[pos(a[0]),round(lo,3),pos(a[2])],
                           'to':[pos(b[0]),round(hi,3),pos(b[2])]})
        if layer==0:
            block('railway_substation',.245)
        else:
            save(ART/'models/block/railway_substation_top.json',
                 {'parent':'minecraft:block/block','textures':palette(),'elements':models},True)
            models.clear()
    save(ART/'models/block/railway_substation_shell.json',
         {'textures':{'particle':'minecraft:block/light_gray_concrete'},'elements':[]})
    save(ART/'blockstates/railway_substation_part.json',
         {'variants':{'part='+str(n):{'model':ID+'block/railway_substation_'+('top' if n==22 else 'shell')}
                      for n in range(36)}})
    save(ART/'models/item/railway_substation.json',
         {'parent':'minecraft:block/block','textures':palette(),'elements':parts,
          'display':{'gui':{'rotation':[30,225,0],'translation':[0,-2,0],'scale':[.5]*3}}},True)


def palette():
    return {**{k: 'minecraft:block/'+v for k,v in colors.items()},'particle':'minecraft:block/light_gray_concrete'}


# Ribbed bushings, fin bank, conservator and terminal cabinet.
for parent in (True,False):
    y = 13 if parent else 10
    box('pad',0,0,0,16,1.5,16)
    for x in (2,12):
        box('dark',x,1.5,1,2,1.5,14)
    box('case',2,3,2,12,y-3,12)
    box('plate',1.5,y,1.5,13,1,13)
    for x in (1,14):
        box('socket',x,4,3,1,y-5,10)
        for z in range(3,14):
            box('steel',x-1,4,z-.15,3,y-4,.36)
    for z in (1,14):
        box('steel',3,4,z,5,y-5,1)
        box('socket',6.8,6,z-.17,.4,1.3,1.35)
        box('warning',4, y-3,z-.2,2,.9,1.4)
        box('socket',9,4,z,4,y-5,1)
        for x in range(9,14):
            box('case',x-.2,4,z-.4,.38,y-5,1.8)
    for x in (4,8,12):
        bushing(x,y+1,5,8 if parent else 5)
    if parent:
        for x in (4,12):
            box('socket',x,y+1,11,.7,2,.6)
        box('case',1,y+3,9,14,3.6,4.4)
        box('steel',1,y+2.4,9.6,14,4.8,3.2)
        box('steel',6.8,y+7,10,2.4,.6,2.4)
        for x in (0,14):
            box('socket',x,6,6,2,4,4)
            box('steel',x,7,7,2,2,2)
    else:
        for x in (4,8,12):
            bushing(x,y+1,11,5)
            box('copper',x-.3,y+6.9,5,.6,.4,6)
    # Recessed instruments, hinges, warning plate, straps and oil pipes.
    for z in (.78,15.22):
        box('dark',3.7,5.1,z-.06,2.15,.85,.12)
        box('badge',4,5.35,z-.1,.43,.33,.2)
        box('porcelain',4.62,5.35,z-.1,.97,.33,.2)
        for h in (4.8,y-4.5):
            box('socket',3.1,h,z-.05,.29,.75,.1)
        for i in range(4):
            box('dark',4.1+i*.44,y-2.74,z-.08,.21,.43,.16)
        for x in (9,12.8):
            box('plate',x,4,z-.2,.22,y-5,.39)
    if parent:
        for x in (2.5,12.9):
            box('socket',x,y+2.32,9.48,.43,4.99,3.5)
            box('socket',x,y+2.86,8.92,.43,3.92,4.57)
        for x in (4,8,12):
            box('socket',x-.13,y+9.03,5,.26,.29,2.7)
            box('copper',x-.13,y+1.1,7.45,.26,8.18,.26)
            box('socket',x-.53,y+1,6.92,1.06,.78,1.06)
        for z in (2.5,13.2):
            box('copper',2.4,2.8,z,.26,11.5,.26)
            box('socket',1.99,8.9,z-.4,1.06,.75,1.06)
        for h in (1.4,12.8):
            for x in (2.3,13.4):
                box('dark',x,h,1.45,.46,.33,13)
        # Rain hood, cabinet louvres, base bolts and the piping down the side of the radiator.
        for z in (.63,15.23):
            box('plate',2.82,y-.94,z,5.47,.18,.48)
            for i in range(4):
                box('socket',4.13,7.07+.36*i,z+.074,2.08,.126,.24)
            for h in (4.14, y-1.62):
                for x in (3.29,7.4):
                    box('dark',x,h,z+.13,.16,.16,.21)
        for x in (1.86,13.83):
            for z in (1.54,13.98):
                box('steel',x,1.5,z,.5,.27,.5)
                box('socket',x+.08,1.77,z+.08,.34,.26,.34)
        for z in (2.24,13.48):
            box('plate',1.32,3.14,z,.47,10.31,.48)
            box('steel',1.32,13.34,z,3.36,.45,.48)
            for h in (4.26,10.65):
                box('socket',1.2,h,z-.1,.7,.41,.68)
        plant_model()
    else:
        for x in (3.36,11.92):
            box('steel',x,1.5,1.72,.55,8.6,.52)
            for h in (3.65,8.85):
                box('socket',x-.06,h,1.6,.7,.4,.66)
        block('relay_substation',.63)

for x in (4,11):
    for z in (4,11):
        box('plate',x,0,z,1,16,1)
for bottom in (0,8):
    for z in (4,11):
        box('socket',4,bottom,z,8,.6,1)
        for angle in (45,-45):
            box('case',7.7,bottom-.8,z+.2,.6,9.6,.65,angle)
    for x in (4,11):
        box('case',x,bottom+4,4,1,.7,8)
block('catenary_mast',.72)

box('socket',2,1,1,12,2,14)
box('case',2,4,2,12,8,12)
for x in range(3,14,2):
    box('dark',x,3,1,1,10,14)
    box('case',x,2,2,1,12,12)
box('steel',0,6,6,16,4,4)
box('warning',6,6,0,4,3,1.2)
block('traction_motor',.67)

# Kept separate so the animated block and the folded item share one base.
generate_pantograph()
block_loot('pantograph')

for name in ('high_capacity_wire', 'high_capacity_wire_spool'):
    for x in (2,12):
        if name.endswith('spool'):
            box('socket',x,1,1,2,14,14)
    for x in range(4,12):
        box('copper',x,3,3,.91,10,10)
        box('copper',x,4,2,.91,8,12)
        box('copper',x,2,4,.91,12,8)
    box('dark',1,6,6,14,4,4)
    save(ART/f'models/item/{name}.json',{'parent':'minecraft:block/block','textures':{k: 'minecraft:block/'+v for k,v in colors.items()},'elements':models},True)
    models.clear()
for name, color in [('feeder_wire','copper'),('station_cable','socket')]:
    for x in (2,12):
        box('dark',x,1,1,2,14,14)
        box('steel',x-.1,6,6,2.2,4,4)
    for z in (2,13):
        for x in range(4,12):
            box(color,x,3,z,.92,10,1)
            if z==2:
                box(color,x,2,2.5,.92,1,11)
                box(color,x,13,2.5,.92,1,11)
    for x in (4,10):
        box('warning' if name=='feeder_wire' else 'case',x,2,1.89,1.2,12,12.22)
    save(ART/f'models/item/{name}.json',{'parent':'minecraft:block/block','textures':palette(),'elements':models},True)
    models.clear()
save(ART/'models/item/electrified_track.json',{'parent':'create:item/track'})

parts = dict(I='create:iron_sheet', S='create:shaft', C='create:copper_sheet',
             W=ID+'high_capacity_wire', T='create:track', E='create:electron_tube',
             B='create:brass_casing', A='create:andesite_alloy', P=ID+'catenary_mast',
             M='minecraft:smooth_stone', Q='minecraft:quartz')


def recipe(name, pattern, count=1):
    keys = {c:{'item':parts[c]} for c in sorted(set(''.join(pattern)) - {' '})}
    save(DATA/f'recipe/{name}.json', {'type':'minecraft:crafting_shaped','category':'misc',
         'pattern':pattern,'key':keys,'result':{'id':ID+name,'count':count}})


recipe('railway_substation',['QWQ','SBS','MEM'])
recipe('relay_substation',['QWQ','ICI','MMM'])
recipe('catenary_mast',['I I',' A ','I I'],4)
recipe('electrified_track',['TTT','WPW','TTT'],6)
recipe('traction_motor',['ICI','SAS','ICI'])
recipe('pantograph',[' W ','I I','QAQ'])
recipe('feeder_wire',[' W ','WSW',' Q '])
recipe('station_cable',[' I ','WSW',' I '])
