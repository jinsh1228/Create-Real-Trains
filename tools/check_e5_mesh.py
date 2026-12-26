"""Check the packed E5 models, including door lamps and both moving cabs."""
import json
import re

from PIL import Image
import numpy as np

from e5_icons import ROOT, mesh
from e5_stock import DOORS


def check_doorways(n, batches):
    """Keep fixed parts off both sides of the clear opening, including the wide cars."""
    half = .95 if n in (5, 9) else .66 if n == 10 else .76
    white = np.concatenate([p for name,layer,p,*_ in batches if name=="cabin" and layer==6])
    wx,wy,wz = white.mean(axis=1).T
    for index,center in enumerate(DOORS.get(n, (-19.45, 19.45))):
        for name,_,xyz,*_ in batches:
            if name.startswith("door_"):
                continue
            # Test face bounds too: a rim, screw or decal may cross the clear
            # aperture even when the face centre falls outside it.
            x,y,z = xyz.transpose(2,0,1)
            inside = ((np.abs(x).max(axis=1)>2.84) &
                      (z.min(axis=1)<center+half-.07) & (z.max(axis=1)>center-half+.07) &
                      (y.max(axis=1)>2.11) & (y.min(axis=1)<5.14))
            assert not inside.any(), (n,center,name,"obstructed doorway",xyz[inside][0])
        for side in (-1,1):
            ident = index if side<0 else index+4
            lamp = f"doorlight_{ident}"
            red = np.concatenate([p for name,layer,p,*_ in batches if name==lamp and layer==6])
            downlight = white[(side*wx>2.4)&(side*wx<2.65)&(wy>5.14)&(wy<5.24)&(abs(wz-center)<.1)]
            assert len(downlight), (n,lamp,"missing steady downlight")
            assert (side*downlight[:,:,0]).max() < (side*red[:,:,0]).min(), (n,lamp,"overlapping lamps")
            assert abs(red[:,:,2].mean()-center)<.005 and red[:,:,1].min()>5.14, (n,lamp)


def check_shutter(batches):
    # Match the articulated cover transforms used by E5Renderer.door.
    for side,group in [(-1,"door_12_a"),(1,"door_12_b")]:
        points=np.concatenate([v for name,_,v,*_ in batches if name==group]).reshape(-1,3)
        x=points[:,0]*side
        y=points[:,1]
        z=points[:,2]+22.08
        for duration in (124,90):
            for tick in range(duration+1):
                u=tick/duration
                t=u*u*(3-2*u)
                a=np.deg2rad(55.5*t)
                span=1.35*np.sin(a)+np.hypot(2.058*np.cos(a),1.17*np.sin(a))
                px=(x*np.cos(a)-z*np.sin(a))*(2.058-.076*t)/span
                py=(y-1.909)*(1-.06*t)+1.909
                pz=x*np.sin(a)+z*np.cos(a)-22.08
                assert px.max()<2.06 and py.max()<3.22 and px.min()>-.002
                # Leave room for the projecting pin and electrical connector.
                over_jaw=(px < .43)&(py>1.51)&(py<2.38)
                assert (pz[over_jaw] < -24.336).all()
            assert (px[(py>1.42)&(py<2.42)]>1.32).all()
    assert abs(2*(24.21+.99)*5/7-36)<1e-6


def check_shader():
    src=ROOT/"shaders/core"
    vertex=(src/"e5.vsh").read_text(encoding="utf8")
    fragment=(src/"e5.fsh").read_text(encoding="utf8")
    schema=json.loads((src/"e5.json").read_text(encoding="utf8"))

    def names(source,kind):
        groups=re.findall(r"^"+kind+r" \w+ ([^;]+);",source,flags=re.M)
        return {name.strip() for group in groups for name in group.split(",")}

    assert names(vertex,"out")==names(fragment,"in")
    assert names(vertex+"\n"+fragment,"uniform")=={o["name"] for o in schema["samplers"]+schema["uniforms"]}


def check_car(n):
    batches = list(mesh(n))
    names = {name for name, *_ in batches}
    cab = n in (1,10)
    # Recessed, opaque insert on 1DE only. Keep the opposite window glazed.
    first = {1:5.60, 3:-16, 5:-13, 7:-16}.get(n,-16.435)
    assert ("luggage_window" in names) == ("luggage_liner" in names) == (n<=8)
    if n<=8:
        for name,layer,xyz,*_ in batches:
            if name=="luggage_window":
                assert layer in (0,7) and xyz[:,:,0].min() >= 2.977
                assert np.max(abs(xyz[:,:,2]-first)) < .491
            if name=="luggage_liner":
                assert layer==3 and len(xyz)==1
        panes = np.concatenate([v for g,l,v,*_ in batches if g=="shell" and l==1])
        centres = panes.mean(axis=1)
        row = centres[abs(centres[:,2]-first) < .5]
        assert len(row) and np.all(row[:,0]<0), (n,row)
    if cab:
        check_shutter(batches)
        assert all(layer==1 for name,layer,*_ in batches if name=="cabside")
    doors = {0,4} if n in (9,10) else {0,1,4,5}
    assert {f"wheel_{index}" for index in range(4)} <= names
    assert {"bogie_0","bogie_1","door_10_a","door_11_a","door_13_a","door_14_a"} <= names
    if n in (1,10):
        assert {"emblem_east", "emblem_hokkaido"} <= names
        for name,layer,xyz,uv,_ in batches:
            if name.startswith("emblem_"):
                assert len(xyz)==2 and layer==5
                assert xyz[:,:,2].min() > (17.96 if n==1 else 18.71) and xyz[:,:,2].max() < 21.8
                for face,tex in zip(xyz,uv):
                    assert face[0,0]*(face[1,2]-face[0,2])*(tex[1,0]-tex[0,0]) < 0, "reversed lettering"
        glass = np.concatenate([v for k,layer,v,*_ in batches if k=="visor" and layer==1])
        assert (np.abs(glass[:,:,0]) < .0005).any(), "split outer glass"
        if n == 1:
            # No static decal/window can float in either open E523 forward doorway.
            for k,_,xyz,*_ in batches:
                if k.startswith("door_"):
                    continue
                x,y,z=xyz.mean(axis=1).T
                assert not np.any((np.abs(x)>2.84)&(np.abs(z-.62)<.69)&(y>2.11)&(y<5.14)), k
    assert ("deflector" in names) == ("insulators" in names) == (n in (3,7))
    check_doorways(n, batches)
    for part in ("cab_handle","cab_brake","e5_wiper","visor","windshield","cabside","coupler","headlights","taillights",
                 "door_8_a","door_9_a","door_12_a","door_12_b"):
        assert (part in names) == cab, (n,part)
    for kind in ("back","leg","pad"):
        assert {k for k in names if k.startswith("gran_"+kind+"_")} == (
            {f"gran_{kind}_{i}" for i in range(18)} if n == 10 else set())
    assert {int(k.split("_")[1]) for k in names if k.startswith("door_")
            and int(k.split("_")[1])<8} == doors
    for prefix,expected in (("doorlight_",doors),("locklight_",{0,4})):
        assert {int(k.split("_")[1]) for k,layer,*_ in batches if k.startswith(prefix) and layer==6} == expected
    bands = {g for g,l,*_ in batches if l==11}
    assert "shell" in bands and {f"door_{i}_a" for i in (0,4) if n not in (1,9,10)} <= bands
    for name,layer,xyz,uv,normals in batches:
        assert len(xyz) and (layer in range(8) or layer==11)
        if layer==11:
            assert (name=="shell" or name.startswith("door_")) and np.allclose(uv,uv[0,0])
        assert uv.min()>=0 and uv.max()<=1
        assert np.allclose(np.linalg.norm(normals,axis=1),1,atol=.008), (n,name)
    vertices=np.concatenate([xyz for _,_,xyz,*_ in batches])
    # Drawgear extends almost halfway into the 1.2-unit gangway gap.
    shell=np.concatenate([xyz for k,_,xyz,*_ in batches if k == "shell" or k.startswith("door_12_")])
    assert np.isclose(shell[:,:,2].min(), -24.60 if cab else -21.8, atol=.05)
    assert np.isclose(shell[:,:,2].max(),21.8,atol=.05)
    assert np.isclose(vertices[:,:,2].min(), -24.60 if cab else -22.385, atol=.002)
    assert np.isclose(vertices[:,:,2].max(),22.385,atol=.002)
    assert np.max(np.abs(vertices[:,:,0]))<3.18
    print(f"E5 #{n}    {len(vertices):5d} faces    {len(doors)} passenger doors")
    return len(vertices)


if __name__ == "__main__":
    check_shader()
    total=sum(check_car(n) for n in range(1,11))
    for kind in ("cab","motor","green","granclass"):
        with Image.open(ROOT/"textures/item"/f"e5_{kind}.png") as icon:
            assert icon.size == (128,128) and icon.mode == "RGBA" and icon.getbbox()
    print(f"{total} faces in ten cars and four item icons passed.")
