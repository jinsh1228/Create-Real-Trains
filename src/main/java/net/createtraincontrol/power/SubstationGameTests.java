package net.createtraincontrol.power;

import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SubstationGameTests {
    private static boolean place(Player player, BlockPos root, ItemStack item) {
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(root), Direction.UP, root.below(), false);
        return ((BlockItem) item.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, item, hit)).consumesAction();
    }

    private static long drops(GameTestHelper h, BlockPos root) {
        return h.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(root).inflate(4)).stream()
            .map(ItemEntity::getItem).filter(s -> s.is(RailBlocks.SUBSTATION.asItem())).mapToInt(ItemStack::getCount).sum();
    }

    @GameTest(template = "test_empty")
    public static void transformerOccupiesItsFootprintAndDropsOnce(GameTestHelper h) {
        var level = h.getLevel();
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var root = h.absolutePos(new BlockPos(4, 2, 4));
        var item = new ItemStack(RailBlocks.SUBSTATION.get());
        var corner = root.above(3).east().south();
        level.setBlockAndUpdate(root.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(corner, Blocks.STONE.defaultBlockState());
        h.assertTrue(!place(player, root, item) && item.getCount() == 1 && level.isEmptyBlock(root)
            && level.getBlockState(corner).is(Blocks.STONE), "An obstructed upper corner blocks placement without consuming the item");
        level.removeBlock(corner, false);
        level.setBlockAndUpdate(root.east(), Blocks.IRON_BLOCK.defaultBlockState());
        h.assertTrue(place(player, root, item) && item.isEmpty(), "The complete machine consumes one item");
        h.assertTrue(level.getBlockState(root.east()).is(Blocks.IRON_BLOCK) && level.isEmptyBlock(root.west()),
            "Both X-axis shaft ports remain clear of part blocks");
        for (int i = 0; i < SubstationPart.COUNT; i++) {
            if (SubstationPart.occupied(i)) {
                var cell = SubstationPart.cell(root, i);
                var state = level.getBlockState(cell);
                h.assertTrue(state.is(RailBlocks.SUBSTATION_PART.get()) && state.getValue(SubstationPart.PART) == i
                    && SubstationPart.center(cell, i).equals(root), "The part index locates exactly one parent: " + i);
            }
        }
        var top = root.above(2);
        var upper = level.getBlockState(top);
        var plant = (RailBlocks.PlantEntity) level.getBlockEntity(root);
        player.setShiftKeyDown(true);
        upper.useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(top), Direction.UP, top, false));
        player.setShiftKeyDown(false);
        h.assertTrue(upper.getValue(SubstationPart.PART) == 22 && plant.nominal() == 20000,
            "Operating the top half changes the actual parent supply");
        h.assertTrue(upper.getBlock().onDestroyedByPlayer(upper, level, top, player, true, upper.getFluidState()),
            "Breaking the top dismantles the machine");
        upper.getBlock().playerDestroy(level, player, top, upper, null, ItemStack.EMPTY);
        h.assertTrue(level.isEmptyBlock(root) && level.isEmptyBlock(top) && level.isEmptyBlock(corner)
            && level.getBlockState(root.east()).is(Blocks.IRON_BLOCK) && drops(h, root) == 1,
            "Harvesting gives one parent and preserves adjacent machinery");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void transformerTeardownPreservesReplacementsAndRelay(GameTestHelper h) {
        var level = h.getLevel();
        var root = h.absolutePos(new BlockPos(4, 2, 4));
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        level.setBlockAndUpdate(root.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(root.west(), RailBlocks.RELAY.get().defaultBlockState());
        h.assertTrue(place(player, root, new ItemStack(RailBlocks.SUBSTATION.get())), "The feeder gap accepts neighbouring equipment");
        level.setBlockAndUpdate(root.above(), Blocks.GOLD_BLOCK.defaultBlockState());
        h.assertTrue(level.isEmptyBlock(root) && level.getBlockState(root.above()).is(Blocks.GOLD_BLOCK)
            && level.getBlockState(root.west()).is(RailBlocks.RELAY.get()) && drops(h, root) == 0,
            "A replacement is retained and commands do not duplicate a machine");
        level.removeBlock(root.above(), false);
        h.assertTrue(place(player, root, new ItemStack(RailBlocks.SUBSTATION.get())), "The footprint is reusable");
        level.destroyBlock(root.north(), true);
        h.assertTrue(level.isEmptyBlock(root) && drops(h, root) == 1, "World destruction of a part drops one parent machine");
        level.setBlockAndUpdate(root, RailBlocks.SUBSTATION.get().defaultBlockState());
        h.assertTrue(level.isEmptyBlock(root.above(2)), "Command placement keeps existing single-block fixtures compatible");
        level.removeBlock(root, false);
        h.succeed();
    }
}
