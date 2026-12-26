package net.createtraincontrol.power;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.displayboard.BoardStructure;
import net.createtraincontrol.registry.CTBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StationCableGameTests {
    private static void click(Player player, BlockPos pos, boolean sneak) {
        player.setShiftKeyDown(sneak);
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        var context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        player.getMainHandItem().onItemUseFirst(context);
        player.setShiftKeyDown(false);
    }

    @GameTest(template = "test_empty")
    public static void stationCableRoutesToSelectedTerminals(GameTestHelper h) {
        var level = h.getLevel();
        var grid = RailPower.grid(level);
        var root = h.absolutePos(new BlockPos(4, 2, 4));
        var top = root.above(2);
        var relay = root.west(2);
        var lcd = root.north(2);
        var plain = lcd.above();
        var computer = root.south(2);
        level.setBlockAndUpdate(root, RailBlocks.SUBSTATION.get().defaultBlockState());
        level.setBlockAndUpdate(top, RailBlocks.SUBSTATION_PART.get().defaultBlockState().setValue(SubstationPart.PART, 22));
        level.setBlockAndUpdate(relay, RailBlocks.RELAY.get().defaultBlockState());
        level.setBlockAndUpdate(lcd, CTBlocks.POWER_BOARD.get().defaultBlockState());
        level.setBlockAndUpdate(plain, CTBlocks.DISPLAY_BOARD.get().defaultBlockState());
        BoardStructure.rebuild(level, lcd);
        level.setBlockAndUpdate(computer, CTBlocks.MICROCOMPUTER.get().defaultBlockState());
        h.assertTrue(StationCableItem.isTerminal(level, lcd) && StationCableItem.isTerminal(level, computer)
            && !StationCableItem.isTerminal(level, plain) && !StationCableItem.isTerminal(level, relay),
            "Only station power panels and computer inputs accept the cable");

        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var reel = new ItemStack(RailBlocks.STATION_CABLE.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, reel);
        click(player, top, false);
        h.assertTrue(reel.getItem().isFoil(reel) && !RailBlocks.STATION_CABLE.get().isFoil(new ItemStack(RailBlocks.STATION_CABLE.get())),
            "Clicking a transformer part arms only that reel");
        click(player, plain, false);
        h.assertTrue(reel.getItem().isFoil(reel) && !grid.cables.containsKey(plain), "Plain glass never acquires a lead");
        click(player, lcd, false);
        h.assertTrue(root.equals(grid.cables.get(lcd)) && !reel.getItem().isFoil(reel) && reel.getCount() == 1,
            "Use the root, leave the transformer mode alone, and keep the reel");
        click(player, relay, false);
        click(player, computer, false);
        h.assertTrue(relay.equals(grid.cables.get(computer)), "A relay can supply the second device");
        var registry = level.registryAccess();
        var copy = LineGrid.load(grid.save(new CompoundTag(), registry), registry);
        h.assertTrue(root.equals(copy.cables.get(lcd)) && relay.equals(copy.cables.get(computer)),
            "Wiring survives a save and reload with each source intact");

        RailPower.publish(level, root, 1500, false, 10);
        h.assertTrue(RailPower.stationSupply(level, lcd, 20), "The selected station supplies the LCD");
        var backup = root.east(2);
        RailPower.publish(level, backup, 1500, false, 10);
        RailPower.publish(level, root, 1500, false, 0);
        h.assertTrue(!RailPower.stationSupply(level, lcd, 20), "A failed explicit source cannot silently switch feeds");
        click(player, lcd, true);
        h.assertTrue(!grid.cables.containsKey(lcd) && relay.equals(grid.cables.get(computer)), "Disconnect one load only");
        h.assertTrue(RailPower.stationSupply(level, lcd, 20), "Removing the cable restores automatic selection");
        RailPower.remove(level, backup);
        click(player, computer, true);
        click(player, root, false);
        click(player, root, true);
        h.assertTrue(!reel.getItem().isFoil(reel) && !grid.cables.containsKey(computer)
            && ((RailBlocks.PlantEntity) level.getBlockEntity(root)).nominal() == 1500,
            "Cancel selection without switching voltage or consuming cable");
        level.removeBlock(root, false);
        level.removeBlock(relay, false);
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void stationCableRangeIsThreeDimensional(GameTestHelper h) {
        var start = new BlockPos(6, -46, 22);
        h.assertTrue(StationCableItem.inRange(start, start.west(48))
                && StationCableItem.inRange(start, start.above(48))
                && !StationCableItem.inRange(start, start.west(48).above())
                && !StationCableItem.inRange(start, start.south(49)),
            "Include 48 blocks exactly without admitting diagonal extensions");
        h.succeed();
    }
}
