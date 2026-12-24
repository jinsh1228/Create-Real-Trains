package net.createrealtrain.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.MultiBufferSource;
import com.mojang.blaze3d.vertex.PoseStack;

/** Per-cab deformation. Only the painted nose is dynamic, never the cached car or the collision boxes. */
final class FrontDamage {
    static final float LEFT=-2.24f, WIDTH=4.48f, BOTTOM=2.51f, HEIGHT=1.03f, Z=-17.245f;
    static final int COLS=64, ROWS=16;
    private static final Map<UUID,FrontDamage> cars=new HashMap<>();
    private static final Map<CarSpatter,FrontDamage> stains=new WeakHashMap<>();
    private static final Map<CarMesh.Batch,CarMesh.Batch> shells=new WeakHashMap<>();
    private final ArrayList<Strike> hits=new ArrayList<>();
    private final float[] depth=new float[(COLS+1)*(ROWS+1)];
    private CarMesh.Batch panel;
    private CarMesh.Batch source;
    private boolean dirty=true;
    private int visible;

    private static final class Strike {
        final float x,y,force;
        final CrackedGlass glass;
        int age;

        Strike(float x,float y,float force,long seed,int delay) {
            this.x=Math.clamp(x,-2.05f,2.05f);
            this.y=Math.clamp(y,2.79f,3.24f);
            this.force=force;
            glass=force>=.40f?new CrackedGlass(this.x,y,force,seed):null;
            age=-delay;
        }

        float dent(float u,float v) {
            float dx=(u-x)/(.38f+.68f*force),dy=(v-y)/(.24f+.32f*force);
            float r=1-dx*dx-dy*dy;
            if (r<=0) return 0;
            float fold=1-.29f*Math.abs((float)Math.sin(8*dx+2*dy))-.13f*Math.abs((float)Math.sin(5*dy-4*dx));
            return .36f*force*r*r*fold;
        }
    }

    static void hit(UUID id,CarSpatter stain,float x,float y,float force,long seed,int delay) {
        var car=cars.computeIfAbsent(id,k->new FrontDamage());
        stains.put(stain,car);
        if (car.hits.size()==64) {
            if (car.hits.removeFirst().age>=0) car.visible--;
            car.dirty=true;
        }
        car.hits.add(new Strike(x,y,force,seed,delay));
        if (delay==0) { car.visible++; car.dirty=true; }
    }

    static void clear() { cars.clear(); stains.clear(); }
    static void reload() { shells.clear(); }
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
            return car.hits.isEmpty();
        });
    }

    static FrontDamage get(UUID id) {
        var car=cars.get(id);
        return car==null || car.visible==0?null:car;
    }

    static float shift(CarSpatter mark,float x,float y,float z) {
        if (Math.abs(z-(Z-.006f))>.002f || x<=LEFT || x>=-LEFT || y<=BOTTOM || y>=BOTTOM+HEIGHT) return 0;
        var car=stains.get(mark);
        if (car==null || car.panel==null) return 0;
        float a=(x-LEFT)*COLS/WIDTH,b=(y-BOTTOM)*ROWS/HEIGHT;
        int i=Math.min(COLS-1,(int)a),j=Math.min(ROWS-1,(int)b),k=i+j*(COLS+1);
        float[] d=car.depth;
        a-=i; b-=j;
        return (1-b)*(d[k]*(1-a)+d[k+1]*a)+b*(d[k+COLS+1]*(1-a)+d[k+COLS+2]*a);
    }

    // Hide the one original quad in a reusable copy. The large static shell stays on the GPU.
    CarMesh.Batch shell(CarMesh.Batch batch) {
        if (batch.layer()!=0 || batch.door()>=0 || batch.bogie()>=0 || batch.handle() || batch.collectorBase()) return batch;
        var v=batch.vertices();
        var fixed=shells.get(batch);
        if (fixed!=null && !dirty && source==batch) return fixed;
        for (int p=0;p<v.length;p+=20) {
            if (Math.abs(v[p]+LEFT)>.001f || Math.abs(v[p+1]-BOTTOM)>.001f || Math.abs(v[p+2]-Z)>.001f
                    || Math.abs(v[p+5]-LEFT)>.001f || Math.abs(v[p+11]-BOTTOM-HEIGHT)>.001f) continue;
            if (fixed==null) {
                var vertices=v.clone();
                for (int i=1;i<4;i++) System.arraycopy(vertices,p,vertices,p+i*5,3);
                fixed=new CarMesh.Batch(batch.door(),batch.firstLeaf(),batch.bogie(),batch.wheel(),0,
                    batch.cabLamp(),false,false,vertices,batch.normals(),batch.saloonTints(),batch.paint());
                shells.put(batch,fixed);
            }
            rebuild(batch,p);
            return fixed;
        }
        return batch;
    }

    private void rebuild(CarMesh.Batch batch,int p) {
        dirty=false;
        source=batch;
        float[] v=batch.vertices();
        for (int j=1;j<ROWS;j++) for (int i=1;i<COLS;i++) {
            float x=LEFT+i*WIDTH/COLS, y=BOTTOM+j*HEIGHT/ROWS;
            float z=0;
            for (var hit:hits) if (hit.age>=0) z=Math.max(z,hit.dent(x,y));
            depth[j*(COLS+1)+i]=z;
        }
        var vertices=new float[COLS*ROWS*20];
        var normals=new float[COLS*ROWS*3];
        for (int j=0;j<ROWS;j++) for (int i=0;i<COLS;i++) {
            int f=j*COLS+i, base=f*20;
            for (int k=0;k<4;k++) {
                int u=i+(k==0||k==3?1:0),w=j+(k>=2?1:0), dest=base+k*5;
                float a=(float)u/COLS,b=(float)w/ROWS;
                vertices[dest]=LEFT+WIDTH*a;
                vertices[dest+1]=BOTTOM+HEIGHT*b;
                vertices[dest+2]=Z+depth[w*(COLS+1)+u];
                for (int c=3;c<5;c++) vertices[dest+c]=(1-b)*(v[p+5+c]*(1-a)+v[p+c]*a)
                    +b*(v[p+10+c]*(1-a)+v[p+15+c]*a);
            }
            float nx=(vertices[base+2]-vertices[base+7]+vertices[base+17]-vertices[base+12])*.5f*COLS/WIDTH;
            float ny=(vertices[base+12]-vertices[base+7]+vertices[base+17]-vertices[base+2])*.5f*ROWS/HEIGHT;
            float scale=1/(float)Math.sqrt(1+nx*nx+ny*ny);
            normals[3*f]=nx*scale;
            normals[3*f+1]=ny*scale;
            normals[3*f+2]=-scale;
        }
        panel=new CarMesh.Batch(-1,false,-1,-1,0,batch.cabLamp(),false,false,vertices,normals,null,
            E235Paint.build(false,0,false,vertices));
    }

    CarMesh.Batch panel() { return panel; }

    void glass(PoseStack.Pose pose,MultiBufferSource buffers,int light) {
        // At most one fracture per quarter of the screen, including after a crowd impact.
        int used=0;
        for (var hit:hits.reversed()) {
            if (hit.age<0 || hit.glass==null) continue;
            int bit=1<<(int)((hit.x-LEFT)*4/WIDTH);
            if ((used&bit)!=0) continue;
            used|=bit;
            hit.glass.draw(pose,buffers,light);
        }
    }
}
