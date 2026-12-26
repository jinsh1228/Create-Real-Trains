package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/**
 * Dents in the curved Shinkansen nose and fractures in its raked canopy. Every skin, fairing, lamp and lens
 * around a strike moves through one displacement field, so nothing hidden behind the paint shows through.
 * The shared car meshes, the server and the collision boxes never change.
 */
final class NoseDamage {
    private static final float CELL=.08f, FRONT=-13;
    private static final int MAX_STRIKES=64;
    private static final Map<UUID,NoseDamage> cars=new HashMap<>();
    private static final Map<CarSpatter,NoseDamage> stains=new WeakHashMap<>();
    private final ArrayList<Strike> hits=new ArrayList<>();
    private final Map<Integer,CarMesh.Batch> dented=new HashMap<>();
    private final Vector3f moved=new Vector3f();
    private CarMesh.Model model;
    private boolean dirty,j;
    private int visible;

    static final class Strike {
        final float x,y,force,radius;
        final long seed;
        final Vector3f push=new Vector3f(0,0,1);
        float z=Float.NaN;
        float[] glass;
        int age;

        Strike(float x,float y,float force,long seed,int delay) {
            this.x=Math.clamp(x,-2.1f,2.1f);
            // A body on the track meets the tip and is then folded over the hood.
            this.y=Math.clamp(y+.85f,1.7f,2.95f);
            this.force=force;
            this.seed=seed;
            radius=.95f+.85f*force;
            age=-delay;
        }

        float depth(float px,float py,float pz) {
            float dx=(px-x)/radius, dy=(py-y)/radius, dz=(pz-z)/radius;
            float r=1-dx*dx-dy*dy-dz*dz;
            if (!(r>0)) return 0;
            float fold=1-.27f*Math.abs((float)Math.sin(8*dx+2*dy))-.13f*Math.abs((float)Math.sin(5*dy-4*dx));
            return .78f*force*r*r*fold;
        }
    }

    static void hit(UUID id,CarSpatter stain,float x,float y,float force,long seed,int delay) {
        var car=cars.computeIfAbsent(id,k->new NoseDamage());
        stains.put(stain,car);
        if (car.hits.size()==MAX_STRIKES) {
            if (car.hits.removeFirst().age>=0) car.visible--;
            car.dirty=true;
        }
        car.hits.add(new Strike(x,y,force,seed,delay));
        if (delay==0) { car.visible++; car.dirty=true; }
    }

    static void clear() {
        cars.values().forEach(NoseDamage::release);
        cars.clear();
        stains.clear();
    }

    /** The static buffers are about to be freed and the meshes read again. */
    static void reload() { cars.values().forEach(NoseDamage::release); }

    static void tick() {
        if (cars.isEmpty()) return;
        cars.values().removeIf(car->{
            car.hits.removeIf(hit->{
                if (++hit.age==0) { car.dirty=true; car.visible++; }
                if (hit.age<ImpactPrint.LIFETIME) return false;
                car.dirty=true;
                car.visible--;
                return true;
            });
            if (!car.hits.isEmpty()) return false;
            car.release();
            return true;
        });
    }

    static NoseDamage of(CarSpatter mark) { return stains.get(mark); }

    static NoseDamage get(UUID id,CarMesh.Model model,boolean j) {
        var car=cars.get(id);
        if (car==null || car.visible==0) return null;
        if (car.dirty || car.model!=model) car.rebuild(model,j);
        return car;
    }

    private void release() {
        dented.values().forEach(CarGpuMesh::release);
        dented.clear();
        model=null;
    }

    CarMesh.Batch shell(int group,CarMesh.Batch batch) { return dented.getOrDefault(group,batch); }

    /** Reused result: consume it before the next call. */
    Vector3f shift(float x,float y,float z) { return shift(hits,x,y,z,moved); }

    static Vector3f shift(Iterable<Strike> hits,float x,float y,float z,Vector3f out) {
        out.zero();
        float deepest=0;
        for (var hit:hits) {
            if (hit.age<0) continue;
            float d=hit.depth(x,y,z);
            if (d<=0) continue;
            deepest=Math.max(deepest,d);
            out.add(hit.push.x*d,hit.push.y*d,hit.push.z*d);
        }
        return deepest==0 ? out : out.normalize(deepest);
    }

    private void rebuild(CarMesh.Model next,boolean j) {
        release();
        model=next;
        dirty=false;
        this.j=j;
        for (var hit:hits) if (hit.age>=0 && Float.isNaN(hit.z)) locate(hit,next);
        var batches=next.batches();
        for (int i=0;i<batches.length;i++) {
            if (!skin(batches[i])) continue;
            var batch=dent(batches[i],hits);
            if (batch!=batches[i]) dented.put(i,batch);
        }
    }

    // The E5 coupler cover is door 12. Both halves are part of the closed nose.
    private static boolean skin(CarMesh.Batch batch) {
        return batch.bogie()<0 && !batch.handle() && batch.layer()!=3 && batch.layer()!=10
            && (batch.door()<0 || batch.door()==12);
    }

    /** Find the exposed point straight ahead of the strike, then press between the travel axis and its normal. */
    static void locate(Strike hit,CarMesh.Model model) {
        float best=0;
        var normal=new Vector3f(0,0,-1);
        for (var batch:model.batches()) {
            if (!skin(batch) || batch.layer()!=0 && batch.layer()!=7) continue;
            float[] v=batch.vertices(), n=batch.normals();
            for (int p=0;p<v.length;p+=20) for (int k=5;k<15;k+=5) {
                float z=at(v,p,p+k,p+k+5,0,1,2,hit.x,hit.y);
                if (z<best) {
                    best=z;
                    normal.set(n[p/20*3],n[p/20*3+1],n[p/20*3+2]);
                }
            }
        }
        // Past the edge of the silhouette there is no panel to push in.
        hit.z=best<FRONT ? best : 1e6f;
        if (normal.z>0) normal.negate();
        hit.push.set(-.6f*normal.x,-.6f*normal.y,.8f-.6f*normal.z).normalize();
    }

    // Value of the axis w where the triangle abc covers (x,y) in the plane uv, or NaN.
    private static float at(float[] v,int a,int b,int c,int u,int t,int w,float x,float y) {
        float ax=v[a+u], ay=v[a+t];
        float x1=v[b+u]-ax, y1=v[b+t]-ay, x2=v[c+u]-ax, y2=v[c+t]-ay;
        float det=x1*y2-y1*x2;
        if (Math.abs(det)<1e-8f) return Float.NaN;
        float s=((x-ax)*y2-(y-ay)*x2)/det, q=((y-ay)*x1-(x-ax)*y1)/det;
        if (s<-1e-4f || q<-1e-4f || s+q>1.0001f) return Float.NaN;
        return v[a+w]+s*(v[b+w]-v[a+w])+q*(v[c+w]-v[a+w]);
    }

    /** Returns the same batch when no strike reaches it. */
    static CarMesh.Batch dent(CarMesh.Batch batch,Iterable<Strike> hits) {
        float[] v=batch.vertices(), normals=batch.normals();
        var touched=new java.util.BitSet();
        int cells=0;
        for (int p=0;p<v.length;p+=20) if (reached(v,p,hits)) {
            touched.set(p/20);
            cells+=Math.max(split(v,p,p+5),split(v,p+10,p+15))*Math.max(split(v,p+5,p+10),split(v,p+15,p));
        }
        if (cells==0) return batch;
        int faces=v.length/20-touched.cardinality()+cells;
        var vertices=new float[faces*20];
        var directions=new float[faces*3];
        int out=0;
        var corner=new Vector3f[]{new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
        var from=new Vector3f[]{new Vector3f(),new Vector3f(),new Vector3f(),new Vector3f()};
        var move=new Vector3f();
        for (int p=0,n=0;p<v.length;p+=20,n+=3) {
            if (!touched.get(p/20)) {
                System.arraycopy(v,p,vertices,out*20,20);
                System.arraycopy(normals,n,directions,out*3,3);
                out++;
                continue;
            }
            int e0=split(v,p,p+5), e1=split(v,p+5,p+10), e2=split(v,p+10,p+15), e3=split(v,p+15,p);
            int nu=Math.max(e0,e2), nv=Math.max(e1,e3);
            for (int j=0;j<nv;j++) for (int i=0;i<nu;i++) {
                for (int k=0;k<4;k++) {
                    int a=i+(k==1 || k==2 ? 1 : 0), b=j+(k>=2 ? 1 : 0);
                    // Neighbours of another size must meet along the same points of their common edge.
                    int snapU=b==0 ? e0 : b==nv ? e2 : nu, snapV=a==0 ? e3 : a==nu ? e1 : nv;
                    float s=(float)Math.round((float)a*snapU/nu)/snapU, t=(float)Math.round((float)b*snapV/nv)/snapV;
                    int dest=out*20+k*5;
                    for (int c=0;c<5;c++) vertices[dest+c]=(1-t)*(v[p+c]*(1-s)+v[p+5+c]*s)
                        +t*(v[p+15+c]*(1-s)+v[p+10+c]*s);
                    from[k].set(vertices[dest],vertices[dest+1],vertices[dest+2]);
                    shift(hits,from[k].x,from[k].y,from[k].z,move);
                    corner[k].set(from[k]).add(move);
                    vertices[dest]=corner[k].x;
                    vertices[dest+1]=corner[k].y;
                    vertices[dest+2]=corner[k].z;
                }
                turn(batch.layer(),normals,n,from,corner,directions,out*3);
                out++;
            }
        }
        return new CarMesh.Batch(batch.door(),batch.firstLeaf(),batch.bogie(),batch.wheel(),batch.layer(),batch.cabLamp(),
            batch.collectorBase(),batch.handle(),vertices,directions,batch.saloonTints(),batch.paint());
    }

    private static boolean reached(float[] v,int p,Iterable<Strike> hits) {
        for (var hit:hits) {
            if (hit.age<0) continue;
            float gap=0;
            for (int c=0;c<3;c++) {
                float center=c==0 ? hit.x : c==1 ? hit.y : hit.z;
                float low=Math.min(Math.min(v[p+c],v[p+5+c]),Math.min(v[p+10+c],v[p+15+c]));
                float high=Math.max(Math.max(v[p+c],v[p+5+c]),Math.max(v[p+10+c],v[p+15+c]));
                float d=Math.max(0,Math.max(low-center,center-high));
                gap+=d*d;
            }
            if (gap<hit.radius*hit.radius) return true;
        }
        return false;
    }

    /** Powers of two depend only on the edge itself, so both faces along it agree. */
    private static int split(float[] v,int a,int b) {
        float x=v[b]-v[a], y=v[b+1]-v[a+1], z=v[b+2]-v[a+2];
        float length=(float)Math.sqrt(x*x+y*y+z*z);
        int n=1;
        while (n<32 && length>n*CELL) n*=2;
        return n;
    }

    // Rotate the baked normal with its panel instead of replacing it. The livery layers carry adjusted normals.
    private static void turn(int layer,float[] source,int n,Vector3f[] before,Vector3f[] after,float[] out,int p) {
        var old=normal(before);
        var now=normal(after);
        var result=new Vector3f(source[n],source[n+1],source[n+2]);
        // Lamps and signs are lit evenly from every side.
        if (layer!=2 && layer!=6 && old!=null && now!=null)
            result.rotate(new org.joml.Quaternionf().rotationTo(old,now));
        out[p]=result.x;
        out[p+1]=result.y;
        out[p+2]=result.z;
    }

    private static Vector3f normal(Vector3f[] c) {
        var n=new Vector3f(c[2]).sub(c[0]).cross(new Vector3f(c[3]).sub(c[1]));
        return n.lengthSquared()<1e-14f ? null : n.normalize();
    }

    /** Project the shared fracture pattern onto the curved glass, dropping what falls on the pillars. */
    static float[] fracture(Strike hit,CarMesh.Model model,boolean j) {
        float front=j ? -19.24f : -14.64f, slope=j ? .931f : .918f;
        var panes=new ArrayList<CarMesh.Batch>();
        for (int i=0;i<model.batches().length;i++)
            if (model.groups()[i].equals("windshield") || model.groups()[i].equals("cabside")) panes.add(model.batches()[i]);
        var random=new java.util.Random(hit.seed);
        float edge=j ? .72f : 1.15f;
        var crack=CrackedGlass.pane(Math.clamp(hit.x*.62f,-edge,edge),.55f+random.nextFloat()*.9f,
            Math.max(.62f,hit.force),hit.seed,j ? 1.56f : 2.18f,j ? 3.85f : 4.1f);
        var quads=new ArrayList<float[]>();
        for (var line:crack.lines) {
            float du=line.u()-line.x(), dv=line.v()-line.y();
            int parts=Math.max(1,(int)Math.ceil(Math.sqrt(du*du+dv*dv)/.12));
            float ox=-dv*line.width(), oy=du*line.width();
            for (int side=0;side<2;side++) {
                float a=side==0 ? -1.25f : -.23f, b=side==0 ? -.22f : .85f;
                for (int i=0;i<parts;i++) {
                    var quad=new float[14];
                    boolean covered=true;
                    for (int k=0;k<4 && covered;k++) {
                        float along=(float)(i+(k==1 || k==2 ? 1 : 0))/parts, across=1.7f*(k<2 ? a : b)*(1-.35f*along);
                        covered=surface(panes,line.x()+du*along-across*ox,front+slope*(line.y()+dv*along-across*oy),quad,k*3);
                    }
                    if (!covered) continue;
                    quad[12]=side==0 ? 0x182633 : line.color()&0xffffff;
                    quad[13]=side;
                    quads.add(quad);
                }
            }
        }
        var result=new float[quads.size()*14];
        for (int i=0;i<quads.size();i++) System.arraycopy(quads.get(i),0,result,i*14,14);
        return result;
    }

    private static boolean surface(Iterable<CarMesh.Batch> panes,float x,float z,float[] out,int p) {
        float top=Float.NEGATIVE_INFINITY;
        for (var batch:panes) {
            float[] v=batch.vertices();
            for (int f=0;f<v.length;f+=20) for (int k=5;k<15;k+=5) {
                if (Math.abs(v[f]-x)>.8f || Math.abs(v[f+2]-z)>.8f) continue;
                float y=at(v,f,f+k,f+k+5,0,2,1,x,z);
                if (y>top) top=y;
            }
        }
        out[p]=x;
        out[p+1]=top+.011f;
        out[p+2]=z-.005f;
        return top>0;
    }

    void glass(PoseStack.Pose pose,MultiBufferSource buffers,int light) {
        int used=0;
        int edge=LightTexture.pack(Math.max(7,LightTexture.block(light)),LightTexture.sky(light));
        for (var hit:hits.reversed()) {
            if (hit.age<0 || hit.force<.40f) continue;
            // At most one fracture per quarter of the screen, as on the E235.
            int bit=1<<(int)((hit.x+2.1f)*3.999f/4.2f);
            if ((used&bit)!=0) continue;
            used|=bit;
            if (hit.glass==null) hit.glass=fracture(hit,model,j);
            var out=buffers.getBuffer(CrackedGlass.GLASS);
            for (int q=0;q<hit.glass.length;q+=14) {
                boolean shadow=hit.glass[q+13]==0;
                int color=0xff000000 | (int)hit.glass[q+12];
                for (int k=0;k<12;k+=3)
                    out.addVertex(pose,hit.glass[q+k],hit.glass[q+k+1],hit.glass[q+k+2]).setColor(color).setUv(.5f,.5f)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(shadow ? light : edge).setNormal(pose,0,.92f,-.39f);
            }
        }
    }
}
