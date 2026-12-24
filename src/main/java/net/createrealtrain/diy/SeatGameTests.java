package net.createrealtrain.diy;

import com.simibubi.create.AllTags;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class SeatGameTests {
    @GameTest(template="rail_yard", batch="diy_seats")
    public static void benchAndHandrails(GameTestHelper h) {
        var world = h.getLevel();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var seat = h.absolutePos(new BlockPos(4, 6, 12));
        player.setPos(Vec3.atBottomCenterOf(seat).add(0, 0, -2));
        player.setYRot(0);
        place(h, player, seat, DiySeats.SEAT.get());
        var state = world.getBlockState(seat);
        h.assertTrue(state.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.NORTH
            && AllTags.AllBlockTags.SEATS.matches(state), "Create must recognize the aisle-facing E235 bench as a seat");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var hit = new BlockHitResult(Vec3.atCenterOf(seat), Direction.UP, seat, false);
        state.useItemOn(ItemStack.EMPTY, world, player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(player.getVehicle() instanceof SeatEntity, "Right-clicking the placed seat must seat the player");
        player.stopRiding();
        player.setPos(Vec3.atBottomCenterOf(seat).add(0,0,-2));
        for (var fitting : new Block[]{DiySeats.HANDRAIL.get(), DiySeats.POLE.get()}) {
            var base = fitting == DiySeats.POLE.get() ? seat.north() : seat.east();
            place(h, player, base, fitting);
            var lower = world.getBlockState(base);
            var upper = world.getBlockState(base.above());
            h.assertTrue(upper.is(fitting) && upper.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER
                && upper.getValue(BlockStateProperties.HORIZONTAL_FACING) == Direction.NORTH, "Handrail halves must follow the seat");
            if (fitting == DiySeats.HANDRAIL.get()) h.assertTrue(lower.getValue(BlockStateProperties.DOOR_HINGE) == DoorHingeSide.LEFT,
                "The end screen belongs flush against the adjacent seat");
            h.assertTrue(BlockMovementChecks.isBlockAttachedTowards(lower, world, base, Direction.UP)
                && BlockMovementChecks.isBlockAttachedTowards(upper, world, base.above(), Direction.DOWN), "Either handrail half must carry its partner");
            world.destroyBlock(base.above(),true);
            h.assertTrue(world.isEmptyBlock(base) && world.isEmptyBlock(base.above()), "Breaking the upper segment must remove the entire fitting");
            int recovered = world.getEntitiesOfClass(ItemEntity.class, new AABB(base).inflate(2)).stream()
                .map(ItemEntity::getItem).filter(stack -> stack.is(fitting.asItem())).mapToInt(ItemStack::getCount).sum();
            h.assertTrue(recovered == 1, "The fitting must drop exactly one placeable component");
        }
        h.succeed();
    }

    private static void place(GameTestHelper h, Player player, BlockPos pos, Block block) {
        var level = h.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState());
        var stack = new ItemStack(block);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(pos), Direction.UP, pos.below(), false);
        h.assertTrue(stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
            && level.getBlockState(pos).is(block) && stack.isEmpty(), "Place the complete component with one item");
    }
}
