package net.createrealtrain;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import com.simibubi.create.content.decoration.slidingDoor.DoorControl;
import net.createmod.catnip.data.Couple;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.UUID;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.power.SlabTrack;
import net.createtraincontrol.power.TrackWiring;
import net.createtraincontrol.train.MasconInputPacket;
import net.createtraincontrol.train.TrainAssembly;
import net.createtraincontrol.train.TrainBraking;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainPerformance;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.MenuProvider;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.slf4j.LoggerFactory;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class E5GameTests {
    private static final int MASS = 453_500;
    private static final int WATTS = 9_600_000;

    @GameTest(template = "test_empty")
    public static void e5LegacyDoorsSurviveBothLoads(GameTestHelper h) {
        for (int n : new int[]{1,2,10}) {
            var layout = E235Layout.e5(n);
            int shift = n == 10 ? -E5.BOGEY_SPACING : 0;
            var fixture = new CarriageContraption(n == 10 ? Direction.NORTH : Direction.SOUTH);
            fixture.anchor = BlockPos.ZERO;
            var origin = E5.ORIGIN.offset(0,0,shift);
            var tag = new CompoundTag();
            tag.putInt(E5.CAR, n);
            tag.putBoolean("MotorCoach", E5.motor(n));
            fixture.bounds = new AABB(origin);
            fixture.getBlocks().put(origin,new StructureBlockInfo(origin,E235Stock.BODY.get().defaultBlockState(),tag));
            layout.previousDeckProfiles.forEach((key,profile) -> {
                if (profile < 0) return;
                var pos = key.offset(0,0,shift);
                var state = E235Stock.CELL.get().defaultBlockState().setValue(E235CellBlock.PROFILE,profile);
                fixture.getBlocks().put(pos,new StructureBlockInfo(pos,state,null));
                fixture.bounds = fixture.bounds.minmax(new AABB(pos));
            });
            var world = h.getLevel();
            Contraption read = fixture;
            for (int pass = 0; pass < 2; pass++) {
                read = Contraption.fromNBT(world,read.writeNBT(world.registryAccess(),false),false);
                h.assertTrue(E5.number(read)==n, "Preserve car marker on car " + n);
                for (var key : layout.previousDeckProfiles.keySet()) {
                    var cell = layout.cells.get(key);
                    var block = read.getBlocks().get(key.offset(0,0,shift));
                    h.assertTrue(cell == null ? block == null : block != null
                            && block.state().getValue(E235CellBlock.PROFILE) == cell.palette,
                            "Upgraded E5 deck " + n + " at " + key + " after read " + pass);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void e5InteriorDoorsAndExteriorSeparation(GameTestHelper h) {
        for (int n = 1; n <= 10; n++) {
            var plan = E235Layout.e5(n);
            for (int id : new int[]{13, 14}) {
                double x = E5InteriorLayout.aisle(n), z = E5InteriorLayout.divider(n, id);
                h.assertTrue(!plan.doorCells.get(id).isEmpty() && E5AutomaticDoors.senses(n,id,x,2,z-2)
                        && E5AutomaticDoors.senses(n,id,x,2,z+2)
                        && !E5AutomaticDoors.senses(n,id,x+2.7,2,z)
                        && !E5AutomaticDoors.senses(n,id,x,6,z), "Saloon approach on car " + n);
            }
            h.assertTrue(E5AutomaticDoors.automatic(n,10) == E5.motor(n)
                    && E5AutomaticDoors.automatic(n,11) && !E5AutomaticDoors.automatic(n,12)
                    && !E5AutomaticDoors.automatic(n,8) && !E5AutomaticDoors.automatic(n,9),
                    "Sensors exclude crew access and the nose hatch on " + n);
        }
        h.assertTrue(E235DoorCycle.e5Position(false, 1, 25) == 1
                && E235DoorCycle.e5Position(false, 1, 31) < 1, "PA finishes before the leaf starts closing");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void e5TractionCurveSurvivesReload(GameTestHelper h) {
        var curve = TrainPerformance.assemble(MASS, WATTS, 10);
        var saved = curve.save();
        var restored = TrainPerformance.load(saved);
        h.assertTrue(saved.getInt("ShinkansenCars") == 10 && restored.save().equals(saved),
                "Restore the same E5 resistance parameters and speed tables");
        h.assertTrue(Math.abs(restored.nominalSpeed() * 72 - 320) < .001
                && Math.abs(restored.accelerationAt(WATTS, 0) * 1440 - 1.7) < .001,
                "The ten-car set starts at 1.7 km/h/s and is limited to 320 km/h");
        double at300 = 300 / 72d;
        double demand = 9.80665 * ((1.6 + .035 * 300) * 453.5 + (.0197 + .00241 * 10) * 300 * 300) * 300 / 3.6;
        h.assertTrue(Math.abs(restored.requestedWatts(WATTS, at300, at300) - demand) < .1
                && restored.accelerationAt(demand * .99, at300) == 0
                && restored.accelerationAt(WATTS, at300) > 0, "Level track holding power at 300 km/h");
        double weak = restored.shinkansenDrag(WATTS / 5, at300);
        h.assertTrue(weak * 1440 > .5 && weak * 1440 < .6
                && restored.shinkansenDrag(WATTS / 5, -at300) == weak
                && restored.shinkansenDrag(0, at300) > weak && restored.shinkansenDrag(WATTS, at300) == 0
                && restored.shinkansenDrag(0, 0) == 0, "E5 loses speed below holding power in either direction");
        var opening = new E235DoorCycle.Stroke(true, 0, 0);
        h.assertTrue(opening.lit(41, false, true) && !opening.lit(51, false, true)
                && opening.lit(51, false) && opening.position(0, 46, false, true) == 1,
                "The interior E5 lamp stops pulsing at full opening, independently of E235 timing");
        // Simulation only. Time and distance are integrated from the saved tables at 20 Hz.
        int ticks = 0;
        double speed = 0, distance = 0;
        for (int milestone : new int[]{100, 200, 300, 320}) {
            while (speed * 72 < milestone - .001 && ticks < 14_000) {
                double acceleration = restored.accelerationAt(WATTS, speed);
                h.assertTrue(acceleration > 0 && acceleration <= E5.START + 1e-9
                        && acceleration == curve.accelerationAt(WATTS, speed), "Positive, repeatable acceleration");
                speed = Math.min(restored.nominalSpeed(), speed + acceleration);
                distance += speed;
                ++ticks;
            }
            h.assertTrue(ticks < 14_000, "E5 reaches " + milestone + " km/h");
            if (milestone == 300) {
                h.assertTrue(ticks > 6700 && ticks < 7800 && distance > 19_000 && distance < 23_500,
                        "Numerical 0-300 result is consistent with the level-track model");
            }
            LoggerFactory.getLogger(E5GameTests.class).info("E5 NUMERICAL 0-{} km/h: {} ticks, {} s, {} m",
                    milestone, ticks, ticks / 20d, distance);
        }
        h.assertTrue(ticks > 10_000 && ticks < 12_000 && distance > 34_000 && distance < 42_000,
                "Numerical 0-320 result is consistent with the level-track model");
        var classic = TrainPerformance.assemble(300_000, 4_000_000);
        var old = classic.save();
        h.assertTrue(!old.contains("ShinkansenCars") && classic.shinkansenDrag(0, at300) == 0 && TrainPerformance.load(old).save().equals(old)
                && old.equals(TrainPerformance.assemble(300_000, 4_000_000, 0).save()),
                "Existing non-E5 trains keep their original tables");
        h.succeed();
    }

    @GameTest(template = "formation_yard", batch = "e5_shinkansen", timeoutTicks = 2050 + E5Coupling.OPEN_TICKS + E5Coupling.CLOSE_TICKS)
    public static void e5FormationDoorsContactAndBraking(GameTestHelper h) {
        var yard = new Yard(h);
        yard.build();
        h.runAtTickTime(30, yard::place);
        for (int number = 2; number <= 10; number++) {
            int car = number;
            h.runAtTickTime(45 + (car - 2) * 12, () -> yard.append(car));
        }
        h.runAtTickTime(164, yard::inspect);
        int opening = E5Coupling.OPEN_TICKS;
        h.runAtTickTime(164 + opening - 10, yard::opening);
        h.runAtTickTime(188 + opening, yard::join);
        for (int n = 12; n <= 20; n++) {
            int car = n;
            h.runAtTickTime(200 + opening + (n - 12) * 12, () -> yard.append(car));
        }
        h.runAtTickTime(318 + opening, yard::pair);
        h.runAtTickTime(340 + opening, yard::release);
        int delay = opening + E5Coupling.CLOSE_TICKS;
        h.runAtTickTime(340 + delay - 10, yard::closing);
        h.runAtTickTime(362 + delay, yard::connect);
        h.runAtTickTime(374 + delay, yard::loseContact);
        h.runAtTickTime(388 + delay, yard::restoreContact);
        h.runAtTickTime(460 + delay, yard::closeDoors);
        h.runAtTickTime(546 + delay, yard::board);
        h.runAtTickTime(552 + delay, yard::keyOpen);
        h.runAtTickTime(620 + delay, yard::keyClose);
        h.runAtTickTime(699 + delay, yard::keyCheck);
        for (int tick = 423; tick <= 749; tick++) {
            int sample = tick;
            h.runAtTickTime(tick + 277 + delay, () -> yard.drive(sample));
        }
        h.runAtTickTime(1027 + delay, yard::schedule);
    }

    @GameTest(template = "formation_yard", batch = "e5_baggage", timeoutTicks = 160)
    public static void e5BaggageStaysWithTheRecoveredCar(GameTestHelper h) {
        var yard = new Yard(h);
        var first = yard.first;
        var level = h.getLevel();
        for (int z = first.north(24).getZ() >> 4; z <= (first.south(54).getZ() >> 4); ++z) {
            var chunk = new ChunkPos(first.getX() >> 4, z);
            if (!level.getForcedChunks().contains(chunk.toLong()) && level.setChunkForced(chunk.x, chunk.z, true))
                yard.forced.add(chunk);
        }
        for (int i = -24; i <= 54; ++i) {
            var rail = first.south(i);
            h.assertTrue(level.isEmptyBlock(rail) && level.isEmptyBlock(rail.below()), "Clear short baggage test track");
            level.setBlockAndUpdate(rail.below(), Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(rail, SlabTrack.BLOCK.get().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
        }
        h.runAtTickTime(30, yard::placeCreativeCab);
        h.runAtTickTime(45, yard::placeLegacyBaggage);
        h.runAtTickTime(60, yard::packBaggage);
        h.runAtTickTime(72, yard::replaceBaggage);
        h.runAtTickTime(88, yard::readBaggage);
    }

    private static final class Yard {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos first, from, to, split, plant;
        final List<ChunkPos> forced = new ArrayList<>();
        final Driver driver;
        Train train;
        CarriageContraptionEntity cab;
        BlockPos desk;
        double initialZ, maxKmh, maxRegenShare;
        boolean regenerated, navigated;
        GlobalStation destination;
        int journeyTicks, dwellTicks;
        double autoZ, peakAutoKmh, approachMark = 16;
        Vec3 stopTarget;

        Yard(GameTestHelper helper) {
            h = helper;
            level = h.getLevel();
            // Keep the extra track clear of the ground-level formation and station test yards.
            first = h.absolutePos(new BlockPos(5, 72, 22));
            from = first.north(116);
            split = first.south(272);
            to = first.south(642);
            plant = first.east(6);
            driver = new Driver(level);
            driver.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }

        void build() {
            for (int z = (from.getZ() - 2) >> 4; z <= (to.getZ() + 2) >> 4; z++) {
                var chunk = new ChunkPos(first.getX() >> 4, z);
                if (!level.getForcedChunks().contains(chunk.toLong()) && level.setChunkForced(chunk.x, chunk.z, true)) {
                    forced.add(chunk);
                }
            }
            for (int i = -118; i <= 644; ++i) {
                var rail = first.south(i);
                h.assertTrue(level.isEmptyBlock(rail) && level.isEmptyBlock(rail.below()), "E5 test track obstructed at " + rail + " by " + level.getBlockState(rail) + " / " + level.getBlockState(rail.below()));
                level.setBlockAndUpdate(rail.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                // Assemble the entire set on concrete slabs and cross into Create track on approach.
                var track = i < -56 ? AllBlocks.TRACK.get() : SlabTrack.BLOCK.get();
                level.setBlockAndUpdate(rail, track.defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
            }
            level.setBlockAndUpdate(plant, RailBlocks.SUBSTATION.get().defaultBlockState());
            var hit = new BlockHitResult(Vec3.atCenterOf(plant), Direction.UP, plant, false);
            driver.setShiftKeyDown(true);
            for (int i = 0; i < 3; i++) level.getBlockState(plant).useWithoutItem(level, driver, hit);
            driver.setShiftKeyDown(false);
            for (int i = 0; i < 10; i++) charge();
        }

        void charge() {
            var port = level.getCapability(Capabilities.EnergyStorage.BLOCK, plant, Direction.WEST);
            h.assertTrue(port != null, "Substation FE input");
            port.receiveEnergy(50_000, false);
        }

        void place() {
            h.assertTrue(TrackWiring.connect(level, from, split, driver, 40) > 0
                    && TrackWiring.connect(level, split, to, driver, 40) > 0
                    && RailPower.connectFeeder(level, plant, first), "Conventional wire for negative test");
            placeCab();
        }

        void placeCab() {
            driver.setPos(Vec3.atCenterOf(first.east(4)));
            driver.setYRot(180);
            var kit = new ItemStack(E5.item(1));
            driver.setItemInHand(InteractionHand.MAIN_HAND, kit);
            kit.useOn(new UseOnContext(driver, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(first), Direction.UP, first, false)));
            train = Create.RAILWAYS.trains.values().stream()
                    .filter(t -> driver.getUUID().equals(t.owner) && E5.is(t)).findFirst().orElseThrow();
            h.assertTrue(kit.isEmpty() && train.carriages.size() == 1, "Survival placement consumes the E523 cab");
        }

        private static ItemStack luggage() {
            var parcel = new ItemStack(Items.BOOK, 7);
            parcel.set(DataComponents.CUSTOM_NAME, Component.literal("E5 car 2, shelf 9"));
            return parcel;
        }

        static final int DECK = 54;
        static final int CAPACITY = 2 * DECK;

        private static ItemStack baggageAt(int slot) {
            return switch (slot) {
                case 0 -> new ItemStack(Items.BREAD, 2);
                case 8 -> luggage();
                case 53 -> new ItemStack(Items.GOLD_INGOT, 13);
                case 54 -> new ItemStack(Items.EMERALD, 11);
                case 107 -> new ItemStack(Items.AMETHYST_SHARD, 17);
                default -> new ItemStack(slot < DECK ? Items.PAPER : Items.FEATHER, 1 + slot % DECK);
            };
        }

        void placeCreativeCab() {
            var original = NonNullList.withSize(9, ItemStack.EMPTY);
            original.set(8, new ItemStack(Items.APPLE, 3));
            var kit = new ItemStack(E5.item(1));
            kit.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(original));
            driver.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            driver.setPos(Vec3.atCenterOf(first.east(4)));
            driver.setYRot(180);
            driver.setItemInHand(InteractionHand.MAIN_HAND, kit);
            h.assertTrue(driver.getAbilities().instabuild && level.getBlockState(first).is(SlabTrack.BLOCK.get()),
                    "Creative cab placement uses the live slab track");
            // Creative useItemOn restores the old ItemStack count. Inspect the actual hand after it returns.
            var result = driver.gameMode.useItemOn(driver, level, driver.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(first), Direction.UP, first, false));
            h.assertTrue(result.consumesAction() && driver.getMainHandItem().isEmpty()
                    && driver.getInventory().countItem(E5.item(1)) == 0,
                    "Creative placement cannot leave a duplicate baggage-loaded E523 in the player's hand");
            train = Create.RAILWAYS.trains.values().stream()
                    .filter(t -> driver.getUUID().equals(t.owner) && E5.is(t)).findFirst().orElseThrow();
            var saved = ContainerHelper.saveAllItems(new CompoundTag(), original, false, level.registryAccess());
            h.assertTrue(train.carriages.size() == 1 && saved.equals(train.carriages.getFirst().leadingBogey()
                    .bogeyData.getCompound("CRTE5Baggage")), "The E523 retains its 0.2.9 baggage NBT and original slot");
            driver.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }

        void placeLegacyBaggage() {
            var original = NonNullList.withSize(9, ItemStack.EMPTY);
            var kit = new ItemStack(E5.item(2));
            original.set(0, baggageAt(0));
            original.set(8, baggageAt(8));
            kit.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(original));
            E235Formation.couple(entity(1), driver, kit);
            h.assertTrue(kit.isEmpty() && train.carriages.size() == 2, "Attach a coach carrying a 0.2.9 shelf");
        }

        private ChestMenu openShelf(CarriageContraptionEntity car, double height) {
            var body = car.getContraption();
            var z = E5InteriorLayout.baggageZ(2);
            driver.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            driver.setPos(car.toGlobalVector(E235Layout.point(body, .45, 2.015, z), 1));
            var target = car.toGlobalVector(E235Layout.point(body, 1.03, height, z), 1);
            var look = target.subtract(driver.getEyePosition());
            driver.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            driver.setXRot((float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance())));
            var hit = E235RailGameTests.firstSurface(car, driver);
            h.assertTrue(hit != null && car.handlePlayerInteraction(driver, hit.getBlockPos(),
                    hit.getDirection(), InteractionHand.MAIN_HAND),
                    "Aisle ray to shelf height " + height + " missed the interaction surface: " + hit);
            h.assertTrue(driver.containerMenu instanceof ChestMenu chest && chest.getRowCount() == 6
                    && chest.slots.size() == DECK + 36 && chest.stillValid(driver),
                    "Each shelf opens a double chest with 54 slots and the player's inventory");
            return (ChestMenu) driver.containerMenu;
        }

        private void shiftBothWays(ChestMenu menu, int index, int slot) {
            var expected = baggageAt(slot);
            var rack = E5Baggage.inventory(entity(2));
            menu.clicked(index, 0, ClickType.QUICK_MOVE, driver);
            h.assertTrue(rack.getItem(slot).isEmpty() && driver.getInventory().countItem(expected.getItem()) == expected.getCount(),
                    "Shift-click moves the stack from shelf slot " + slot + " into the player inventory once");
            int playerSlot = DECK;
            while (playerSlot < menu.slots.size() && !ItemStack.matches(menu.getSlot(playerSlot).getItem(), expected))
                ++playerSlot;
            h.assertTrue(playerSlot < menu.slots.size(), "The transferred item is in the player's menu slots");
            menu.clicked(playerSlot, 0, ClickType.QUICK_MOVE, driver);
            h.assertTrue(ItemStack.matches(rack.getItem(slot), expected)
                    && driver.getInventory().countItem(expected.getItem()) == 0,
                    "Shift-click returns the stack to the active shelf only, slot " + slot);
        }

        private void checkSlots(List<ItemStack> slots, boolean front, boolean full) {
            h.assertTrue(slots.size() == CAPACITY, "Two independent 54-slot shelves per car");
            for (int i = 0; i < CAPACITY; ++i) {
                var expected = ItemStack.EMPTY;
                if (front) {
                    if (i == 8) expected = new ItemStack(Items.APPLE, 3);
                } else if (full || (i != 8 && i != 107)) {
                    expected = baggageAt(i);
                }
                h.assertTrue(ItemStack.matches(slots.get(i), expected),
                        "Incorrect contents in car " + (front ? 1 : 2) + " slot " + i);
            }
        }

        void packBaggage() {
            var car = entity(2);
            var front = E5Baggage.inventory(entity(1));
            var rack = E5Baggage.inventory(car);
            checkSlots(front.getItems(), true, false);
            h.assertTrue(rack.getContainerSize() == CAPACITY && ItemStack.matches(rack.getItem(0), baggageAt(0))
                    && ItemStack.matches(rack.getItem(8), luggage())
                    && rack.getItems().subList(1, 8).stream().allMatch(ItemStack::isEmpty)
                    && rack.getItems().stream().skip(9).allMatch(ItemStack::isEmpty),
                    "Legacy item contents retain their original indices and the extra slots begin empty");
            // The name plate is just below the separating bar, so it must still reach the original ninth slot.
            var lower = openShelf(car, 3.114);
            h.assertTrue(ItemStack.matches(lower.getSlot(8).getItem(), luggage()), "The label opens the lower bank");
            for (int i = 1; i < DECK; ++i) if (i != 8) lower.getSlot(i).set(baggageAt(i));
            h.assertTrue(ItemStack.matches(rack.getItem(53), baggageAt(53)) && rack.getItem(54).isEmpty(),
                    "The lower shelf ends at slot 53");
            shiftBothWays(lower, 53, 53);
            driver.closeContainer();
            var upper = openShelf(car, 3.86);
            h.assertTrue(upper.getSlot(0).getItem().isEmpty() && upper.getSlot(8).getItem().isEmpty(),
                    "The upper shelf begins on a separate page");
            for (int i = 0; i < DECK; ++i) upper.getSlot(i).set(baggageAt(DECK + i));
            shiftBothWays(upper, 0, 54);
            shiftBothWays(upper, 53, 107);
            checkSlots(rack.getItems(), false, true);
            checkSlots(front.getItems(), true, false);
            checkSavedBaggage(true);
            h.assertTrue(E235Recovery.pack(car, driver.blockPosition(), driver) && train.carriages.size() == 1
                    && !upper.stillValid(driver) && !lower.stillValid(driver),
                    "Both page bindings become invalid immediately when the coach is removed");
            driver.closeContainer();
            var kit = driver.getInventory().items.stream().filter(s -> s.is(E5.item(2))).findFirst().orElseThrow();
            var stored = kit.get(DataComponents.CONTAINER);
            h.assertTrue(stored != null, "The recovered coach carries vanilla container data");
            var slots = NonNullList.withSize(CAPACITY, ItemStack.EMPTY);
            stored.copyInto(slots);
            checkSlots(slots, false, true);
        }

        void checkSavedBaggage(boolean full) {
            // Use the storage codec, including the dimension palette. The live train stays in the
            // railway manager while a detached copy is read against the same track networks.
            var registry = level.registryAccess();
            var dimensions = new DimensionPalette();
            var root = new CompoundTag();
            root.put("Train", train.write(dimensions, registry));
            dimensions.write(root);
            CompoundTag decoded;
            try {
                var bytes = new ByteArrayOutputStream();
                NbtIo.write(root, new DataOutputStream(bytes));
                decoded = NbtIo.read(new DataInputStream(new ByteArrayInputStream(bytes.toByteArray())));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot round-trip the E5 train's binary NBT", e);
            }
            var restored = Train.read(decoded.getCompound("Train"), registry, Create.RAILWAYS.trackNetworks,
                    DimensionPalette.read(decoded));
            h.assertTrue(restored != train && restored.id.equals(train.id) && restored.carriages.size() == 2,
                    "A new two-car train must load from Create's saved data");
            for (int i = 0; i < 2; ++i) {
                var car = restored.carriages.get(i);
                h.assertTrue(car != train.carriages.get(i) && E5.number(car) == i + 1,
                        "Saved carriage order and identity");
                var item = new ItemStack(E5.item(i + 1));
                E5Baggage.pack(car, item, registry);
                var container = item.get(DataComponents.CONTAINER);
                h.assertTrue(container != null, "Saved carriage " + (i + 1) + " still holds baggage");
                var slots = NonNullList.withSize(CAPACITY, ItemStack.EMPTY);
                container.copyInto(slots);
                checkSlots(slots, i == 0, full);
            }
        }

        void replaceBaggage() {
            driver.setPos(Vec3.atCenterOf(first.east(4)));
            driver.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
            var kit = driver.getInventory().items.stream().filter(s -> s.is(E5.item(2))).findFirst().orElseThrow();
            h.assertTrue(driver.getAbilities().instabuild, "The second placement is in creative mode");
            E235Formation.couple(entity(1), driver, kit);
            h.assertTrue(kit.isEmpty() && driver.getInventory().countItem(E5.item(2)) == 0 && train.carriages.size() == 2,
                    "Placing a loaded coach in creative mode consumes the item once");
            driver.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }

        void readBaggage() {
            var front = E5Baggage.inventory(entity(1));
            var rack = E5Baggage.inventory(entity(2));
            checkSlots(front.getItems(), true, false);
            checkSlots(rack.getItems(), false, true);
            h.assertTrue(ItemStack.matches(rack.removeItem(8, 7), luggage())
                    && ItemStack.matches(rack.removeItem(107, 17), baggageAt(107)),
                    "Items at the original ninth slot and upper last slot can both be removed");
            checkSlots(E5Baggage.inventory(entity(2)).getItems(), false, false);
            checkSavedBaggage(false);
            Create.RAILWAYS.removeTrain(train.id);
            train.carriages.forEach(c -> c.forEachPresentEntity(CarriageContraptionEntity::discard));
            for (int i = -24; i <= 54; ++i) {
                level.removeBlock(first.south(i), false);
                level.removeBlock(first.south(i).below(), false);
            }
            for (var chunk : forced) level.setChunkForced(chunk.x, chunk.z, false);
            h.succeed();
        }

        void append(int position) {
            int n = (position - 1) % 10 + 1;
            var car = train.carriages.getLast().anyAvailableEntity();
            h.assertTrue(car != null, "Tracked tail before car " + n);
            if (position == 2 || position == 9 || position == 10) {
                var wrong = new ItemStack(E5.item(n == 2 ? 9 : 2));
                E235Formation.couple(car, driver, wrong);
                h.assertTrue(!wrong.isEmpty() && train.carriages.size() == n - 1, "Reject an out-of-order car " + n);
            }
            if (position == 2) {
                var commuter = new ItemStack(E235Stock.MOTOR.get());
                E235Formation.couple(car, driver, commuter);
                h.assertTrue(!commuter.isEmpty() && train.carriages.size() == 1, "Reject a commuter motor coach");
            }
            var kit = new ItemStack(E5.item(n));
            driver.message = "";
            E235Formation.couple(car, driver, kit);
            h.assertTrue(kit.isEmpty() && train.carriages.size() == position && E5.number(train.carriages.getLast()) == n,
                    "Couple E5 car " + n + " " + driver.message);
        }

        CarriageContraptionEntity entity(int number) {
            return train.carriages.get(number - 1).anyAvailableEntity();
        }

        void inspect() {
            h.assertTrue(train.doubleEnded && train.carriageSpacing.size() == 9
                    && train.carriageSpacing.stream().allMatch(gap -> gap == 10), "Ten-car reversible train, 32 m pitch");
            for (int n = 1; n <= 10; n++) {
                var car = train.carriages.get(n - 1);
                h.assertTrue(entity(n) != null, "Car " + n + " must be loaded before inspecting its body");
                var c = entity(n).getContraption();
                h.assertTrue(E5.number(car) == n && E5.number(c) == n && car.bogeySpacing == 22
                        && E235Layout.isReversed(c) == (n == 10), "Bogeys and marker agree on E5 car " + n);
            }
            int seats = train.carriages.stream().mapToInt(car ->
                    car.anyAvailableEntity().getContraption().getSeats().size()).sum();
            h.assertTrue(seats == 717 && entity(5).getContraption().getSeats().size() == 57,
                    "U4 has 715 passenger seats plus the two desks");
            var gran = entity(10).getContraption();
            var read = Contraption.fromNBT(level, gran.writeNBT(level.registryAccess(), false), false);
            h.assertTrue(E5.number(read) == 10 && E235Layout.isReversed(read)
                    && read.getSeats().size() == gran.getSeats().size(), "GranClass seats and orientation survive reload");
            var assembly = TrainTraction.state(train).assembly;
            for (var set : List.of(assembly, TrainAssembly.load(assembly.save()))) {
                h.assertTrue(set.valid() && set.cars().size() == 10 && set.ratedElectric() == WATTS
                        && set.cars().stream().mapToInt(TrainAssembly.Car::motors).sum() == 32
                        && set.cars().stream().filter(car -> car.motors() == 4).count() == 8
                        && set.performance().kilograms() == MASS && set.performance().ratedWatts() == WATTS
                        && Math.abs(set.performance().nominalSpeed() * 72 - 320) < .001
                        && set.performance().save().equals(assembly.performance().save()),
                        "8M2T mass, power and performance before and after assembly save");
            }
            h.assertTrue(!E235Power.energized(train) && RailPower.voltage(train) == 0,
                    "Conventional wire must not energize the E5");
            var closed = new ItemStack(E5.item(1));
            E235Formation.couple(entity(10), driver, closed);
            h.assertTrue(train.carriages.size() == 10 && !closed.isEmpty(), "Closed nose blocks a second E5");
            var chair = entity(10);
            for (int step = 1; step <= 3; ++step) {
                E5Seats.adjust(chair, 17, driver);
                h.assertTrue(Math.abs(E5Seats.recline(chair, 17, 80) - step / 3f) < .0001f,
                        "The last GranClass seat reaches step " + step);
            }
            h.assertTrue(Math.abs(E5Seats.recline(chair, 17, 40) - .5f) < .0001f,
                    "A half stroke takes 40 ticks");
            for (int i = 0; i < 17; ++i) {
                h.assertTrue(E5Seats.recline(chair, i, 80) == 0,
                        "Adjusting seat 17 leaves seat " + i + " upright");
            }
            E5Seats.adjust(entity(9), 0, driver);
            h.assertTrue(E5Seats.recline(entity(9), 0, 80) == 0, "The GranClass control ignores the Green car");
            E235Interaction.setDoor(entity(10), E5Coupling.COVER, true);
        }

        void opening() {
            var chair = entity(10);
            h.assertTrue(E5Seats.recline(chair, 17, 0) == 1 && E5Seats.recline(chair, 16, 0) == 0,
                    "The final GranClass seat alone reached the full recline in real elapsed ticks");
            E5Seats.adjust(chair, 17, driver);
            h.assertTrue(E5Seats.recline(chair, 17, 0) == 1 && E5Seats.recline(chair, 17, 80) == 0
                    && E5Seats.recline(chair, 16, 80) == 0, "The fourth press brings the same seat back upright");
            var kit = new ItemStack(E5.item(1));
            h.assertTrue(E235Layout.doorOpen(entity(10).getContraption(), E5Coupling.COVER)
                    && !E5Coupling.ready(train.carriages.getLast(), kit),
                    "An opening coupler cover cannot accept another E5 until its stroke finishes");
        }

        void join() {
            var purple = new ItemStack(Items.PURPLE_DYE, 2);
            var visitor = new Driver(level);
            visitor.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
            E235Interaction.paintE5(entity(5), visitor, purple);
            h.assertTrue(purple.getCount() == 2 && E5Stripe.finish(train.carriages.getFirst()) == 0,
                    "Another player cannot repaint this train");
            E235Interaction.paintE5(entity(5), driver, purple);
            E235Interaction.paintE5(entity(10), driver, purple);
            h.assertTrue(purple.getCount() == 1 && train.carriages.stream().allMatch(c -> E5Stripe.finish(c) == 0x9856B5),
                    "One purple dye paints ten cars, repeated applications do not consume dye");
            var kit = E235Recovery.stock(entity(1));
            var pink = new ItemStack(Items.PINK_DYE);
            E235Interaction.paintE5(entity(3), driver, pink);
            h.assertTrue(pink.isEmpty() && E5Stripe.finish(train.carriages.getLast()) == 0,
                    "Pink dye restores the standard stripe before joining a recovered E523");
            driver.message = "";
            h.assertTrue(entity(10) != null && E5Coupling.ready(train.carriages.getLast(), kit), "Open E514 coupler cover");
            E235Formation.couple(entity(10), driver, kit);
            h.assertTrue(kit.isEmpty() && train.carriages.size() == 11 && !train.doubleEnded
                    && E5.number(train.carriages.getLast()) == 1 && train.carriageSpacing.get(9) == 14
                    && E5Coupling.linked(train.carriages.get(9)) && E5Coupling.linked(train.carriages.get(10)),
                    "Nose coupling adds the next E523 at 36 m pitch " + driver.message);
        }

        void pair() {
            for (int i = 0; i < 20; i++) {
                h.assertTrue(E5Stripe.finish(train.carriages.get(i)) == (i < 10 ? 0 : 0x9856B5),
                        "Two coupled units preserve their own stripe at position " + (i + 1));
            }
            var sponge = new ItemStack(Items.WET_SPONGE);
            E235Interaction.paintE5(entity(12), driver, sponge);
            h.assertTrue(!sponge.isEmpty() && E5Stripe.finish(train.carriages.getLast()) == 0,
                    "Cleaning a stripe preserves the wet sponge");
            E235Interaction.paintE5(entity(20), driver, new ItemStack(Items.PURPLE_DYE));
            h.assertTrue(E5Stripe.finish(train.carriages.get(9)) == 0
                    && E5Stripe.finish(train.carriages.get(10)) == 0x9856B5,
                    "Painting the rear unit leaves the front unit untouched");
            h.assertTrue(E5Seats.recline(entity(10), 17, 0) == 0 && E5Seats.recline(entity(20), 17, 0) == 0,
                    "Both GranClass cars are upright after coupling");
            var set = TrainTraction.state(train).assembly;
            h.assertTrue(train.carriages.size() == 20 && train.doubleEnded && train.carriageSpacing.size() == 19
                    && set.valid() && set.performance().kilograms() == MASS * 2 && set.ratedElectric() == WATTS * 2
                    && TrainAssembly.load(set.save()).performance().save().equals(set.performance().save()),
                    "Two complete E5 sets preserve their combined resistance, mass and rating");
            h.assertTrue(train.hasForwardConductor() && train.hasBackwardConductor(),
                    "The outside cabs can operate a schedule in both directions");
            checkCollectors(7, 17);
            E235Power.rememberTravel(train, -.5);
            E235Power.rememberTravel(train, 0);
            checkCollectors(3, 13);
            h.assertTrue(E235Power.setCar(train, driver, 3, true), "Explicit car 3 overrides automatic selection");
            E235Power.rememberTravel(train, .5);
            checkCollectors(3, 17);
            E235Power.toggle(train, driver);
            checkCollectors();
            E235Power.toggle(train, driver);
            checkCollectors(7, 17);
        }

        void checkCollectors(Integer... expected) {
            var actual = java.util.stream.IntStream.rangeClosed(1, train.carriages.size())
                    .filter(n -> E235Power.raised(train, n - 1)).boxed().toList();
            h.assertTrue(actual.equals(List.of(expected)), "Raised collectors " + actual + " expected " + List.of(expected));
        }

        void release() {
            h.assertTrue(entity(11) != null && E235Layout.doorOpen(entity(11).getContraption(), E5Coupling.COVER),
                    "The attached E523 keeps its coupler cover open");
            E235Interaction.setDoor(entity(10), E5Coupling.COVER, false);
            h.assertTrue(E235Layout.doorOpen(entity(10).getContraption(), E5Coupling.COVER),
                    "A mated cover cannot close over the coupler");
            int before = driver.getInventory().countItem(E5.item(1));
            int motors = driver.getInventory().countItem(E5.item(2));
            E5Coupling.release(entity(10), driver);
            h.assertTrue(train.doubleEnded && train.carriages.size() == 10 && train.carriageSpacing.size() == 9
                    && !E5Coupling.linked(train.carriages.getLast())
                    && !E235Layout.doorOpen(entity(10).getContraption(), E5Coupling.COVER)
                    && driver.getInventory().countItem(E5.item(1)) == before + 1
                    && driver.getInventory().countItem(E5.item(2)) == motors + 7
                    && driver.getInventory().countItem(E5.item(9)) == 1
                    && driver.getInventory().countItem(E5.item(10)) == 1,
                    "Uncoupling returns the entire second set and restores the original GranClass cab");
            var returned = driver.getInventory().items.stream().filter(item -> item.is(E5.item(1)))
                    .findFirst().orElseThrow();
            var cabData = new net.minecraft.nbt.CompoundTag();
            E5Stripe.restore(returned, cabData);
            h.assertTrue(cabData.getBoolean("CRTE5PurpleStripe") && E5Stripe.finish(train.carriages.getFirst()) == 0,
                    "The released E523 keeps its own stripe in inventory");
        }

        boolean wire() {
            return TrackWiring.connectShinkansen(level, from, split, driver, 40) > 0
                    && TrackWiring.connectShinkansen(level, split, to, driver, 40) > 0;
        }

        void closing() {
            h.assertTrue(E5Coupling.cover(entity(10), 0) > 0 && E235Interaction.interlocked(train, level.getGameTime()),
                    "Departure stays locked until the uncoupled E514 closes its cover");
        }

        void connect() {
            h.assertTrue(E5Coupling.cover(entity(10), 0) == 0 && !E235Interaction.interlocked(train, level.getGameTime()),
                    "A stowed cover releases the departure lock");
            h.assertTrue(wire()
                    && RailPower.connectFeeder(level, plant, first), "E5 wire and feeder");
            h.assertTrue(E235Power.setCar(train, driver, 7, true) && E235Power.raised(train, 6)
                    && !E235Power.raised(train, 2) && !E235Power.setCar(train, driver, 5, true),
                    "The rear pantograph supplies the set, car 5 has none");
        }

        void loseContact() {
            h.assertTrue(E235Power.energized(train) && RailPower.nominal(train) == 25_000
                    && RailPower.voltage(train) > 24_000, "AC 25 kV overhead line");
            var strip = entity(7);
            var point = strip.toGlobalVector(E235Layout.point(strip.getContraption(), 0, 0, CatenaryContact.HEAD), 1);
            var computed = E5.stripFromBogeys(strip.getCarriage());
            h.assertTrue(computed != null && computed.distanceTo(point.add(0, .125 - E235Layout.RAIL_HEAD, 0)) < .25,
                    "Unloaded bogey projection must agree with the rendered strip on straight track");
            var rail = new BlockPos(first.getX(), first.getY(), (int)Math.floor(point.z));
            for (int i = -2; i <= 2; ++i) TrackWiring.remove(level, rail.south(i));
            h.assertTrue(!E235Power.energized(train) && RailPower.voltage(train) == 0,
                    "A wire gap above the live collector disconnects the train");
        }

        void restoreContact() {
            h.assertTrue(!TrainBraking.regenAvailable(train, TrainTraction.state(train)),
                    "Loss of contact disables line regeneration");
            h.assertTrue(E235Power.setCar(train, driver, 3, true) && E235Power.raised(train, 2)
                    && !E235Power.raised(train, 6) && RailPower.voltage(train) > 24_000,
                    "The forward collector is still on the live portion of the line");
            h.assertTrue(wire()
                    && E235Power.setCar(train, driver, 7, true) && RailPower.voltage(train) > 24_000,
                    "Restore the dedicated overhead line");
            for (int n = 1; n <= 10; n++) {
                var c = entity(n);
                int mask = E235Interaction.interiorDoorMask(c.getCarriage());
                h.assertTrue((mask & 0x6c00) == 0x6c00 && (mask & 0x300) == 0,
                        "Fitted gangways allow walking through the complete set on car " + n);
                for (int id : new int[]{10,11,13,14}) {
                    E235Interaction.setDoor(c, id, true);
                    h.assertTrue(E235Layout.doorOpen(c.getContraption(), id), "Open cabin door " + id + " on car " + n);
                    E235Interaction.setDoor(c, id, false);
                }
            }
            for (int n : new int[]{1, 5, 9, 10}) {
                var car = entity(n);
                E235Interaction.setPassengerDoors(car, 0xff);
                h.assertTrue(E235Interaction.passengerMask(car) == (n == 1 || n == 5 ? 0x33 : 0x11),
                        "Only fitted passenger doors respond on car " + n);
            }
        }

        void closeDoors() {
            long now = level.getGameTime();
            for (int n : new int[]{1, 5, 9, 10}) {
                var car = entity(n);
                h.assertTrue(E235DoorCycle.passageReady(car.getCarriage(), 4, now)
                        && E235Layout.doorOpen(car.getContraption(), 4), "Clear doorway on car " + n);
                E235Interaction.setPassengerDoors(car, 0);
                h.assertTrue(E235Interaction.passengerMask(car) == 0, "Close car " + n);
            }
            h.assertTrue(E235Interaction.interlocked(train, now), "The lock holds departure during door closure");
        }

        void board() {
            h.assertTrue(!E235Interaction.interlocked(train, level.getGameTime()) && E235Power.energized(train),
                    "Lock released with a live supply");
            cab = entity(1);
            initialZ = cab.getZ();
            desk = E235Layout.controlPosition(cab.getContraption());
            driver.setPos(cab.toGlobalVector(desk.getCenter(), 1));
            h.assertTrue(E5Riding.sit(cab, driver, cab.getContraption().getSeats().size() - 1)
                    && E5Riding.driver(cab, driver), "Take the E523 driver seat");
            h.assertTrue(cab.startControlling(desk, driver), "Engage E5 driving desk");
            cab.setControllingPlayer(driver.getUUID());
        }

        void keyOpen() {
            cab.positionRider(driver);
            TrainMascon.doors(driver, cab, desk);
        }

        void keyClose() {
            h.assertTrue(E235Interaction.passengerMask(cab) == 0x33
                    && E235Interaction.passengerMask(entity(5)) == 0x33
                    && TrainTraction.state(train).release.keptOpen(), "Driver key opens E5 doors between stations");
            TrainMascon.doors(driver, cab, desk);
        }

        void keyCheck() {
            h.assertTrue(E235Interaction.passengerMask(cab) == 0 && E235Interaction.passengerMask(entity(5)) == 0
                    && !TrainTraction.state(train).release.keptOpen() && !E235Interaction.interlocked(train, level.getGameTime()),
                    "The key closes the actual doors and releases the interlock");
        }

        void drive(int tick) {
            if (tick == 590) {
                var dye = new ItemStack(Items.PURPLE_DYE);
                E235Interaction.paintE5(entity(1), driver, dye);
                h.assertTrue(train.speed > .001 && !dye.isEmpty() && E5Stripe.finish(train.carriages.getFirst()) == 0,
                        "No repainting or dye consumption while driving");
            }
            charge();
            cab.positionRider(driver);
            if (tick == 555) checkMovingSeats();
            int notch = tick == 423 ? 0 : tick < 605 ? 5 : -8;
            TrainMascon.receive(driver, new MasconInputPacket(cab.getId(), desk, notch, 1, false, tick, false));
            var session = TrainMascon.session(train);
            h.assertTrue(session != null && session.notch() == notch && !session.failsafe(), "E5 mascon at " + tick);
            maxKmh = Math.max(maxKmh, train.speed * 72);
            var state = TrainTraction.state(train);
            if (tick > 605 && state.brakes.sounding() && TrainBraking.regenAvailable(train, state)) {
                maxRegenShare = Math.max(maxRegenShare, state.air.regenShare());
                regenerated = true;
            }
        }

        void checkMovingSeats() {
            h.assertTrue(train.speed > 0 && E5Riding.driver(cab, driver), "Driver in motion");
            var body = cab.getContraption();
            var feet = E5Riding.feet(cab, driver, 1);
            var roof = E235Layout.point(body, -.55, 5.59, -7.42);
            h.assertTrue(feet != null && feet.distanceTo(driver.position()) < .001
                    && cab.toLocalVector(feet, 1).add(0, driver.getBbHeight(), 0).y < roof.y - .1,
                    "Driver model stays below the E523 ceiling");
            var rider = h.makeMockPlayer(GameType.SURVIVAL);
            var gran = entity(10);
            h.assertTrue(!E5Riding.sit(cab, rider, body.getSeats().size() - 1), "Cannot displace an occupied driver");
            h.assertTrue(E5Riding.sit(gran, rider, 0) && E5Riding.sit(gran, rider, 1)
                    && gran.getContraption().getSeats().get(1).equals(gran.getContraption().getSeatOf(rider.getUUID()))
                    && !E5Riding.driver(gran, rider) && rider.getVehicle() == gran,
                    "Change GranClass seats while moving without a dismount");
            rider.stopRiding();
        }

        void schedule() {
            double distance = initialZ - cab.getZ();
            LoggerFactory.getLogger(E5GameTests.class).info("E5 PHYSICAL peak={} km/h, travel={} m, regenShare={}",
                    maxKmh, distance, maxRegenShare);
            h.assertTrue(maxKmh > 10 && maxKmh < 16 && distance > 12 && !train.derailed && Math.abs(train.speed) < .001,
                    "P5 departure, northbound movement and B8 stop");
            h.assertTrue(regenerated && maxRegenShare > 0 && E235Power.energized(train), "Regenerative service braking");
            TrainMascon.remove(train.id);
            cab.setControllingPlayer(null);
            driver.stopRiding();
            autoZ = cab.getZ();
            // As in RailwayNavigationGameTests, install a station point in the forward edge direction.
            // Travel a copy to place it 32 m ahead even when a graph node splits the approach.
            var lead = train.carriages.getFirst().getLeadingPoint();
            var scout = new TravellingPoint(lead.node1, lead.node2, lead.edge, lead.position, lead.upsideDown);
            double distanceAhead = scout.travel(train.graph, 32, scout.steer(train.manualSteer, new Vec3(0, 1, 0)));
            h.assertTrue(Math.abs(distanceAhead - 32) < .001, "Room for the scheduled stopping point");
            destination = EdgePointType.STATION.create();
            destination.setId(UUID.randomUUID());
            destination.name = "CRT E5 QA " + destination.id;
            destination.blockEntityDimension = level.dimension();
            stopTarget = scout.getPosition(train.graph);
            destination.blockEntityPos = BlockPos.containing(stopTarget).east(5);
            level.setBlockAndUpdate(destination.blockEntityPos, AllBlocks.TRACK_STATION.getDefaultState());
            var block = (StationBlockEntity) level.getBlockEntity(destination.blockEntityPos);
            block.doorControls.mode = DoorControl.ALL;
            destination.setLocation(Couple.create(scout.node1.getLocation(), scout.node2.getLocation()), scout.position);
            train.graph.addPoint(EdgePointType.STATION, destination);
            var instruction = new DestinationInstruction();
            instruction.getData().putString("Text", destination.name);
            train.runtime.setSchedule(new Schedule(List.of(new ScheduleEntry(instruction, List.of())), false, 0), false);
            h.runAfterDelay(1, this::automatic);
        }

        void automatic() {
            charge();
            ++journeyTicks;
            navigated |= train.navigation.destination == destination;
            var lead = train.carriages.getFirst().getLeadingPoint().getPosition(train.graph);
            double remaining = lead.z - stopTarget.z;
            double kmh = train.speed * 72;
            peakAutoKmh = Math.max(peakAutoKmh, kmh);
            if (approachMark >= .5 && remaining <= approachMark) {
                LoggerFactory.getLogger(E5GameTests.class).info(
                        "E5 SCHEDULE approach at {} ticks, {} km/h, remaining={} m, leading wheel={}",
                        journeyTicks, kmh, remaining, lead);
                approachMark /= 2;
            }
            if (train.getCurrentStation() == destination && Math.abs(train.speed) < .001) ++dwellTicks;
            if (dwellTicks < 45) {
                h.assertTrue(journeyTicks < 950, "E5 scheduled approach timed out at " + train.speed * 72
                        + " km/h, remaining " + train.navigation.distanceToDestination);
                h.runAfterDelay(1, this::automatic);
                return;
            }
            LoggerFactory.getLogger(E5GameTests.class).info(
                    "E5 SCHEDULE stop at {} ticks, {} km/h, peak={} km/h, target={}, leading wheel={}, error={} m",
                    journeyTicks - dwellTicks + 1, kmh, peakAutoKmh, stopTarget, lead, lead.distanceTo(stopTarget));
            h.assertTrue(lead.z < first.getZ() - 56 && level.getBlockState(first).is(SlabTrack.BLOCK.get())
                    && level.getBlockState(first.north(57)).is(AllBlocks.TRACK.get()),
                    "The E5 traversed the concrete slab to Create track joint");
            h.assertTrue(navigated && peakAutoKmh > 0 && lead.distanceTo(stopTarget) < .5
                    && Math.abs(autoZ - cab.getZ() - 32) < .5
                    && TrainMascon.session(train) == null && !train.derailed,
                    "The real timetable and navigation stop the driverless E5 on target");
            h.assertTrue(E235Interaction.passengerMask(cab) == 0x33 && E235Interaction.passengerMask(entity(5)) == 0x33,
                    "The station opens the fitted passenger doors after arrival");
            LoggerFactory.getLogger(E5GameTests.class).info("E5 SCHEDULE arrived after {} ticks, travel={} m",
                    journeyTicks - dwellTicks + 1, autoZ - cab.getZ());
            destination.cancelReservation(train);
            train.graph.removePoint(EdgePointType.STATION, destination.id);
            level.removeBlock(destination.blockEntityPos, false);
            Create.RAILWAYS.removeTrain(train.id);
            train.carriages.forEach(car -> car.forEachPresentEntity(CarriageContraptionEntity::discard));
            level.removeBlock(plant, false);
            for (int i = -118; i <= 644; ++i) {
                var rail = first.south(i);
                TrackWiring.remove(level, rail);
                level.removeBlock(rail, false);
                level.removeBlock(rail.below(), false);
            }
            for (var chunk : forced) level.setChunkForced(chunk.x, chunk.z, false);
            h.succeed();
        }
    }

    // NeoForge's FakePlayer refuses every startRiding call. Use the real player mount
    // path with a disconnected client so both the seat map and vehicle must agree.
    private static final class Driver extends ServerPlayer {
        String message = "";
        Driver(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "E5-QA"), ClientInformation.createDefault());
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND),
                    this, CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
        }
        @Override public boolean isFakePlayer() { return true; }
        // Run the actual server-side menu provider without a network client.
        @Override public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extra) {
            var opened = provider.createMenu(1, getInventory(), this);
            if (opened == null) return OptionalInt.empty();
            containerMenu = opened;
            return OptionalInt.of(opened.containerId);
        }

        @Override public void displayClientMessage(Component value, boolean actionBar) {
            message = value.getString();
        }
    }
}
