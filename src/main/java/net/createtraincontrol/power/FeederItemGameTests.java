package net.createtraincontrol.power;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FeederItemGameTests {
    private static void click(GameTestHelper h, ServerPlayer player, BlockPos pos, boolean sneak) {
        player.setPos(Vec3.atCenterOf(pos).add(0, 0, -2.5));
        player.setShiftKeyDown(sneak);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, .5, 0), Direction.UP, pos, false);
        var result = player.gameMode.useItemOn(player, h.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
        h.assertTrue(result.consumesAction(), "Expected a handled right click at " + pos + ", got " + result);
    }

    @GameTest(template = "test_substations")
    public static void feederChoosesSectionWithoutLosingItsWire(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var pos = h.absolutePos(new BlockPos(4, 2, 5));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CRTSection"));
        player.setGameMode(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RailBlocks.FEEDER_WIRE.get()));
        level.setBlockAndUpdate(pos, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.XO));
        var node = grid.put(pos, Vec3.atBottomCenterOf(pos), 6, false, false);
        try {
            click(h, player, pos, true);
            h.assertTrue(node.section == LineGrid.Section.AUTO, "A dead end cannot form a parallel overlap");
            for (var adjacent : java.util.List.of(pos.east(), pos.west())) {
                grid.join(node, grid.put(adjacent, Vec3.atBottomCenterOf(adjacent), 6, false, false));
            }
            click(h, player, pos, true);
            h.assertTrue(node.section == LineGrid.Section.AIR && node.boundary, "The first click sets a manual air section");
            click(h, player, pos, false);
            h.assertTrue(node.section == LineGrid.Section.AIR, "Inspection is read-only");
            click(h, player, pos, true);
            h.assertTrue(node.neutral, "The second click selects an isolated neutral gap");
            click(h, player, pos, true);
            h.assertTrue(!node.neutral && !node.boundary && node.section == LineGrid.Section.AUTO, "The third click restores automatic placement");
            node.clear = true;
            click(h, player, pos, true);
            h.assertTrue(node.section == LineGrid.Section.AUTO, "Manual sections also respect stopping clearance");
        } finally {
            grid.cut(pos.east());
            grid.cut(pos.west());
            grid.cut(pos);
            level.removeBlock(pos, false);
        }
        h.succeed();
    }

    @GameTest(template = "test_substations")
    public static void wireUsesAnyTransformerPartAndKeepsTheSelectedTrack(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var root = h.absolutePos(new BlockPos(3, 2, 3));
        var terminal = root.above(3).east().north();
        var near = root.east(3);
        var far = root.east(6);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CRTFeederTest"));
        player.setGameMode(GameType.SURVIVAL);
        level.setBlockAndUpdate(root.below(), Blocks.STONE.defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(RailBlocks.SUBSTATION.get()));
        click(h, player, root.below(), false);
        h.assertTrue(level.getBlockState(terminal).is(RailBlocks.SUBSTATION_PART.get()), "The test targets a real upper bushing");
        var plant = (RailBlocks.PlantEntity) level.getBlockEntity(root);
        var track = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO);
        level.setBlockAndUpdate(near, track);
        level.setBlockAndUpdate(far, track);
        TrackWiring.connect(level, near, near, player);
        var wire = new ItemStack(RailBlocks.FEEDER_WIRE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wire);
        try {
            click(h, player, terminal, false);
            h.assertTrue(wire.getItem().isFoil(wire), "A click on an upper part selects the machine");
            click(h, player, far, false);
            h.assertTrue(wire.getItem().isFoil(wire), "An unelectrified track can be retried");
            TrackWiring.connect(level, far, far, player);
            click(h, player, far, false);
            h.assertTrue(!wire.getItem().isFoil(wire) && wire.getCount() == 1 && grid.feeds.get(root) != null
                && far.equals(grid.feeds.get(root).manual), "The reusable lead selects the farther line explicitly");
            var saved = LineGrid.load(grid.save(new CompoundTag(), level.registryAccess()), level.registryAccess());
            h.assertTrue(far.equals(saved.feeds.get(root).manual), "The selected track survives a grid save");
            click(h, player, root, false);
            click(h, player, terminal, true);
            h.assertTrue(!wire.getItem().isFoil(wire) && far.equals(grid.feeds.get(root).manual), "Cancelling leaves the previous connection intact");
            click(h, player, terminal, true);
            h.assertTrue(grid.feeds.get(root).manual == null && plant.mode == 0, "Sneaking again restores automatic selection without changing voltage");
        } finally {
            TrackWiring.remove(level, near);
            TrackWiring.remove(level, far);
            level.removeBlock(root, false);
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void relayWireRejectsInvalidEndpointsAndCanRetry(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var source = h.absolutePos(new BlockPos(2, 2, 2));
        var target = source.east(4);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "CRTRelayTest"));
        player.setGameMode(GameType.SURVIVAL);
        level.setBlockAndUpdate(source, RailBlocks.RELAY.get().defaultBlockState());
        level.setBlockAndUpdate(target, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.XO));
        TrackWiring.connect(level, target, target, player);
        var wire = new ItemStack(RailBlocks.FEEDER_WIRE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, wire);
        try {
            click(h, player, source, false);
            CustomData.update(DataComponents.CUSTOM_DATA, wire, tag -> tag.putString("FeederDimension", "minecraft:the_nether"));
            click(h, player, target, false);
            h.assertTrue(!wire.getItem().isFoil(wire), "A selection from another dimension is cleared");
            click(h, player, source, false);
            CustomData.update(DataComponents.CUSTOM_DATA, wire, tag -> tag.putLong("FeederSource", target.east(49).asLong()));
            click(h, player, target, false);
            h.assertTrue(wire.getItem().isFoil(wire), "Out-of-range selections cannot place a lead");
            click(h, player, source, false);
            click(h, player, target, false);
            h.assertTrue(target.equals(grid.feeds.get(source).manual) && !wire.getItem().isFoil(wire), "A relay also accepts a manual lead");
            h.assertFalse(RailPower.connectFeeder(level, source, source), "Self-connections are rejected");
            click(h, player, source, false);
            level.removeBlock(source, false);
            click(h, player, target, false);
            h.assertTrue(!wire.getItem().isFoil(wire) && !grid.feeds.containsKey(source), "A stale item cannot recreate a removed relay");
        } finally {
            TrackWiring.remove(level, target);
            level.removeBlock(source, false);
        }
        h.succeed();
    }
}
