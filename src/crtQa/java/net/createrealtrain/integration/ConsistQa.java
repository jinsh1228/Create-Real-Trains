package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Stock;
import net.createrealtrain.platform.PlatformDoors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

final class ConsistQa {
    static BlockPos firstBank;
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;

    static void attach(ServerPlayer p, int leadId, boolean cab) {
        var lead = (CarriageContraptionEntity) p.serverLevel().getEntity(leadId);
        var train = lead.getCarriage().train;
        var last = train.carriages.getLast().anyAvailableEntity();
        E235Interaction.setDoor(lead, 0, false);
        train.speed = train.targetSpeed = 0;
        p.setItemInHand(HAND, new ItemStack(cab ? E235Stock.CAR.get() : E235Stock.MOTOR.get()));
        clickRear(p, last);
        if (train.carriages.size() != (cab ? 3 : 2))
            throw new IllegalStateException("End coupling failed, count " + train.carriages.size());
    }

    private static void clickRear(ServerPlayer p, CarriageContraptionEntity last) {
        Vec3 eye = last.toGlobalVector(E235Layout.point(last.getContraption(),0,1.06,20), 1);
        Vec3 forward = last.applyRotation(new Vec3(0, 0, -1), 1);
        float yaw = (float)Math.toDegrees(Math.atan2(-forward.x, forward.z));
        p.connection.teleport(eye.x, eye.y-p.getEyeHeight(), eye.z, yaw, 0);
        var c = last.getContraption();
        var from = last.toLocalVector(eye, 1);
        var to = last.toLocalVector(eye.add(forward.scale(p.blockInteractionRange())),1);
        BlockHitResult nearest = null;
        for (var cell : c.getBlocks().values()) {
            var hit = cell.state().getShape(c.getContraptionWorld(),cell.pos()).clip(from,to,cell.pos());
            if (hit != null && (nearest == null || hit.getLocation().distanceToSqr(from) < nearest.getLocation().distanceToSqr(from))) nearest = hit;
        }
        if (nearest == null || !last.handlePlayerInteraction(p, nearest.getBlockPos(), nearest.getDirection(), HAND))
            throw new IllegalStateException("Rear interaction failed " + nearest);
    }

    static void install(ServerPlayer p, int leadId) {
        var level = p.serverLevel();
        var lead = (CarriageContraptionEntity)level.getEntity(leadId);
        var train = lead.getCarriage().train;
        if (train.carriages.size() != 3 || !train.doubleEnded) throw new IllegalStateException("Missing terminal cab");
        for (var carriage : train.carriages) {
            var car = carriage.anyAvailableEntity();
            var c = car.getContraption();
            int side = E235Layout.isReversed(c) ? 1 : -1;
            var anchor = PlatformDoors.platformAnchor(car, side);
            var a = car.applyRotation(new Vec3(0,0,1),1);
            var b = car.applyRotation(new Vec3(side,0,0),1);
            var rear = Direction.getNearest(a.x,a.y,a.z);
            var outer = Direction.getNearest(b.x,b.y,b.z);
            for (int u=-18; u<=18; u++) for (int w=0; w<6; w++) {
                var deck = anchor.relative(rear,u).relative(outer,w);
                var facing = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
                level.setBlockAndUpdate(deck.below(),w==0 ? PlatformDoors.EDGE.get().defaultBlockState().setValue(facing,outer.getOpposite())
                    : Blocks.SMOOTH_STONE.defaultBlockState());
                if (w==1) level.setBlockAndUpdate(deck,PlatformDoors.TACTILE.get().defaultBlockState().setValue(facing,outer.getOpposite()));
            }
            p.setItemInHand(HAND,new ItemStack(PlatformDoors.KIT.get()));
            var click = new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP,anchor.below(),false);
            if (!p.getMainHandItem().useOn(new UseOnContext(p,HAND,click)).consumesAction())
                throw new IllegalStateException("Kit placement failed at " + anchor);
            for (int i=0; i<4; i++) {
                var door = car.toGlobalVector(E235Layout.point(c,side*3,2,E235Layout.passengerDoorZ(c,i)),1);
                if (Math.abs(PlatformDoors.openingCenter(level,anchor,i).subtract(door).dot(a)) > .01)
                    throw new IllegalStateException("Platform passage misaligned " + i);
            }
            if (car == lead) {
                firstBank=anchor;
                verifyCrewGate(p,lead,anchor,b);
            }
        }
        p.setItemInHand(HAND,ItemStack.EMPTY);
        E235Interaction.setDoor(lead,0,true);
    }

    private static void verifyCrewGate(ServerPlayer player, CarriageContraptionEntity car, BlockPos anchor, Vec3 outward) {
        var level = player.serverLevel();
        var passage = PlatformDoors.crewCenter(level,anchor).add(0,.82,0);
        var pos = BlockPos.containing(passage);
        var state = level.getBlockState(pos);
        var ray = outward.normalize().scale(.45);
        var hit = new BlockHitResult(passage,Direction.getNearest(outward.x,0,outward.z),pos,false);
        if (state.getCollisionShape(level,pos).clip(passage.subtract(ray),passage.add(ray),pos) == null)
            throw new IllegalStateException("Crew gate should block this opening when closed");
        state.useWithoutItem(level,player,hit);
        if (!E235Layout.doorOpen(car.getContraption(),8)
                || level.getBlockState(pos).getCollisionShape(level,pos).clip(passage.subtract(ray),passage.add(ray),pos) != null)
            throw new IllegalStateException("Crew gate did not open its own passport and side cab door");
        state.useWithoutItem(level,player,hit);
        if (E235Layout.doorOpen(car.getContraption(),8)) throw new IllegalStateException("Crew door did not close again");
        org.slf4j.LoggerFactory.getLogger("E235-QA").info("E235 QA crew access gate and matched cab leaf cleared the passage");
    }

    static void verifyShell(ServerPlayer player, CarriageContraptionEntity car) {
        var level=player.serverLevel();
        var c=car.getContraption();
        var from=car.toGlobalVector(E235Layout.point(c,-4.50,3.6,E235Layout.PASSENGER_DOORS[0]),1);
        var to=car.toGlobalVector(E235Layout.point(c,-.25,3.6,E235Layout.PASSENGER_DOORS[0]),1);
        var arrow=net.minecraft.world.entity.EntityType.ARROW.create(level);
        arrow.setPos(from);
        arrow.setDeltaMovement(to.subtract(from));
        level.addFreshEntity(arrow);
        arrow.tick();
        boolean deflected=arrow.getDeltaMovement().dot(to.subtract(from))<0;
        arrow.discard();
        if (!deflected) throw new IllegalStateException("Actual arrow did not deflect from the closed door");
        var mob=net.minecraft.world.entity.EntityType.ZOMBIE.create(level);
        mob.setPos(from.subtract(0,mob.getEyeHeight(),0));
        var eye=player.getEyePosition();
        player.setPos(to.subtract(0,player.getEyeHeight(),0));
        boolean visible=mob.hasLineOfSight(player);
        player.setPos(eye.subtract(0,player.getEyeHeight(),0));
        mob.discard();
        if (visible) throw new IllegalStateException("Car shell did not obscure mob line of sight");
        var originalMode=player.gameMode.getGameModeForPlayer();
        try {
            player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            SkeletonQa.skeletonShots(car,player);
        } finally {
            player.setGameMode(originalMode);
        }
        org.slf4j.LoggerFactory.getLogger("E235-QA").info("E235 QA skeleton bow damaged an exposed survival player and four shielded shots caused no injury");
        var paper=new ItemStack(net.minecraft.world.item.Items.PAPER);
        paper.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,net.minecraft.network.chat.Component.literal("山手線 | 試験車内広告"));
        PosterAds.apply(player,car,0,paper);
        if (!PosterAds.read(car).getFirst().text().contains("試験車内広告")) throw new IllegalStateException("Paper advertisement was not saved");
        org.slf4j.LoggerFactory.getLogger("E235-QA").info("E235 QA closed carriage deflected an arrow and blocked mob sight; named ad saved");
    }

    static void checkGate(ServerPlayer p, int leadId, boolean open) {
        if (PlatformDoors.isOpen(p.serverLevel(),firstBank,0) != open || PlatformDoors.isOpen(p.serverLevel(),firstBank,1))
            throw new IllegalStateException("Platform gate synchronization " + open + " at " + firstBank);
        if (open) E235Interaction.setDoor((CarriageContraptionEntity)p.serverLevel().getEntity(leadId),0,false);
    }

    static void openGangway(ServerPlayer player, int leadId) {
        var lead = (CarriageContraptionEntity)player.serverLevel().getEntity(leadId);
        var motor = lead.getCarriage().train.carriages.get(1).anyAvailableEntity();
        var layout = lead.getContraption();
        Vec3 start = lead.toGlobalVector(E235Layout.point(layout,0,3.32,16.55),1);
        Vec3 finish = lead.toGlobalVector(E235Layout.point(layout,0,3.32,19.45),1);
        if (!blocksRay(lead,start,finish) || !blocksRay(motor,start,finish))
            throw new IllegalStateException("Closed gangway leaves must both block walking");
        E235Interaction.setDoor(lead,11,true);
        E235Interaction.setDoor(motor,10,true);
        if (blocksRay(lead,start,finish) || blocksRay(motor,start,finish))
            throw new IllegalStateException("Open gangway still obstructs center aisle");
        for (int i=0; i<24; i++) for (double x : new double[]{-.745,0,.745}) {
            double z = 16.53+i*.13;
            Vec3 top = lead.toGlobalVector(E235Layout.point(layout,x,2.21,z),1);
            Vec3 bottom = lead.toGlobalVector(E235Layout.point(layout,x,1.53,z),1);
            if (!blocksRay(lead,top,bottom) && !blocksRay(motor,top,bottom))
                throw new IllegalStateException("Missing floor collision beneath gangway " + x + ", " + z);
        }
    }

    private static boolean blocksRay(CarriageContraptionEntity car,Vec3 start,Vec3 end) {
        Vec3 from = car.toLocalVector(start,1);
        Vec3 to = car.toLocalVector(end,1);
        var c = car.getContraption();
        for (var at : BlockPos.betweenClosed(BlockPos.containing(Math.min(from.x,to.x)-1,Math.min(from.y,to.y)-1,Math.min(from.z,to.z)-1),
                BlockPos.containing(Math.max(from.x,to.x)+1,Math.max(from.y,to.y)+1,Math.max(from.z,to.z)+1))) {
            var info = c.getBlocks().get(at);
            if (info != null && info.state().getCollisionShape(c.getContraptionWorld(),at).clip(from,to,at) != null) return true;
        }
        return false;
    }

    private ConsistQa() {}
}
