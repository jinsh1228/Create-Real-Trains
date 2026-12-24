package net.createrealtrain.diy;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("createrealtrain")
@PrefixGameTestTemplate(false)
public final class PassengerDoorQa {
    @GameTest(template="rail_yard", batch="diy_passenger_door", timeoutTicks=230)
    public static void passengerLeafLampAndLock(GameTestHelper h) {
        var level = h.getLevel();
        var floor = h.absolutePos(new BlockPos(5, 5, 12));
        var anchor = floor.above();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(anchor.south()));
        player.setYRot(Direction.NORTH.toYRot());
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var kit = new ItemStack(DiyPassengerDoors.ITEM.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, kit);
        var top = new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false);
        h.assertTrue(kit.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, top)).consumesAction(), "The standalone E235 doorway is placeable");
        var light = anchor.east().above(2);
        var signal = light.north();
        class Door {
            boolean lit() { return level.getBlockState(light).getValue(PassengerDoorBlock.LIT); }
            int step() { return level.getBlockState(anchor).getValue(PassengerDoorBlock.STEP); }
            boolean blocksPlayer() {
                var pos = anchor.east().above();
                var test = Vec3.atLowerCornerOf(pos).add(.05,.70,.50);
                return level.getBlockState(pos).getCollisionShape(level,pos).clip(test.add(0,0,-.6),test.add(0,0,.6),pos)!=null;
            }
            void click() {
                var pos = anchor.above(2);
                var state = level.getBlockState(pos);
                var hit = new BlockHitResult(Vec3.atLowerCornerOf(pos).add(.98,.42,.4), Direction.NORTH,pos,false);
                h.assertTrue(state.useWithoutItem(level,player,hit).consumesAction(), "Clicking the lintel must operate the door without a train");
            }
        }
        var door = new Door();
        h.runAtTickTime(2, () -> {
            h.assertTrue(door.blocksPlayer() && !door.lit(), "Closed leaves must block a player-height crossing with the lamp extinguished");
            level.setBlockAndUpdate(signal, Blocks.REDSTONE_BLOCK.defaultBlockState());
        });
        h.runAtTickTime(5, () -> h.assertTrue(door.lit() && door.step()==0,
            "The interior lamp must light at unlocking before the leaves clear the seal"));
        h.runAtTickTime(10, () -> h.assertTrue(!door.lit(), "The header must flash off during motion"));
        h.runAtTickTime(66, () -> {
            h.assertTrue(door.step()==8 && !door.blocksPlayer() && !door.lit(), "Open door admits a passenger and the lamp settles");
            level.removeBlock(signal,false);
        });
        h.runAtTickTime(93, () -> {
            int before = door.step();
            h.assertTrue(before>0 && before<8, "Mid-close reversal must start from a partially open leaf");
            door.click();
            h.assertTrue(door.step()==before, "Reversing the door must not jump to an endpoint");
        });
        h.runAtTickTime(155, door::click);
        h.runAtTickTime(216, () -> h.assertTrue(door.step()==0 && door.blocksPlayer() && door.lit(),
            "Landed leaves must keep flashing during the audible lock interval"));
        h.runAtTickTime(228, () -> {
            h.assertTrue(door.step()==0 && !door.lit(), "Lock completion must extinguish the door lamp");
            h.succeed();
        });
    }
}
