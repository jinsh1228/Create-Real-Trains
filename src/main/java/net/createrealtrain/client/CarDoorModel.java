package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.MultiBufferSource;

/** Uses the same doorway profiles, painted leaves and interior diffuser as the E235 car mesh. */
public final class CarDoorModel {
    public static void draw(PoseStack pose,MultiBufferSource buffers,int light,float opening,boolean lamp) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(-90));
        float scale = (float)E235Layout.COMPACT_SCALE;
        pose.scale(scale,scale,scale);
        pose.translate(-2.50,-2,0);
        var model = CarMesh.get("e235_door");
        for (var batch : model.batches()) {
            if (batch.door() < 0) {
                batch.drawDoorModule(pose.last(),buffers,light,model,Float.NEGATIVE_INFINITY,true);
                continue;
            }
            if (opening >= 1) continue;
            pose.pushPose();
            float limit = batch.firstLeaf() ? -1.125f : 1.125f;
            pose.translate(0,0,limit*opening);
            batch.drawDoorModule(pose.last(),buffers,light,model,limit*(1-opening),batch.firstLeaf());
            pose.popPose();
        }
        PassengerDoorLamp.draw(pose.last(),buffers,light,1,0,lamp);
        pose.popPose();
    }

    private CarDoorModel() {}
}
