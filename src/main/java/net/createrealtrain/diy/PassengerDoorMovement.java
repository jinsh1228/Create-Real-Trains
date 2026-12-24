package net.createrealtrain.diy;

import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.behaviour.MovementContext;
import com.simibubi.create.content.contraptions.render.ContraptionMatrices;
import com.simibubi.create.foundation.virtualWorld.VirtualRenderWorld;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

final class PassengerDoorMovement implements MovementBehaviour {
    @Override public boolean disableBlockEntityRendering() { return true; }

    @Override @OnlyIn(Dist.CLIENT)
    public void renderInContraption(MovementContext ctx,VirtualRenderWorld world,ContraptionMatrices matrices,MultiBufferSource out) {
        if (!PassengerDoorBlock.isAnchor(ctx.state) || ctx.contraption.entity == null) return;
        var info = ctx.contraption.getBlocks().get(ctx.localPos);
        if (info == null) return;
        float partial = AnimationTickHolder.getPartialTicks();
        var worldPos = ctx.contraption.entity.toGlobalVector(Vec3.atCenterOf(ctx.localPos).add(0,1,0),partial);
        int light = LevelRenderer.getLightColor(ctx.world,BlockPos.containing(worldPos));
        var pose = matrices.getViewProjection();
        pose.pushPose();
        ContraptionMatrices.transform(pose,matrices.getModel());
        var motion = info.nbt() == null ? null : info.nbt().getCompound(PassengerDoorController.MOTION);
        PassengerDoorRenderer.draw(info.state(),motion,
            ctx.world.getGameTime()+partial,pose,out,light);
        pose.popPose();
    }

    @Override public void tick(MovementContext ctx) {
        if (ctx.world.isClientSide || !PassengerDoorBlock.isAnchor(ctx.state) || ctx.contraption.entity == null) return;
        var drive = PassengerDoorDrive.moving(ctx.contraption.entity, ctx.localPos);
        if (drive == null) return;
        drive.advance();
        if ((ctx.world.getGameTime() & 1) == 0) {
            // advance() may have changed the current state before the redstone edge.
            PassengerDoorDrive.moving(ctx.contraption.entity, ctx.localPos).checkPower();
        }
    }

    static final class Interaction extends MovingInteractionBehaviour {
        @Override public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos pos, AbstractContraptionEntity entity) {
            if (player.isSpectator() || !entity.canInteractWithBlock(player, pos, player.blockInteractionRange()+1)) return false;
            var info = entity.getContraption().getBlocks().get(pos);
            if (info == null || !(info.state().getBlock() instanceof PassengerDoorBlock)) return false;
            if (!entity.level().isClientSide) {
                var drive = PassengerDoorDrive.moving(entity, PassengerDoorBlock.anchor(pos, info.state()));
                if (drive == null) return false;
                drive.toggle();
            }
            return true;
        }
    }
}
