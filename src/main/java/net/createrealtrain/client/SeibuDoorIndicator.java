package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.contraptions.Contraption;
import java.util.function.IntPredicate;
import net.createrealtrain.E235Layout;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** The renewal cars have a door warning lens in each transom and a separate stacked side indicator. */
final class SeibuDoorIndicator {
    private static final RenderType LENS = RenderType.eyes(ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png"));

    static void draw(PoseStack.Pose pose,MultiBufferSource buffers,Contraption car,
                     IntPredicate warning,IntPredicate unlocked) {
        for (int door=0;door<8;door++) if (warning.test(door)) {
            int side=door<4 ? -1 : 1;
            double z=E235Layout.passengerDoorZ(car,door);
            lamp(pose,buffers,side,-side,z+.786,5.285,.085,.054,0xffff5c23);
        }
        for (int side : new int[]{-1,1}) if (unlocked.test(side))
            lamp(pose,buffers,side,side,E235Layout.isCoach(car) ? 1.56 : 2.14,4.77,.066,.092,0xffff2429);
    }

    private static void lamp(PoseStack.Pose pose,MultiBufferSource buffers,int side,int normal,double z,double y,
                             double halfWidth,double halfHeight,int color) {
        var out=buffers.getBuffer(LENS);
        float x=side*(normal==side ? 2.531f : 2.331f);
        for (int corner=0;corner<4;corner++) {
            int w=corner==0 || corner==3 ? -1 : 1;
            int h=corner<2 ? -1 : 1;
            out.addVertex(pose,x,(float)(y+h*halfHeight),(float)(z-w*normal*halfWidth))
                .setColor(color).setUv(.5f,.5f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(pose,normal,0,0);
        }
    }
    private SeibuDoorIndicator() {}
}
