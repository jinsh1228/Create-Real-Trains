"""Rasterize the E5 meshes for the four inventory items. Requires NumPy and Pillow."""
import gzip
from io import BytesIO
import struct

import numpy as np
from PIL import Image

from e5_stock import ROOT


def mesh(number):
    data = BytesIO(gzip.decompress((ROOT / f"mesh/e5_{number}.mesh.gz").read_bytes()))
    def read(fmt):
        return struct.unpack(fmt, data.read(struct.calcsize(fmt)))
    magic, batches = read(">IH")
    assert magic == 0x45323335
    for _ in range(batches):
        name = data.read(read(">H")[0]).decode("ascii")
        layer, count = read(">BI")
        raw = np.frombuffer(data.read(count*43), dtype=np.dtype([
            ("normal","i1",3),("corners",[("xyz",">i2",3),("uv",">u2",2)],4)]))
        yield name, layer, raw["corners"]["xyz"]*.001, raw["corners"]["uv"]/65535, raw["normal"]/127


def unit(v):
    return v/np.linalg.norm(v)


def render(number, eye, aim, size=512, fov=None, open_nose=False, height=None):
    height = height or size
    pixels = np.array(Image.open(ROOT/"textures/car/e5.png"))
    zaxis = unit(np.subtract(aim,eye))
    xaxis = unit(np.cross(zaxis,[0,1,0]))
    yaxis = np.cross(zaxis,xaxis)
    projection = np.stack((xaxis,yaxis,zaxis),axis=1)
    layers = []
    for name,layer,xyz,uv,normals in mesh(number):
        if name == "visor" and abs(eye[0]) < 3 and eye[2] > -9.72:
            continue
        if name == "emblem_hokkaido" or name.startswith(("doorlight_","locklight_")):
            continue
        if open_nose and name.startswith("door_12"):
            side = 1 if name.endswith("b") else -1
            angle = np.deg2rad(55.5*open_nose)
            span=1.35*np.sin(angle)+np.hypot(2.058*np.cos(angle),1.17*np.sin(angle))
            x,z = xyz[:,:,0].copy(), xyz[:,:,2]+22.08
            xyz[:,:,0] = (x*np.cos(angle)-side*z*np.sin(angle))*(2.058-.076*open_nose)/span
            xyz[:,:,1] = 1.909+(xyz[:,:,1]-1.909)*(1-.06*open_nose)
            xyz[:,:,2] = side*x*np.sin(angle)+z*np.cos(angle)-22.08
        q = (xyz-eye) @ projection
        if fov:
            active=np.all(q[:,:,2]>.05,axis=1)
            q,uv,normals,xyz=q[active],uv[active],normals[active],xyz[active]
            if len(q)==0:
                continue
        q[:,:,0:2] /= q[:,:,2:3]
        shade = np.clip(.78+normals @ unit([-.21,.82,-.56])*.23, .51, 1.)
        if layer in (2,6):
            shade[:] = 1
        if layer == 3:
            shade = .55*shade+.38
        if layer == 7:
            shade = np.minimum(1.08, shade+.105)
        color = pixels[(uv[:,0,1]*(pixels.shape[0]-1)).round().astype(int),
                       (uv[:,0,0]*(pixels.shape[1]-1)).round().astype(int)].copy()
        if layer == 11:
            color[:] = [255,33,134,255]
        if layer == 1:
            color[:] = [11,39,61,198]
        elif name == "taillights":
            color[:] = [82,18,26,255]
        paint = None
        if layer == 7:
            # Same weld and moving skylight as E5Renderer and e5.fsh.
            coords = xyz.reshape(-1,3)
            unique, index = np.unique(coords,axis=0,return_inverse=True)
            index=index.reshape(-1)
            samples = np.zeros_like(unique)
            np.add.at(samples,index,normals.repeat(4,axis=0))
            n = samples[index]
            n /= np.maximum(.001,np.linalg.norm(n,axis=1,keepdims=True))
            view = eye-coords
            view /= np.maximum(.001,np.linalg.norm(view,axis=1,keepdims=True))
            dot = (view*n).sum(axis=1)
            reflected = 2*dot[:,None]*n-view
            from numpy import clip
            env = np.sin(reflected[:,0]*14+coords[:,0]*.31)*np.sin(reflected[:,1]*6+coords[:,2]*.49)*.27
            altitude=reflected[:,1]+env*.093
            sky = np.clip((altitude+.14)/.4,0,1)
            sky = sky*sky*(3-2*sky)
            horizon = 1/(1+((altitude-.11)*14)**2)
            shine = np.maximum(0,reflected @ unit([-.52,.62,-.58]))**22
            gleam = .36*horizon+.47*shine+.187*(1-np.abs(dot))**2
            tex = color[:,:3].astype(float).repeat(4,axis=0)/255
            teal = (tex[:,1]-tex[:,0]>.27)[:,None]
            tint = np.array([.76,.88,.91])+sky[:,None]*[.17,.23,.25]
            lit = np.where(teal,tex*tint,tex)
            lit += gleam[:,None]*np.where(teal,[.38,.51,.56],[.19,.19,.21])
            lit += np.array([.036,.076,.116])*sky[:,None]*teal
            lit += ((.14*sky+.28*horizon)*env)[:,None]*[.79,.92,1.]
            def smoothstep(a,b,v):
                t=clip((v-a)/(b-a),0,1)
                return t*t*(3-2*t)
            cheek=((1-smoothstep(-23.43,-21.4,coords[:,2])) * smoothstep(.36,.72,coords[:,1])
                   * (1-smoothstep(.59,1.96,coords[:,1])))
            lit *= 1-.28*cheek[:,None]*(~teal)
            strength = np.clip(.88+n @ unit([-.18,.82,-.39])*.16,.65,1.06)
            paint = (lit*strength[:,None]*255).reshape(-1,4,3)
        layers.append((layer,q,uv,shade,color,paint))
    full = np.concatenate([q for _,q,*_ in layers])
    lo,hi = full[:,:,:2].min(axis=(0,1)),full[:,:,:2].max(axis=(0,1))
    if fov:
        scale = size/(2*np.tan(np.deg2rad(fov/2)))
        mid = 0
    else:
        scale = size*.977/(hi-lo).max()
        mid = (hi+lo)*.5
    out = np.zeros((height,size,4),dtype=np.uint8)
    depth = np.full((height,size),np.inf)
    for layer,q,uv,shade,color,paint in layers:
        q[:,:,:2] = (q[:,:,:2]-mid)*scale+np.array([size,height])/2
        lo = np.clip(np.floor(q[:,:,:2].min(axis=1)).astype(int),0,[size,height])
        hi = np.clip(np.ceil(q[:,:,:2].max(axis=1)).astype(int),0,[size,height])
        for i in np.flatnonzero((lo < hi).all(axis=1)):
            x0,y0 = lo[i]
            x1,y1 = hi[i]
            dz = depth[y0:y1,x0:x1]
            if q[i,:,2].min() >= dz.max():
                continue
            u = np.arange(x0,x1)[None,:]+.5
            v = np.arange(y0,y1)[:,None]+.5
            screen = out[y0:y1,x0:x1]
            decal = layer != 1 and not np.allclose(uv[i,0],uv[i,2])
            for j in (1,2):
                a,b,c = q[i,0],q[i,j],q[i,j+1]
                ax,ay,az = a
                bx,by,bz = b
                cx,cy,cz = c
                det = (bx-ax)*(cy-ay) - (by-ay)*(cx-ax)
                if abs(det) < 1e-8:
                    continue
                s = ((u-ax)*(cy-ay)-(v-ay)*(cx-ax))/det
                t = ((v-ay)*(bx-ax)-(u-ax)*(by-ay))/det
                w = 1-s-t
                with np.errstate(divide="ignore"):
                    z = 1/(w/az+s/bz+t/cz)
                mask = (s>=-1e-6) & (t>=-1e-6) & (w>=-1e-6) & (z<dz)
                if not np.any(mask):
                    continue
                if decal:
                    p = ((w[mask]/az)[:,None]*uv[i,0]+(s[mask]/bz)[:,None]*uv[i,j]
                         + (t[mask]/cz)[:,None]*uv[i,j+1])*z[mask,None]
                    tex = pixels[(p[:,1]*pixels.shape[0]).astype(int),(p[:,0]*pixels.shape[1]).astype(int)]
                    valid = tex[:,3]>90
                    mask[mask] = valid
                    rgb = tex[valid,:3]
                else:
                    rgb = color[i,:3]
                if paint is not None and not decal:
                    rgb = np.minimum(255, (w[mask,None]*paint[i,0]+s[mask,None]*paint[i,j]+t[mask,None]*paint[i,j+1]))
                else:
                    rgb = np.minimum(255,rgb*shade[i])
                if layer == 1:
                    rgb = rgb*.69+screen[mask,:3]*.31
                screen[mask,:3] = rgb
                screen[mask,3] = 255
                dz[mask] = z[mask]
    return Image.fromarray(out)


if __name__ == "__main__":
    for n, item, eye in ((1,"cab",(-9.5,10,-35)),(3,"motor",(-11,10,-35)),
                         (9,"green",(-12,9,35)),(10,"granclass",(9.5,10,-35))):
        image = render(n,eye,[0,3,-12 if eye[2]<0 else 12])
        path = ROOT / "textures/item" / f"e5_{item}.png"
        path.parent.mkdir(parents=True,exist_ok=True)
        image.resize((128,128),Image.Resampling.LANCZOS).save(path)
        print(path.name)
