package net.createrealtrain.diy;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.createrealtrain.client.CarDoorModel;
import net.createrealtrain.platform.GateRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class PassengerDoorRenderer implements BlockEntityRenderer<PassengerDoorController> {
    public PassengerDoorRenderer(BlockEntityRendererProvider.Context context) {}

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(DiyPassengerDoors.CONTROLLER.get(),PassengerDoorRenderer::new);
    }

    @Override public void render(PassengerDoorController controller,float partial,PoseStack pose,MultiBufferSource out,int light,int overlay) {
        if (controller.getLevel() == null) return;
        draw(controller.getBlockState(),controller.motion,controller.getLevel().getGameTime()+partial,pose,out,light);
    }

    @Override public AABB getRenderBoundingBox(PassengerDoorController controller) {
        var state = controller.getBlockState();
        var pos = controller.getBlockPos();
        if (!(state.getBlock() instanceof PassengerDoorBlock door)) return new AABB(pos);
        var last = PassengerDoorBlock.part(pos,state,door.width()-1,door.rows()-1);
        return new AABB(pos).minmax(new AABB(last));
    }

    static void draw(BlockState state,CompoundTag motion,double time,PoseStack pose,MultiBufferSource out,int light) {
        if (!(state.getBlock() instanceof PassengerDoorBlock door) || !PassengerDoorBlock.isAnchor(state)) return;
        float opening = PassengerDoorDrive.fraction(state,motion,time);
        boolean lit = state.getValue(PassengerDoorBlock.LIT);
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(switch (state.getValue(PassengerDoorBlock.FACING)) {
            case NORTH -> 0; case EAST -> -90; case SOUTH -> 180; default -> 90;
        }));
        pose.translate((door.width()-1)*.5,0,0);
        if (door.platform) GateRenderer.drawModule(pose,out,light,opening,state.getValue(PassengerDoorBlock.OPEN),lit);
        else CarDoorModel.draw(pose,out,light,opening,lit);
        pose.popPose();
    }
}
