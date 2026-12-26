"""Verify the actual shipped J13 mesh, not just the procedural source geometry."""
from math import sin,cos,radians
from n700s_interior import ORDINARY,GREEN,COUNTS,FIRST,CAPACITY
from n700s_front import lower_section,profile
from pathlib import Path
from struct import unpack_from
from collections import Counter
from PIL import Image
import gzip,numpy as np
root=Path(__file__).resolve().parents[1]/'src/main/resources/assets/create_real_trains'
atlas=np.asarray(Image.open(root/'textures/car/n700s.png'))
assert atlas.shape==(2048,2048,4)
f=np.dtype([('norm','i1',3),('vertices',[('xyz','>i2',3),('uv','>u2',2)],4)])
assert f.itemsize==43
# The apron is swept inwards, with different wheel clearances at bogies.
for z,expected in ((-24.44,24.9),(-19.25,26.4),(0,29.3),(15.4,35.5)):
    if z < -12.18:
        width,belly,split=profile(z)[:3]
    else:
        width,belly,split=3,.380,1.514
    ring=lower_section(width,split,belly,z,z < -12.18)
    angles=[np.degrees(np.arctan2(a[0]-b[0],a[1]-b[1])) for a,b in zip(ring[:5],ring[1:6])]
    assert all(0<a<b<75 for a,b in zip(angles,angles[1:]))
    mean=np.degrees(np.arctan2(width-ring[5][0],split-ring[5][1]))
    assert abs(mean-expected)<.11,(z,mean)
total,lights,signs,doors,area=0,0,0,0,0
clearance=float("inf")
assert sum(CAPACITY)==1311

for i in range(1,17):
    green=8<=i<=10
    pitch=2 if green else 1.775 if i==1 else 1.73 if i==16 else 1.8
    sign=-1 if i==16 else 1
    front=FIRST[i]-(1.30 if green else 1.13)+.086
    rear=FIRST[i]+pitch*(COUNTS[i]-1)+(1.30 if green else 1.03 if i==1 else 1.13)-.086
    centres=[(x*sign,FIRST[i]+row*pitch) for row in range(COUNTS[i])
             for col,x in enumerate(GREEN if green else ORDINARY)
             if not (i==7 and col==1 and 5<=row<=9 or i==11 and row>=10 and col>=2)]
    assert len(centres)==CAPACITY[i]
    data=gzip.decompress((root/f'mesh/n700s_{i}.mesh.gz').read_bytes())
    magic,count=unpack_from('>IH',data)
    assert magic==0x45323335
    pos=6
    groups=set()
    sinks=set()
    for _ in range(count):
        length,=unpack_from('>H',data,pos)
        pos+=2
        name=data[pos:pos+length].decode('ascii')
        pos+=length
        layer,n=unpack_from('>BI',data,pos)
        pos+=5
        assert name not in ['e5_wiper','coupler','emblem'] and not name.startswith('gran_') and layer!=11
        block=np.frombuffer(data,f,n,pos)
        pos+=n*43
        norm=np.linalg.norm(block['norm'].astype('float64')/127.,axis=1)
        assert np.max(np.abs(norm-1))<.01
        p=block['vertices']['xyz']
        assert np.abs(p[:,:,[0,1,2]].astype('float64')/[3350,8500,26000]).max()<=1, (i,name,p.min(axis=(0,1)),p.max(axis=(0,1)))
        if layer!=1:
            uv=(block['vertices']['uv'].astype('float64')*2048/65535).astype('int')
            rgb=atlas[uv[:,0,1],uv[:,0,0]]
            assert (rgb[uv[:,0,1]==0,3]==255).all()
        if name.startswith(("j_back_","j_pad_")):
            back=name.startswith("j_back_")
            assert name not in groups and layer==3
            x,z=centres[int(name.split("_")[-1])]
            pts=p.reshape(-1,3)/1000.
            assert abs(pts[:,0].max()+pts[:,0].min()-2*x)<.003,(i,name,x)
            assert abs((pts[:,2]-z).mean())<.61
            y=2.79 if back or not green else 2.14
            pivot=z+sign*(.23 if back else -.65 if green else -.38)
            delta=(20 if green else 15) if back else (6 if green else 3.5)
            for fraction in (0,1/3,2/3,1):
                angle=radians(sign*delta*fraction)
                zz=pivot+(pts[:,1]-y)*sin(angle)+(pts[:,2]-pivot)*cos(angle)
                if green and back: zz+=.063*fraction
                clearance=min(clearance,zz.min()-front,rear-zz.max())
        groups.add(name)
        sinks.add((name,layer))
        total+=n
    numdisplays,=unpack_from('>H',data,pos);pos+=2
    kinds=Counter()
    for _ in range(numdisplays):
        kinds[unpack_from('>9fB',data,pos)[-1]]+=1
        pos+=37
    assert pos==len(data)
    for key in range(CAPACITY[i]):
        assert f"j_back_{key}" in groups and f"j_pad_{key}" in groups
    assert clearance>0,(i,clearance)
    assert kinds[10]==(2 if i in (8,9,10) else 4)
    assert all(f'wheel_{j}' in groups for j in range(4))
    assert all(f'bogie_{j}' in groups for j in range(2))
    for name in ('n700s_wiper','headlights','taillights','windshield','cabside','lampglass',
                 'n700s_cap','n700s_collar','n700s_coupler','n700s_recess'):
        assert (name in groups)==(i in (1,16))
    for name in ('deflector','insulators'):
        assert (name in groups)==(i in (5,12))
    for j in ([0,4] if i in (8,9,10) else [0,1,4,5]):
        for prefix in ('doorlight','locklight'):
            assert (f'{prefix}_{j}',6) in sinks
            lights+=1
        leaf, = [a for a in groups if a.startswith(f'door_{j}_')]
        assert all((leaf,layer) in sinks for layer in (0,1,3,7)), (i,j,leaf)
        doors+=1
    for j in (8,9):
        leaves = [a for a in groups if a.startswith(f'door_{j}_')]
        assert len(leaves) == int(i in (1,16))
        if leaves:
            assert all((leaves[0],layer) in sinks for layer in (0,1,3,7)), (i,j,leaves)
    signs+=kinds[10]
    area+=len(data)
    print(i, count, kinds)
print(f'PASS {total} faces, {lights} lamps, {doors} passenger doors, {signs} exterior screens, {area} uncompressed bytes')

print(f"1311 seats, minimum partition clearance {clearance:.5f} model units")
