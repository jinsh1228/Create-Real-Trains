package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Install a kit at a future stop, using the actual side, door pitches and cab handedness of the scheduled car. */
public final class YamanoteGateQa {
    private YamanoteGateQa() {}

    /** Put a passenger in a real open bay so the normal closing logic triggers the warning. */
    public static net.minecraft.world.entity.npc.Villager passenger(net.minecraft.server.level.ServerLevel level, BlockPos anchor) {
        if (!(level.getBlockEntity(anchor) instanceof GateBank bank) || !bank.wantsOpen(1))
            throw new IllegalStateException("Expected a platform gate open for boarding at " + anchor);
        var visitor = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (visitor == null) throw new IllegalStateException("Could not create passenger");
        visitor.setNoAi(true);
        visitor.setPos(bank.center(1));
        if (!level.addFreshEntity(visitor)) throw new IllegalStateException("Could not board passenger");
        return visitor;
    }

    /** In the trial line the track centre is two blocks west of the platform anchors. */
    public static net.minecraft.world.entity.npc.Villager insideDoor(net.minecraft.server.level.ServerLevel level, BlockPos anchor) {
        if (!(level.getBlockEntity(anchor) instanceof GateBank bank) || !bank.wantsOpen(2))
            throw new IllegalStateException("Expected a second open bay at " + anchor);
        var rider = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (rider == null) throw new IllegalStateException("Could not create rider");
        rider.setNoAi(true);
        rider.setNoGravity(true);
        rider.setPos(bank.center(2).add(-2 + 2.47*E235Layout.COMPACT_SCALE - rider.getBbWidth()/2, .1, 0));
        if (!level.addFreshEntity(rider)) throw new IllegalStateException("Could not put rider against car door");
        return rider;
    }

    public static boolean onlyFirstObstruction(net.minecraft.server.level.ServerLevel level, BlockPos anchor) {
        return level.getBlockEntity(anchor) instanceof GateBank bank && bank.obstructed(1) && !bank.obstructed(2)
            && bank.wantsOpen(1) && !bank.wantsOpen(2);
    }

    public static void install(ServerPlayer player, BlockPos anchor, CarriageContraptionEntity car) {
        var level = player.serverLevel();
        var rear = PlatformDoors.rear(car);
        int side = PlatformDoors.carPoint(car,1,2,0).x > PlatformDoors.carPoint(car,-1,2,0).x ? 1 : -1;
        var original = PlatformDoors.platformAnchor(car,side);
        var centers = new double[4];
        for (int i = 0; i < centers.length; i++) {
            var door = PlatformDoors.carPoint(car,side*3,2,E235Layout.passengerDoorZ(car.getContraption(),i));
            centers[i] = PlatformDoors.coordinate(door,original,rear);
        }
        var hand = InteractionHand.MAIN_HAND;
        player.setYRot(rear.getOpposite().toYRot());
        var kit = new ItemStack(PlatformDoors.KIT.get());
        player.setItemInHand(hand,kit);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(anchor),Direction.UP,anchor.below(),false);
        if (!kit.useOn(new UseOnContext(player,hand,hit)).consumesAction()
                || !(level.getBlockEntity(anchor) instanceof GateBank bank) || bank.rear()!=rear)
            throw new IllegalStateException("No correctly oriented platform kit at " + anchor);
        int trackSide = rear.getClockWise()==Direction.WEST ? 1 : -1;
        bank.configure(centers,!E235Layout.isCoach(car.getContraption()),trackSide,true);
    }
}
