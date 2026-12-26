package net.createtraincontrol.wayside;

import com.simibubi.create.content.trains.signal.SignalBlockEntity.SignalState;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WaysideGameTests {
    @GameTest(template = "test_empty")
    public static void waysideLampMasks(GameTestHelper h) {
        h.assertTrue(Kind.FIVE.lamps(0).equals("--R--") && Kind.FIVE.lamps(3).equals("Y--Y-")
            && Kind.FIVE.lamps(4).equals("---Y-") && Kind.FIVE.lamps(11).equals("-Y--G")
            && Kind.FIVE.lamps(12).equals("----G"), "Five-aspect stack must follow R, YY, Y, YG, G");
        h.assertTrue(!Kind.FOUR.permits(2) && Kind.FOUR.lamps(8).equals("Y--G")
            && Kind.THREE.lamps(11).equals("-Y-") && Kind.THREE.lamps(15).equals("G--"),
            "Missing aspects must fall back to the more restrictive indication");
        h.assertTrue(Kind.SHUNT.lamps(11).equals("WW-") && Kind.SHUNT.lamps(15).equals("W-W"),
            "Horizontal and diagonal white pairs");
        h.assertTrue(SignalPanel.mirror(SignalState.INVALID) == 0 && SignalPanel.mirror(SignalState.RED) == 0
            && SignalPanel.mirror(SignalState.YELLOW) == 6 && SignalPanel.mirror(SignalState.GREEN) == 15,
            "Mirror Create indications, including invalid boundaries");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void controllerRequiresTrackEvenWhenHeadHasPower(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, Wayside.THREE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(pos.south(), Wayside.CONTROLLER.get().defaultBlockState());
        var head = (SignalPanel) level.getBlockEntity(pos);
        head.refresh();
        h.assertTrue(head.lamps().equals("--R"), "No track target must override the old redstone mode");
        level.removeBlock(pos.south(), false);
        head.refresh();
        h.assertTrue(head.lamps().equals("G--"), "Removing a controller restores the old mode");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void waysideStackAndLabels(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 3, 3));
        level.setBlockAndUpdate(pos.above(2), Wayside.BRIDGE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Wayside.NAME.get().defaultBlockState());
        level.setBlockAndUpdate(pos, Wayside.FIVE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.below(), Wayside.ROUTE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.below(2), Wayside.ATS.get().defaultBlockState());
        var head = (SignalPanel) level.getBlockEntity(pos);
        var route = (SignalPanel) level.getBlockEntity(pos.below());
        var name = (SignalPanel) level.getBlockEntity(pos.above());
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var tag = new ItemStack(Items.NAME_TAG);
        tag.set(DataComponents.CUSTOM_NAME, Component.literal("14一場 東2"));
        player.setItemInHand(InteractionHand.MAIN_HAND, tag);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos.above()), Direction.NORTH, pos.above(), false);
        ((Module.Panel) name.getBlockState().getBlock()).useItemOn(tag, name.getBlockState(), level, pos.above(),
            player, InteractionHand.MAIN_HAND, hit);
        h.assertTrue(name.saveWithoutMetadata(level.registryAccess()).getString("Label").equals("14一場 東2")
            && tag.getCount() == 1, "Two-column label saved without consuming the tag");
        route.setLabel("←|14");
        head.refresh();
        route.refresh();
        h.assertTrue(head.lamps().equals("--R--") && route.route().isEmpty(), "No input must display stop");
        level.setBlockAndUpdate(pos.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        head.refresh();
        route.refresh();
        h.assertTrue(head.lamps().equals("----G") && route.route().equals("←"),
            "The first route illuminates with the head");
        level.setBlockAndUpdate(pos.below().east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        route.refresh();
        h.assertTrue(route.route().equals("14"), "A separate route feed selects the last label");
        level.removeBlock(pos.south(), false);
        head.refresh();
        route.refresh();
        h.assertTrue(route.route().isEmpty(), "Route indication must extinguish even if its selector remains high");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void waysideRoutePatterns(GameTestHelper h) {
        h.assertTrue(Kind.DEPARTURE.routeMask("←") == 11 && Kind.DEPARTURE.routeMask("↑") == 10
            && Kind.DEPARTURE.routeMask("→") == 14, "T face adds one wing to the two fixed centre lamps");
        h.assertTrue(Kind.HOME.routeMask("左") == 295 && Kind.HOME.routeMask("直") == 146
            && Kind.HOME.routeMask("右") == 79, "Home indication turns from the opposite stem");
        for (var variant : new Kind[]{Kind.DEPARTURE, Kind.HOME}) {
            h.assertTrue(variant.routeMask("") == 0 && variant.routeMask("?") == 0
                && variant.routeMask("1") == variant.routeMask("L")
                && variant.routeMask("2") == variant.routeMask("C")
                && variant.routeMask("3") == variant.routeMask("R"), "Dark on stop or unsupported labels");
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void waysideRouteVariants(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(3, 2, 3));
        level.setBlockAndUpdate(pos.above(), Wayside.SHUNT.get().defaultBlockState());
        for (var block : new Module[]{Wayside.DEPARTURE.get(), Wayside.HOME.get(), Wayside.MATRIX.get(),
                Wayside.YARD.get(), Wayside.ROUTE.get()}) {
            level.setBlockAndUpdate(pos, block.defaultBlockState());
            var panel = (SignalPanel) level.getBlockEntity(pos);
            var kind = panel.kind();
            String label = switch (kind) {
                case HOME, DEPARTURE -> "←|↑|→";
                case YARD -> "33LK:1|2|7";
                default -> "Y2|14";
            };
            panel.setLabel(label);
            level.setBlockAndUpdate(pos.above().south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            panel.refresh();
            h.assertTrue(panel.route().equals(kind == Kind.YARD ? "1" : label.substring(0, label.indexOf('|'))),
                "First route selected on clear");
            level.setBlockAndUpdate(pos.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            panel.refresh();
            h.assertTrue(panel.route().equals(label.substring(label.lastIndexOf('|') + 1)),
                "Final selection is clamped to the available routes");
            level.removeBlock(pos.above().south(), false);
            panel.refresh();
            h.assertTrue(panel.route().isEmpty() && panel.identifier().equals(kind == Kind.YARD ? "33LK" : ""),
                "White yard marking remains visible when the lamp bank goes dark");
            h.assertTrue(panel.saveWithoutMetadata(level.registryAccess()).getString("Label").equals(label),
                "Route choices and the painted identifier share a persistent name tag");
            level.removeBlock(pos.east(), false);
            level.removeBlock(pos, false);
        }
        h.succeed();
    }
}
