package net.createtraincontrol.power;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SlabTrackGameTests {
    @GameTest(template = "test_substations")
    public static void slabJointsAndEndCaps(GameTestHelper h) {
        var base = SlabTrack.BLOCK.get().defaultBlockState();
        for (var shape : new TrackShape[]{TrackShape.XO, TrackShape.ZO, TrackShape.PD, TrackShape.ND}) {
            var state = base.setValue(TrackBlock.SHAPE, shape);
            int pitch = shape == TrackShape.XO || shape == TrackShape.ZO ? 7 : 5;
            int variants = 0;
            for (int n = -32; n <= 32; ++n) {
                var pos = new BlockPos(shape == TrackShape.ZO ? 5 : n, 3,
                    shape == TrackShape.XO ? -11 : shape == TrackShape.ND ? -n : n);
                int slot = Math.abs((int) RandomSource.create(state.getSeed(pos)).nextLong()) % pitch;
                int along = shape == TrackShape.XO ? pos.getX() : pos.getZ();
                h.assertTrue((slot == pitch - 1) == (Math.floorMod(along, pitch) == 2),
                    "Continuous concrete slabs across negative coordinates and chunk boundaries");
                variants |= 1 << (slot / (pitch / 2));
            }
            h.assertTrue(variants == 7, "Both weathering finishes and a concrete stopper appear");
            for (Direction side : Direction.values()) {
                boolean along = shape == TrackShape.XO && side.getAxis() == Direction.Axis.X
                    || shape == TrackShape.ZO && side.getAxis() == Direction.Axis.Z;
                h.assertTrue(state.skipRendering(state, side) == along, "Only matching straight end faces disappear");
                h.assertTrue(!state.skipRendering(AllBlocks.TRACK.get().defaultBlockState(), side),
                    "Keep exposed slab ends where ordinary track starts");
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_substations")
    public static void slabUsesCreatePlacementAndKeepsItsOwnMaterial(GameTestHelper h) {
        var level = h.getLevel();
        var item = SlabTrack.ITEM.get();
        var block = SlabTrack.BLOCK.get();
        var material = SlabTrack.MATERIAL;
        var stack = material.asStack(2);
        h.assertTrue(stack.is(item) && block.asItem() == item && item.getBlock() == block
                && TrackMaterial.fromItem(item) == material && material.getBlock() == block
                && TrackMaterial.deserialize(material.id.toString()) == material
                && material.trackType == TrackMaterial.TrackType.STANDARD,
            "Slab track keeps its material in inventories and on the saved graph");
        h.assertTrue(AllBlocks.TRACK.get().asItem() == AllBlocks.TRACK.asItem()
                && TrackMaterial.fromItem(AllBlocks.TRACK.asItem()) == TrackMaterial.ANDESITE,
            "Ordinary Create track keeps its own item and material");
        h.assertTrue(AllBlockEntityTypes.TRACK.get().isValid(block.defaultBlockState().setValue(TrackBlock.HAS_BE, true)),
            "Create track entities can store slab curves");
        var base = h.absolutePos(new BlockPos(4, 1, 3));
        level.setBlockAndUpdate(base, Blocks.SMOOTH_STONE.defaultBlockState());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(base.west(2).above()));
        player.setYRot(-90);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(base.above()), Direction.UP, base, false);
        var placed = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        var state = level.getBlockState(base.above());
        h.assertTrue(placed.consumesAction() && stack.getCount() == 1 && state.is(block),
            "Survival placement consumes exactly one slab track");
        var tracks = com.simibubi.create.Create.asResource("tracks");
        h.assertTrue(state.is(TagKey.create(Registries.BLOCK, tracks)) && stack.is(TagKey.create(Registries.ITEM, tracks)),
            "The block and item both belong to Create's tracks tags");
        var drops = Block.getDrops(state, level, base.above(), null);
        h.assertTrue(drops.size() == 1 && drops.getFirst().is(item), "Removing a slab returns a slab");
        var start = new BlockHitResult(Vec3.atBottomCenterOf(base.above()), Direction.UP, base.above(), false);
        stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, start));
        h.assertTrue(stack.has(AllDataComponents.TRACK_CONNECTING_FROM) && stack.getCount() == 1,
            "The next click selects a native Create extension without consuming track");
        h.succeed();
    }

    @GameTest(template = "test_substations", timeoutTicks = 100)
    public static void shinkansenWireCrossesSlabAndCreateTracks(GameTestHelper h) {
        var level = h.getLevel();
        for (int x = 1; x <= 21; ++x) {
            var block = x <= 10 ? SlabTrack.BLOCK.get() : AllBlocks.TRACK.get();
            h.setBlock(new BlockPos(x, 2, 3), block.defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.XO));
        }
        var first = h.absolutePos(new BlockPos(2, 2, 3));
        var end = first.east(18);
        var supply = first.south(2);
        h.runAfterDelay(15, () -> {
            var grid = RailPower.grid(level);
            try {
                h.assertTrue(TrackWiring.connectShinkansen(level, first, end, null, 8) == 19,
                    "The dedicated wire follows the Create graph through the material change");
                grid.publish(supply, RailPower.SHINKANSEN_VOLTS, false, 12_288);
                grid.feeds.get(supply).manual = first;
                grid.rebuild();
                h.assertTrue(grid.wires.get(first).shinkansen && grid.wires.get(end).shinkansen
                        && grid.voltage(grid.wires.get(end), level.getGameTime()) > 24_000,
                    "The 25 kV line feeds the full span across the joint");
                h.assertTrue(TrackWiring.connect(level, first, end, null, 12) == 19,
                    "The same track can be rewired for conventional rolling stock");
                grid.rebuild();
                h.assertTrue(!grid.wires.get(first).shinkansen && grid.voltage(grid.wires.get(first), level.getGameTime()) == 0,
                    "A concrete track bed cannot bypass voltage and wire isolation");
            } finally {
                RailPower.remove(level, supply);
                TrackWiring.disconnect(level, first, end, null);
            }
            h.succeed();
        });
    }
}
