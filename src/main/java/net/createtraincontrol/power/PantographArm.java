package net.createtraincontrol.power;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.Map;
import java.util.WeakHashMap;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createrealtrain.client.PantographRenderer;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid=CreateTrainControl.MOD_ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class PantographArm implements BlockEntityRenderer<PantographBlock.Base> {
    private static final Map<Object,Stroke> ARMS=new WeakHashMap<>();

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(RailBlocks.COLLECTOR.get(),ctx -> new PantographArm());
    }

    @Override public void render(PantographBlock.Base base,float partial,PoseStack pose,MultiBufferSource out,
                                 int light,int overlay) {
        if (base.getLevel()==null) return;
        var state=base.getBlockState();
        if (!state.is(RailBlocks.PANTOGRAPH.get())) return;
        display(base,base.getLevel(),base.getBlockPos(),state,pose,out,light,.40,partial);
    }

    static Vec3 contact(CarriageContraptionEntity car,BlockPos pos,float partial) {
        if (car.getContraption()==null) return null;
        var info=car.getContraption().getBlocks().get(pos);
        if (info==null || !PantographBlock.enabled(info.state())) return null;
        var base=car.toGlobalVector(Vec3.atBottomCenterOf(pos),partial)
            .add(car.getPosition(partial).subtract(car.position()));
        var up=car.applyRotation(new Vec3(0,1,0),partial);
        var dir=info.state().getValue(PantographBlock.FACING);
        var forward=car.applyRotation(Vec3.atLowerCornerOf(dir.getNormal()),partial);
        return WireRenderer.contact(base,up,forward);
    }

    static void moving(MovementContext ctx, ContraptionMatrices matrices, MultiBufferSource out) {
        var vehicle=ctx.contraption.entity;
        if (vehicle==null) return;
        var info=ctx.contraption.getBlocks().get(ctx.localPos);
        if (info==null || !info.state().is(RailBlocks.PANTOGRAPH.get())) return;
        float partial=AnimationTickHolder.getPartialTicks();
        var foot=vehicle.toGlobalVector(Vec3.atBottomCenterOf(ctx.localPos),partial)
            .add(vehicle.getPosition(partial).subtract(vehicle.position()));
        double target=PantographContact.MIN_HEIGHT;
        if (vehicle instanceof CarriageContraptionEntity car && PantographBlock.enabled(info.state())) {
            Vec3 hit=contact(car,ctx.localPos,partial);
            target=hit==null ? 2.35 : hit.subtract(foot).dot(car.applyRotation(new Vec3(0,1,0),partial));
        }
        var pos=BlockPos.containing(foot);
        var pose=matrices.getViewProjection();
        pose.pushPose();
        ContraptionMatrices.transform(pose,matrices.getModel());
        display(ctx,ctx.world,pos,info.state(),pose,out,LevelRenderer.getLightColor(ctx.world,pos),target,partial);
        pose.popPose();
    }

    private static final class Stroke {
        double h, time=Double.NaN, snow;
        long weather=Long.MIN_VALUE;
    }

    private static void display(Object key, Level world, BlockPos pos, BlockState state,PoseStack pose,
                                MultiBufferSource out,int light,double target,float partial) {
        var arm=ARMS.computeIfAbsent(key,k -> new Stroke());
        double now=world.getGameTime()+partial;
        if (Double.isNaN(arm.time) || now<arm.time || now-arm.time>40 || Math.abs(target-arm.h)<.17)
            arm.h=target;
        else {
            double step=(now-arm.time)*Math.max(.074,Math.max(target,arm.h)/38);
            arm.h+=Math.clamp(target-arm.h,-step,step);
        }
        arm.time=now;
        if (arm.weather==Long.MIN_VALUE || now-arm.weather>=10) {
            long ticks=arm.weather==Long.MIN_VALUE ? 0 : Math.clamp(world.getGameTime()-arm.weather,0,40);
            arm.weather=world.getGameTime();
            if (world.isRaining() || arm.snow>0) {
                var head=pos.above((int)arm.h);
                if (world.hasChunkAt(head)) {
                    boolean cold=world.getBiome(head).value().getPrecipitationAt(head)==Biome.Precipitation.SNOW;
                    boolean falling=world.isRaining() && world.canSeeSky(head);
                    arm.snow=Math.clamp(arm.snow+ticks*(cold && falling ? .0525 : cold ? -.012 : -.07),0,63);
                }
            }
        }
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(180-state.getValue(PantographBlock.FACING).toYRot()));
        PantographRenderer.mounted(pose,out,light,arm.h,(int)arm.snow,System.identityHashCode(key));
        pose.popPose();
    }
}
