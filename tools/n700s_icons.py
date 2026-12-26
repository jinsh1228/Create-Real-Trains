"""Generate four transparent inventory views of the actual N700S meshes.
Run after tools/n700s_stock.py. Requires NumPy and Pillow.
"""
import gzip
from io import BytesIO
import struct

import numpy as np
from PIL import Image

from n700s_stock import ROOT

FACE = np.dtype([("normal","i1",3), ("corners",[("pos",">i2",3),("uv",">u2",2)],4)])


def batches(number):
    data = BytesIO(gzip.decompress((ROOT / f'mesh/n700s_{number}.mesh.gz').read_bytes()))
    magic,count = struct.unpack('>IH', data.read(6))
    assert magic == 0x45323335
    for _ in range(count):
        length = struct.unpack('>H', data.read(2))[0]
        group = data.read(length).decode('ascii')
        layer,n = struct.unpack('>BI',data.read(5))
        buf = np.frombuffer(data.read(n * FACE.itemsize), dtype=FACE)
        # The real-time renderer shades the clear lamp cover separately.
        # Omit it here to keep the silver optics visible under opaque glazing.
        if group.startswith(('doorlight_', 'locklight_')) or group in ('cabin','dashboard','lampglass'):
            continue
        yield group, layer, buf['corners']['pos']*.001, buf['corners']['uv']/65535, buf['normal']/127


def unit(a):
    return a/np.linalg.norm(a)


def render(number, eye, size=512):
    atlas = np.array(Image.open(ROOT/'textures/car/n700s.png'))
    forward = unit(np.subtract((0.,3.,-12 if eye[2]<0 else 12),eye))
    right = unit(np.cross(forward,(0.,1.,0.)))
    camera = np.column_stack((right, np.cross(forward,right), forward))
    layers = []
    for name,layer,xyz,uv,norms in batches(number):
        if (name=='taillights' and number!=16) or (name=='headlights' and number==16):
            continue
        q = (xyz-eye)@camera
        q[:,:,:2] /= q[:,:,2:]
        light = np.clip(.855 + norms@unit((-.32,.95,-.45))*.18, .57, 1.04)
        if layer in (2,6):
            light[:] = 1.
        tint = None
        if layer==1:
            tint = np.array([23,48,73])
        elif name=='taillights' and number==16:
            tint = np.array([255,28,16])
        layers.append((q,uv,light,tint))
    points = np.concatenate([layer[0][:,:,:2].reshape(-1,2) for layer in layers])
    lo,hi = points.min(0), points.max(0)
    scale = .976*size/(hi-lo).max()
    target = np.zeros((size,size,4), dtype=np.uint8)
    depth = np.full((size,size), np.inf)
    for q,uv,light,tint in layers:
        q[:,:,:2]=(q[:,:,:2]-(hi+lo)*.5)*scale+size/2
        for idx,quad in enumerate(q):
            x0,y0 = np.floor(quad[:,:2].min(0)).astype(int)
            x1,y1 = np.ceil(quad[:,:2].max(0)).astype(int)
            region = depth[y0:y1,x0:x1]
            if region.size==0 or region.max() <= quad[:,2].min():
                continue
            rgb = target[y0:y1,x0:x1]
            for j in (1,2):
                a,b,c = quad[[0,j,j+1]]
                bx,by = b[:2]-a[:2]
                cx,cy = c[:2]-a[:2]
                d = bx*cy-cx*by
                if abs(d)<1.e-6:
                    continue
                v,u = np.ogrid[y0:y1,x0:x1]
                u,v = u+.5-a[0],v+.5-a[1]
                s,t = (u*cy-v*cx)/d,(v*bx-u*by)/d
                w = 1.-s-t
                with np.errstate(divide='ignore'):
                    z = 1./(w/a[2]+s/b[2]+t/c[2])
                ok = (w>=-1.e-6)&(s>=-1.e-6)&(t>=-1.e-6)&(z<region)
                if not ok.any():
                    continue
                color = tint
                if tint is None:
                    coords = np.column_stack((w[ok]/a[2],s[ok]/b[2],t[ok]/c[2]))@uv[idx,[0,j,j+1]]
                    tu,tv = (coords*z[ok,None]*atlas.shape[0]).astype(int).T
                    tex = atlas[tv,tu]
                    opaque = tex[:,3]>96
                    ok[ok] = opaque
                    color = tex[opaque,:3]
                rgb[ok,:3] = np.minimum(255,color*light[idx])
                rgb[ok,3] = 255
                region[ok] = z[ok]
    return Image.fromarray(target).resize((128,128), Image.Resampling.LANCZOS)


if __name__=='__main__':
    for n, item, camera in ((1,'cab',(-10,10,-35)),(2,'motor',(-12,10,-34)),
                             (8,'green',(-12,10,34)),(16,'rear',(10,10,-35))):
        render(n,camera).save(ROOT/f'textures/item/n700s_{item}.png')
