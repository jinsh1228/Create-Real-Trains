package net.createrealtrain.platform;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.Create;
import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Stock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class ShinkansenGateGameTests {
    @GameTest(template = "rail_yard", batch = "tokaido_platform", timeoutTicks = 780)
    public static void tokaido(GameTestHelper h) { exercise(h, true); }

    @GameTest(template = "rail_yard", batch = "tohoku_platform", timeoutTicks = 360)
    public static void tohoku(GameTestHelper h) { exercise(h, false); }

    private static void exercise(GameTestHelper h, boolean j) {
        var level = h.getLevel();
        var track = h.absolutePos(new BlockPos(5, 3, 27));
        for (int i = -23; i <= 23; i++) {
            var p = track.south(i);
            level.setBlockAndUpdate(p.below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(p, AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
        }
        var driver = h.makeMockPlayer(GameType.SURVIVAL);
        var kit = (j ? ShinkansenGates.N700S_ITEM : ShinkansenGates.E5_ITEM).get();
        var other = (j ? ShinkansenGates.E5_ITEM : ShinkansenGates.N700S_ITEM).get();
        class Trial {
            Train train;
            CarriageContraptionEntity car;
            Direction side;
            BlockPos a, b, wrong, power;
            ShinkansenGate gate, second;
            Villager passenger;

            ItemStack use(ItemStack stack, BlockPos floor) {
                driver.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(floor).add(0, 1, 0), Direction.UP, floor, false);
                stack.useOn(new UseOnContext(driver, InteractionHand.MAIN_HAND, hit));
                return stack;
            }

            void dispatch() {
                driver.setPos(track.getX() + 4, track.getY() + 1, track.getZ());
                driver.setYRot(180);
                var cab = (j ? E235Stock.N700S_CAB : E235Stock.E5_CAB).get();
                h.assertTrue(use(new ItemStack(cab), track).isEmpty(), "Cab dispatch");
                train = Create.RAILWAYS.trains.values().stream().filter(t -> driver.getUUID().equals(t.owner))
                    .findFirst().orElseThrow();
            }

            BlockPos at(int id, Direction out) {
                var point = PlatformDoors.carPoint(car, 0, 2, E235Layout.passengerDoorZ(car.getContraption(), id));
                return BlockPos.containing(point.add(0, .5, 0)).relative(out, 3);
            }

            boolean door(int id) { return E235Layout.doorOpen(car.getContraption(), id); }

            void wrench(boolean dismantle) {
                // Use the outer upper cell to exercise controller lookup from a satellite.
                var cell = a.relative(gate.along(), 2).above();
                var state = level.getBlockState(cell);
                var tool = AllItems.WRENCH.asStack();
                driver.setItemInHand(InteractionHand.MAIN_HAND, tool);
                driver.setShiftKeyDown(dismantle);
                var hit = new BlockHitResult(Vec3.atCenterOf(cell), side, cell, false);
                var result = ((ShinkansenGateBlock) state.getBlock()).useItemOn(tool, state, level, cell, driver,
                    InteractionHand.MAIN_HAND, hit);
                driver.setShiftKeyDown(false);
                h.assertTrue(result.consumesAction(), "Wrench action must not fall through to a passenger door");
            }

            void styles() {
                h.assertTrue(gate.style() == 0, "Default centre-opening gate");
                if (!j) {
                    gate.setStyle(2);
                    h.assertTrue(gate.style() == 0, "E5 keeps its own style");
                    return;
                }
                for (int i = 1; i <= 3; i++) {
                    wrench(false);
                    h.assertTrue(gate.style() == i % 3 && second.style() == 0 && !door(4)
                        && gate.carNumber() == 1 && gate.facing() == side.getOpposite(),
                        "Each appearance is independent of door commands and placement");
                }
                gate.setStyle(1);
                second.setStyle(2);
                h.assertTrue(gate.style() == 1 && second.style() == 2, "Separate styles for adjacent doors");
                var copy = new ShinkansenGate(a, gate.getBlockState());
                var tag = gate.saveWithFullMetadata(level.registryAccess());
                copy.loadWithComponents(tag, level.registryAccess());
                h.assertTrue(copy.style() == 1 && copy.carNumber() == 1 && copy.facing() == gate.facing(),
                    "Gate style and car number survive save and reload");
                tag.remove("Style");
                copy.loadWithComponents(tag, level.registryAccess());
                h.assertTrue(copy.style() == 0, "Legacy gate NBT uses the default appearance");
            }

            void halfway(BlockPos pos, ShinkansenGate unit, boolean split) {
                double fraction = unit.position(level.getGameTime());
                h.assertTrue(fraction > .48 && fraction < .62, "Expected a partially open barrier");
                h.assertTrue(level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() == split,
                    "Only opposing leaves clear the middle cell at half travel");
                unit.setStyle(0);
                h.assertTrue(unit.style() == (split ? 2 : 1), "Opening gates retain their style");
            }

            void place() {
                car = train.carriages.getFirst().anyAvailableEntity();
                var mid = PlatformDoors.carPoint(car, 0, 2, 0);
                var right = PlatformDoors.carPoint(car, 1, 2, 0).subtract(mid);
                side = Direction.getNearest(right.x, 0, right.z);
                var deck = BlockPos.containing(mid.add(0, .5, 0)).relative(side, 3);
                for (int n = -17; n <= 17; n++) {
                    var p = deck.relative(side.getClockWise(), n).below();
                    level.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(p.relative(side, -6), Blocks.STONE.defaultBlockState());
                }
                a = at(4, side);
                b = at(5, side);
                wrong = at(0, side.getOpposite());
                driver.setShiftKeyDown(true);
                var pair = new ItemStack(kit, 2);
                level.setBlockAndUpdate(b.above(), Blocks.GLASS.defaultBlockState());
                h.assertTrue(use(pair, deck.below()).getCount() == 2 && level.isEmptyBlock(a), "Atomic preflight");
                level.removeBlock(b.above(), false);
                h.assertTrue(use(pair, deck.below()).isEmpty(), "One kit per passenger opening");
                driver.setShiftKeyDown(false);
                gate = (ShinkansenGate) level.getBlockEntity(a);
                second = (ShinkansenGate) level.getBlockEntity(b);
                h.assertTrue(gate != null && second != null && gate.j() == j && gate.carNumber() == 1
                    && gate.facing() == side.getOpposite(), "Car number and orientation");
                styles();
                h.assertTrue(use(new ItemStack(other), wrong.below()).isEmpty(), "Single gate placement");
                StationPassengerDoors.apply(car, DoorControl.valueOf(side.getOpposite().name()));
                h.assertTrue(!door(0) && door(1) && !door(4), "Incompatible gate blocks only its own opening");
                StationPassengerDoors.apply(car, DoorControl.NONE);
                power = a.relative(side);
                level.setBlockAndUpdate(power, Blocks.REDSTONE_BLOCK.defaultBlockState());
            }

            void open() {
                h.assertTrue(door(4) && !door(5) && gate.open() && !second.open()
                    && gate.position(level.getGameTime()) == 1, "Signal controls one matching door");
                h.assertTrue(level.getBlockState(a).getCollisionShape(level, a).isEmpty(), "Gate clears the passage");
                var copy = new ShinkansenGate(a, gate.getBlockState());
                copy.loadWithComponents(gate.saveWithFullMetadata(level.registryAccess()), level.registryAccess());
                h.assertTrue(copy.open() && copy.carNumber() == 1 && copy.position(level.getGameTime()) == 1
                    && copy.style() == (j ? 1 : 0), "Open state, style and car number survive NBT");
                if (j) {
                    wrench(false);
                    h.assertTrue(gate.style() == 1 && door(4), "A fully open barrier rejects restyling");
                }
                StationPassengerDoors.apply(car, DoorControl.valueOf(side.name()));
                h.assertTrue(door(4) && door(5), "Station command finds both doors");
            }

            void close() {
                h.assertTrue(second.open() && second.position(level.getGameTime()) == 1, "Second gate fully open");
                passenger = EntityType.VILLAGER.create(level);
                passenger.setNoAi(true);
                passenger.setNoGravity(true);
                passenger.setPos(second.center().add(0, .05, 0));
                level.addFreshEntity(passenger);
                level.removeBlock(power, false);
                second.button(driver);
            }

            void timing() {
                h.assertTrue(!door(4) && !door(5) && gate.open() == !j, "Line-specific closing sequence");
                if (j) {
                    wrench(false);
                    h.assertTrue(gate.style() == 1 && !door(4), "Closing motion must finish before a style change");
                }
            }

            void obstruction() {
                var now = level.getGameTime();
                h.assertTrue(!gate.open() && second.blocked() && second.detected(), "Independent obstruction sensing");
                h.assertTrue(PlatformDoors.link(train, now) == PlatformDoors.Link.OPEN
                    && E235Interaction.interlocked(train, now), "Obstruction prevents departure");
                passenger.discard();
            }

            void finish() {
                var now = level.getGameTime();
                h.assertTrue(!second.blocked() && gate.position(now) == 0 && second.position(now) == 0
                    && PlatformDoors.link(train, now) == PlatformDoors.Link.CLOSED, "Retry closes after clearance");
                var cell = a.relative(gate.along(), 2).above();
                var state = level.getBlockState(cell);
                if (j) {
                    wrench(false);
                    h.assertTrue(gate.style() == 2, "A fully closed gate allows a new style");
                    wrench(true);
                } else state.getBlock().playerWillDestroy(level, cell, state, driver);
                h.assertTrue(level.isEmptyBlock(a) && level.isEmptyBlock(cell) && level.getBlockEntity(b) == second
                    && driver.getInventory().countItem(kit) == 1, "Only the removed opening returns one kit");
                level.removeBlock(b, false);
                level.removeBlock(wrong, false);
                Create.RAILWAYS.removeTrain(train.id);
                car.discard();
                h.succeed();
            }
        }
        var trial = new Trial();
        h.runAtTickTime(30, trial::dispatch);
        h.runAtTickTime(48, trial::place);
        int open = j ? 48 + ShinkansenGate.J_OPEN_TICKS + 12 : 106;
        int close = open + (j ? ShinkansenGate.J_OPEN_TICKS + 10 : 55);
        if (j) {
            int mid = ShinkansenGate.J_OPEN_TICKS / 2 + 5;
            h.runAtTickTime(48 + mid, () -> trial.halfway(trial.a, trial.gate, false));
            h.runAtTickTime(open + mid, () -> trial.halfway(trial.b, trial.second, true));
        }
        h.runAtTickTime(open, trial::open);
        h.runAtTickTime(close, trial::close);
        h.runAtTickTime(close + 8, trial::timing);
        h.runAtTickTime(close + 66, trial::obstruction);
        h.runAtTickTime(close + (j ? 100 + ShinkansenGate.J_CLOSE_TICKS : 152), trial::finish);
    }
}
