package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.N700S;
import net.createrealtrain.N700SInteriorLayout;
import net.createrealtrain.N700SSeats;
import net.createrealtrain.integration.CabLights;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

/** Render upright seats in banks of ten. Only the bank with a tilted chair needs per-piece poses. */
final class N700SSeatRows {
    private record Part(int index, boolean back, double z, int first, int end) {}
    private record Bank(CarMesh.Batch mesh, List<Part> parts) {}
    private final List<Bank> banks = new ArrayList<>();
    private final boolean green;
    private final int sign;

    N700SSeatRows(int car, CarMesh.Batch[] mesh, String[] names) throws IOException {
        green = N700S.green(car);
        sign = car == 16 ? -1 : 1;
        var pieces = new TreeMap<Integer,CarMesh.Batch>();
        for (int i=0; i<names.length; i++) {
            String name = names[i];
            boolean back = name.startsWith("j_back_");
            if (!back && !name.startsWith("j_pad_")) continue;
            int index = Integer.parseInt(name.substring(name.lastIndexOf('_')+1));
            int key = index*2 + (back ? 0 : 1);
            if (mesh[i].layer()!=3 || pieces.put(key,mesh[i])!=null) throw new IOException("Invalid N700S chair " + name);
            mesh[i] = null;
        }
        // Old resource packs with undivided chairs remain usable.
        if (pieces.isEmpty()) return;
        List<Double> positions = new ArrayList<>();
        for (int row=0; row<N700SInteriorLayout.rows(car); row++) {
            int id = sign < 0 ? N700SInteriorLayout.rows(car)-row : row+1;
            for (int col=0; col<(green ? 4 : 5); col++)
                if (N700SInteriorLayout.occupied(car,id,col))
                    positions.add(N700SInteriorLayout.first(car)+row*N700SInteriorLayout.pitch(car));
        }
        if (pieces.size()!=positions.size()*2 || pieces.firstKey()!=0 || pieces.lastKey()!=pieces.size()-1)
            throw new IOException("Seat count disagrees with the J13 passenger layout in car " + car);
        for (int first=0; first<pieces.size(); first+=20) {
            var group = pieces.subMap(first,first+20);
            int size = group.values().stream().mapToInt(piece -> piece.vertices().length).sum();
            float[] vertices = new float[size], normals = new float[size/20*3];
            List<Part> parts = new ArrayList<>();
            int start=0;
            for (var entry : group.entrySet()) {
                int index = entry.getKey()/2;
                var part = entry.getValue();
                int end = start+part.vertices().length;
                System.arraycopy(part.vertices(),0,vertices,start,part.vertices().length);
                System.arraycopy(part.normals(),0,normals,start/20*3,part.normals().length);
                parts.add(new Part(index,entry.getKey()%2==0,positions.get(index),start,end));
                start=end;
            }
            banks.add(new Bank(new CarMesh.Batch(-1,false,-1,-1,3,CabLights.OFF,false,false,vertices,normals,null,null),parts));
        }
    }

    private void position(PoseStack pose, Part part, float amount) {
        double height = part.back ? 2.79 : green ? 2.14 : 2.79;
        double offset = part.back ? .23 : green ? -.65 : -.38;
        double pivot = part.z + sign*offset;
        float degrees = part.back ? (green ? 20 : 15) : (green ? 6 : 3.5f);
        if (part.back) pose.translate(0,-(green ? .095 : .037)*amount, green ? .063*amount : 0);
        pose.translate(0,height,pivot);
        pose.mulPose(Axis.XP.rotationDegrees(sign*amount*degrees));
        pose.translate(0,-height,-pivot);
    }

    void draw(CarriageContraptionEntity car, float tick, PoseStack pose, MultiBufferSource buffers,
              int light, CarMesh.Model model, Vec3 eye, E235Auxiliary.Supply supply, boolean gpu) {
        boolean active = N700SSeats.active(car);
        for (var bank : banks) {
            boolean adjusted = false;
            if (active) for (var part : bank.parts) {
                if (part.back && N700SSeats.recline(car,part.index,tick)>0) {
                    adjusted=true;
                    break;
                }
            }
            if (!adjusted) {
                bank.mesh.draw(pose.last(),buffers,light,model,eye,CabLights.OFF,false,supply,0,gpu);
                continue;
            }
            for (var part : bank.parts) {
                float amount = N700SSeats.recline(car,part.index,tick);
                pose.pushPose();
                if (amount>0) position(pose,part,amount);
                bank.mesh.drawRange(pose.last(),buffers,light,model,eye,CabLights.OFF,false,supply,0,false,part.first,part.end);
                pose.popPose();
            }
        }
    }
}
