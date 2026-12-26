package net.createrealtrain.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;
import net.createrealtrain.integration.CabLights;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class NoseDamageTest {
    private static CarMesh.Model load(String name) throws IOException {
        try (var data=new DataInputStream(new java.io.BufferedInputStream(new GZIPInputStream(
                NoseDamageTest.class.getResourceAsStream("/assets/create_real_trains/mesh/"+name+".mesh.gz"))))) {
            data.readInt();
            var batches=new CarMesh.Batch[data.readUnsignedShort()];
            var groups=new String[batches.length];
            for (int i=0;i<batches.length;i++) {
                String group=groups[i]=data.readUTF();
                int layer=data.readUnsignedByte(), faces=data.readInt();
                var normals=new float[faces*3];
                var vertices=new float[faces*20];
                for (int f=0;f<faces;f++) {
                    for (int k=0;k<3;k++) normals[f*3+k]=data.readByte()/127f;
                    for (int p=f*20;p<f*20+20;p+=5) {
                        for (int k=0;k<3;k++) vertices[p+k]=data.readShort()/1000f;
                        for (int k=3;k<5;k++) vertices[p+k]=data.readUnsignedShort()/65535f;
                    }
                }
                int door=group.startsWith("door_") ? Integer.parseInt(group.split("_")[1]) : -1;
                boolean truck=group.startsWith("bogie_") || group.startsWith("wheel_");
                batches[i]=new CarMesh.Batch(door,false,truck ? 0 : -1,-1,layer,CabLights.OFF,false,
                    group.equals("cab_handle"),vertices,normals,null,null);
            }
            return new CarMesh.Model(batches,groups,null,null,null,null,null,null);
        }
    }

    private static NoseDamage.Strike strike(CarMesh.Model model,float x,float force,int delay) {
        var hit=new NoseDamage.Strike(x,1.4f,force,42,delay);
        NoseDamage.locate(hit,model);
        return hit;
    }

    @ParameterizedTest
    @ValueSource(strings={"e5_1","e5_10","n700s_1","n700s_16"})
    void pressesTheTipInwardWithoutTouchingTheRestOfTheCar(String name) throws IOException {
        var model=load(name);
        for (float x:new float[]{-1.6f,0,1.3f}) {
            var hits=List.of(strike(model,x,1,0));
            assertTrue(hits.getFirst().z<-19,"strike on the nose at "+hits.getFirst().z);
            assertTrue(hits.getFirst().push.z>.6f);
            int changed=0;
            float deepest=0;
            for (int g=0;g<model.batches().length;g++) {
                var batch=model.batches()[g];
                if (batch.layer()==3 || batch.bogie()>=0) continue;
                var dented=NoseDamage.dent(batch,hits);
                if (dented==batch) continue;
                changed++;
                assertEquals(dented.vertices().length/20,dented.normals().length/3);
                assertTrue(dented.vertices().length<20*60_000,model.groups()[g]+" "+dented.vertices().length/20);
                for (float value:dented.vertices()) assertTrue(Float.isFinite(value));
                for (float value:dented.normals()) assertTrue(Math.abs(value)<1.01f);
                assertEquals(rear(batch),rear(dented),model.groups()[g]);
            }
            var move=NoseDamage.shift(hits,hits.getFirst().x,hits.getFirst().y,hits.getFirst().z,new Vector3f());
            deepest=move.length();
            assertTrue(changed>=2 && deepest>.65f && deepest<.8f,name+" depth "+deepest);
        }
    }

    private static List<Float> rear(CarMesh.Batch batch) {
        var result=new ArrayList<Float>();
        float[] v=batch.vertices();
        for (int p=0;p<v.length;p+=20)
            if (Math.min(Math.min(v[p+2],v[p+7]),Math.min(v[p+12],v[p+17]))>-17) for (int k=0;k<20;k++) result.add(v[p+k]);
        return result;
    }

    @Test
    void panelsOfDifferentSizeStayJoined() {
        // A large panel beside two smaller ones, sharing the edge x=0 only at its own subdivision.
        float[] large={0,1,-24,0,0, 2,1,-24,1,0, 2,2,-24,1,1, 0,2,-24,0,1};
        float[] small={-.1f,1,-24,0,0, 0,1,-24,1,0, 0,2,-24,1,1, -.1f,2,-24,0,1};
        var hit=new NoseDamage.Strike(0,1.25f,1,3,0);
        hit.z=-24;
        var edges=new ArrayList<java.util.TreeSet<String>>();
        for (float[] face:new float[][]{large,small}) {
            var v=NoseDamage.dent(new CarMesh.Batch(-1,false,-1,-1,0,CabLights.OFF,false,false,face,
                new float[]{0,0,-1},null,null),List.of(hit)).vertices();
            var points=new java.util.TreeSet<String>();
            for (int p=0;p<v.length;p+=5) if (Math.abs(v[p])<1e-5f)
                points.add("%.4f %.4f".formatted(v[p+1],v[p+2]));
            edges.add(points);
        }
        assertTrue(edges.getFirst().size()>8);
        assertEquals(edges.getFirst(),edges.getLast());
    }

    @Test
    void delayedAndMissingStrikesLeaveTheSharedMeshAlone() throws IOException {
        var model=load("e5_1");
        var waiting=List.of(strike(model,0,1,4));
        for (var batch:model.batches()) assertSame(batch,NoseDamage.dent(batch,waiting));
    }

    @ParameterizedTest
    @ValueSource(strings={"e5_1","e5_10","n700s_1","n700s_16"})
    void cracksLieOnTheCanopyGlass(String name) throws IOException {
        var model=load(name);
        boolean j=name.startsWith("n700s");
        for (float x:new float[]{-1.9f,0,1.9f}) {
            var quads=NoseDamage.fracture(strike(model,x,1,0),model,j);
            assertTrue(quads.length/14>150 && quads.length/14<6000,"quads "+quads.length/14);
            for (int q=0;q<quads.length;q+=14) for (int k=0;k<12;k+=3) {
                assertTrue(quads[q+k+1]>3.9f && quads[q+k+1]<5.45f,"height "+quads[q+k+1]);
                assertTrue(quads[q+k+2]>(j ? -19.3f : -14.7f) && quads[q+k+2]<(j ? -15.6f : -10.7f));
            }
            assertFalse(java.util.Arrays.equals(quads,NoseDamage.fracture(strike(model,x==0 ? .6f : -x,1,0),model,j)));
        }
    }
}
