package net.createrealtrain;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.Create;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.graph.DimensionPalette;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.power.SlabTrack;
import net.createtraincontrol.power.TrackWiring;
import net.createtraincontrol.train.MasconInputPacket;
import net.createtraincontrol.train.TrainAssembly;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class N700SRescueGameTests {
    @GameTest(template = "test_empty")
    public static void n700sFixedNoseUpgradesOnce(GameTestHelper h) {
        var world = h.getLevel();
        for (int n : new int[]{1, 16}) {
            int key = Shinkansen.J + n;
            int shift = n == 16 ? -E5.BOGEY_SPACING : 0;
            var body = new E235Prefab(world, new ItemStack(N700S.item(n)), false, n == 16, 0, key);
            var plan = E235Layout.e5(key);
            var cover = plan.doorCells.get(E5Coupling.COVER);
            h.assertTrue(!cover.isEmpty(), "Coupler ray targets on J cab " + n);
            for (var cell : cover) {
                var pos = cell.offset(0, 0, shift);
                int prior = plan.previousDeckProfiles.get(cell);
                if (prior < 0) body.getBlocks().remove(pos);
                else {
                    var state = E235Stock.CELL.get().defaultBlockState().setValue(E235CellBlock.PROFILE, prior);
                    body.getBlocks().put(pos, new StructureBlockInfo(pos, state, null));
                }
            }
            Contraption read = body;
            for (int pass = 0; pass < 2; pass++) {
                var nbt = read.writeNBT(world.registryAccess(), false);
                read = Contraption.fromNBT(world, nbt, false);
                h.assertTrue(!E235Layout.doorOpen(read, E5Coupling.COVER) && N700S.number(read) == n,
                    "Preserve car and closed cover on old save");
                for (var cell : cover) {
                    var block = read.getBlocks().get(cell.offset(0, 0, shift));
                    h.assertTrue(block != null && block.state().getValue(E235CellBlock.PROFILE) == plan.cells.get(cell).palette,
                        "Restore cover profile on car " + n + " at " + cell);
                }
            }
        }
        h.succeed();
    }

    @GameTest(template = "formation_yard", batch = "n700s_rescue", timeoutTicks = 1550)
    public static void n700sTowBothSetsAndRecover(GameTestHelper h) {
        var yard = new Yard(h);
        yard.build();
        h.runAtTickTime(40, yard::place);
        for (int n = 2; n <= 16; n++) {
            int car = n;
            h.runAtTickTime(50 + 10 * (car - 2), () -> yard.append(car));
        }
        h.runAtTickTime(210, yard::open);
        int ready = 210 + E5Coupling.J_OPEN_TICKS;
        h.runAtTickTime(ready - 5, yard::stillOpening);
        for (int n = 17; n <= 32; n++) {
            int car = n;
            h.runAtTickTime(ready + 10 + 10 * (car - 17), () -> yard.append(car));
        }
        h.runAtTickTime(ready + 184, yard::inspect);
        h.runAtTickTime(ready + 198, yard::board);
        for (int n = 0; n <= 625; n++) {
            int tick = n;
            h.runAtTickTime(ready + 200 + tick, () -> yard.drive(tick));
        }
        h.runAtTickTime(ready + 826, yard::release);
        h.runAtTickTime(ready + 826 + E5Coupling.J_CLOSE_TICKS + 5, yard::finish);
    }

    private static final class Yard {
        final GameTestHelper h;
        final ServerLevel level;
        final BlockPos first, station;
        final List<ChunkPos> forced = new ArrayList<>();
        final Driver driver;
        Train train;
        CarriageContraptionEntity cab;
        BlockPos desk;
        double frontZ, rearZ, peak;

        Yard(GameTestHelper h) {
            this.h = h;
            level = h.getLevel();
            first = h.absolutePos(new BlockPos(5, 106, 22));
            station = first.east(6);
            driver = new Driver(level);
            driver.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        }

        void pin(ChunkPos c) {
            if (!level.getForcedChunks().contains(c.toLong()) && level.setChunkForced(c.x, c.z, true)) forced.add(c);
        }

        void build() {
            pin(new ChunkPos(station));
            for (int z = first.north(260).getZ() >> 4; z <= (first.south(1024).getZ() >> 4); ++z)
                pin(new ChunkPos(first.getX() >> 4, z));
            for (int i = -260; i <= 1024; i++) {
                var rail = first.south(i);
                h.assertTrue(level.isEmptyBlock(rail) && level.isEmptyBlock(rail.below()), "Clear 32-car test track");
                level.setBlockAndUpdate(rail.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                level.setBlockAndUpdate(rail, SlabTrack.BLOCK.get().defaultBlockState().setValue(TrackBlock.SHAPE, TrackShape.ZO));
            }
            h.assertTrue(level.isEmptyBlock(station), "Clear test feeder");
            level.setBlockAndUpdate(station, RailBlocks.SUBSTATION.get().defaultBlockState());
            var hit = new BlockHitResult(Vec3.atCenterOf(station), Direction.UP, station, false);
            driver.setShiftKeyDown(true);
            for (int i = 0; i < 4; i++) level.getBlockState(station).useWithoutItem(level, driver, hit);
            driver.setShiftKeyDown(false);
            for (int i = 0; i < 10; i++) charge();
        }

        void charge() {
            var port = level.getCapability(Capabilities.EnergyStorage.BLOCK, station, Direction.WEST);
            h.assertTrue(port != null, "Powered test feeder");
            port.receiveEnergy(50_000, false);
        }

        CarriageContraptionEntity car(int position) {
            var entity = train.carriages.get(position - 1).anyAvailableEntity();
            h.assertTrue(entity != null, "Missing test carriage " + position);
            return entity;
        }

        void place() {
            driver.setPos(Vec3.atCenterOf(first.east(4)));
            h.assertTrue(TrackWiring.connectShinkansen(level, first.north(94), first.south(398), driver, 40) > 0
                && RailPower.connectFeeder(level, station, first), "Dedicated AC 25 kV 60 Hz wire");
            var kit = new ItemStack(N700S.item(1));
            E235CarItem.place(level, first, Direction.NORTH, driver, kit, null, 0);
            train = Create.RAILWAYS.trains.values().stream().filter(t -> driver.getUUID().equals(t.owner)).findFirst().orElseThrow();
            h.assertTrue(kit.isEmpty() && N700S.is(train), "Place leading J cab");
        }

        void append(int position) {
            charge();
            int number = (position - 1) % 16 + 1;
            var kit = new ItemStack(N700S.item(number));
            if (position == 18) {
                var loaded = kit.copy();
                loaded.set(DataComponents.CONTAINER, net.minecraft.world.item.component.ItemContainerContents
                    .fromItems(List.of(new ItemStack(Items.EMERALD))));
                E235Formation.couple(car(17), driver, loaded);
                h.assertTrue(train.carriages.size() == 17 && loaded.has(DataComponents.CONTAINER),
                    "Never consume a loaded kit at a position without a rack");
            }
            if (position == 17) {
                kit.set(DataComponents.CUSTOM_NAME, Component.literal("rescue B"));
                CustomData.update(DataComponents.CUSTOM_DATA, kit, tag -> tag.putDouble("CRTN700SBattery", .375));
                h.assertTrue(E5Coupling.ready(train.carriages.getLast(), kit), "Both covers removed and drawbar extended");
            }
            E235Formation.couple(car(position - 1), driver, kit);
            h.assertTrue(kit.isEmpty() && train.carriages.size() == position && N700S.number(train.carriages.getLast()) == number,
                "J coupling at position " + position + " " + driver.message);
            if (position == 17)
                h.assertTrue(!train.doubleEnded && train.carriageSpacing.get(15) == 14 && E5Coupling.jRescue(train),
                    "36-block pitch and no second driving end until the last cab");
        }

        void open() {
            var tail = car(16);
            h.assertTrue(train.doubleEnded && !E5Coupling.ready(tail.getCarriage(), new ItemStack(N700S.item(1))),
                "Closed cover blocks mating");
            E235Interaction.setDoor(tail, E5Coupling.COVER, true);
        }

        void stillOpening() {
            var kit = new ItemStack(N700S.item(1));
            E235Formation.couple(car(16), driver, kit);
            h.assertTrue(!kit.isEmpty() && train.carriages.size() == 16 && E5Coupling.cover(car(16), 0) < 1,
                "Cannot attach during manual removal");
        }

        void inspect() {
            charge();
            h.assertTrue(train.doubleEnded && E5Coupling.linked(car(16).getCarriage()) && E5Coupling.linked(car(17).getCarriage())
                && E5Coupling.nextNumber(train.carriages.getLast()) == 0, "Two sets only");
            h.assertTrue(E235Power.raised(train, 4) && E235Power.raised(train, 11)
                && !E235Power.raised(train, 20) && !E235Power.raised(train, 27), "Isolate the receivers on the towed set");
            for (int n : new int[]{16, 17}) {
                E235Interaction.setDoor(car(n), E5Coupling.COVER, false);
                h.assertTrue(E235Layout.doorOpen(car(n).getContraption(), E5Coupling.COVER), "Mated cover stays open");
            }
            var a = car(16);
            var b = car(17);
            var faceA = a.toGlobalVector(E235Layout.point(a.getContraption(), 0, 1.81, -E5Coupling.J_FACE),1);
            var faceB = b.toGlobalVector(E235Layout.point(b.getContraption(), 0, 1.81, -E5Coupling.J_FACE),1);
            h.assertTrue(faceA.distanceTo(faceB) < .05, "Rescue heads meet in world space " + faceA + " / " + faceB);
            var set = TrainTraction.state(train).assembly;
            h.assertTrue(set.performance().kilograms() == 1_400_000 && set.ratedElectric() == 17_080_000
                && Math.abs(set.performance().nominalSpeed() * 72 - 30) < .001
                && TrainAssembly.load(set.save()).performance().save().equals(set.performance().save()),
                "32-car resistance, one powered set and low-speed limit survive reload");
            E5Baggage.inventory(car(19)).setItem(107, new ItemStack(Items.EMERALD, 17));
            N700SSeats.adjust(car(19), 0, driver);
            var dims = new DimensionPalette();
            var data = train.write(dims, level.registryAccess());
            var root = new CompoundTag();
            dims.write(root);
            var restored = Train.read(data, level.registryAccess(), Create.RAILWAYS.trackNetworks, DimensionPalette.read(root));
            h.assertTrue(restored.carriages.size() == 32 && E5Coupling.jRescue(restored)
                && restored.carriageSpacing.get(15) == 14, "Native train and joining gap survive Create serialization");
            var saved = restored.carriages.get(18);
            h.assertTrue(E5Coupling.savedStock(saved, null, level).isEmpty(), "Missing bodies cannot produce spare items");
            checkRack(E5Coupling.savedStock(saved, ((E235CarriageAccess) saved).createrealtrain$savedEntity(), level));
            var rider = h.makeMockPlayer(GameType.SURVIVAL);
            h.assertTrue(E5Riding.sit(car(19), rider, 1), "Board the towed coach");
            E5Coupling.release(car(16), driver);
            h.assertTrue(train.carriages.size() == 32 && rider.getVehicle() == car(19)
                && driver.getInventory().countItem(N700S.item(1)) == 0, "Refuse occupied release without partial recovery");
            rider.stopRiding();
        }

        void checkRack(ItemStack coach) {
            var contents = coach.get(DataComponents.CONTAINER);
            h.assertTrue(contents != null, "Towed baggage retained");
            var items = NonNullList.withSize(E5Baggage.SIZE, ItemStack.EMPTY);
            contents.copyInto(items);
            var tag = new CompoundTag();
            tag.putInt(N700S.CAR, 3);
            N700SSeats.restore(coach, tag);
            var seats = tag.getByteArray("CRTN700SSeats");
            h.assertTrue(items.get(107).is(Items.EMERALD) && items.get(107).getCount() == 17
                && seats.length > 0 && (seats[0] & 3) == 1, "Last luggage slot and seat setting retained");
        }

        void board() {
            charge();
            cab = car(1);
            frontZ = cab.getZ();
            rearZ = car(32).getZ();
            desk = E235Layout.controlPosition(cab.getContraption());
            driver.setPos(cab.toGlobalVector(desk.getCenter(), 1));
            h.assertTrue(E5Riding.sit(cab, driver, cab.getContraption().getSeats().size() - 1)
                && cab.startControlling(desk, driver), "Take the outside driving desk");
            cab.setControllingPlayer(driver.getUUID());
        }

        void drive(int tick) {
            charge();
            cab.positionRider(driver);
            int notch = tick == 0 ? 0 : tick < 360 ? 5 : -8;
            TrainMascon.receive(driver, new MasconInputPacket(cab.getId(), desk, notch, 1, false, tick + 1, false));
            peak = Math.max(peak, train.speed * 72);
            h.assertTrue(!train.derailed && Math.abs(train.speed * 72) <= 30.01, "Rescue overspeed or derailment");
        }

        void release() {
            double distance = frontZ - cab.getZ();
            h.assertTrue(peak > 29 && distance > 50 && Math.abs(distance - (rearZ - car(32).getZ())) < .35
                && Math.abs(train.speed) < .00001, "Full 32-car departure and stop, peak " + peak + ", distance " + distance);
            TrainMascon.remove(train.id);
            cab.setControllingPlayer(null);
            driver.stopRiding();
            E5Coupling.release(car(17), driver);
            h.assertTrue(train.carriages.size() == 16 && train.carriageSpacing.size() == 15 && train.doubleEnded
                && !E5Coupling.jRescue(train) && E235Interaction.interlocked(train, level.getGameTime())
                && driver.getInventory().countItem(N700S.item(1)) == 1 && driver.getInventory().countItem(N700S.item(16)) == 1
                && driver.getInventory().countItem(N700S.item(2)) == 11 && driver.getInventory().countItem(N700S.item(8)) == 3,
                "Recover exactly the rear sixteen cars " + driver.message);
            var items = driver.getInventory().items;
            checkRack(items.stream().filter(it -> it.has(DataComponents.CONTAINER)).findFirst().orElseThrow());
            var lead = items.stream().filter(it -> it.is(N700S.item(1))).findFirst().orElseThrow();
            var saved = new CompoundTag();
            N700S.restoreBattery(lead, saved);
            h.assertTrue(N700S.batteryCharge(saved) == .375 && lead.getHoverName().getString().equals("rescue B"),
                "Retain the second set's own battery and name");
        }

        void finish() {
            h.assertTrue(!E235Interaction.interlocked(train, level.getGameTime()) && E5Coupling.cover(car(16), 0) == 0
                && Math.abs(TrainTraction.state(train).assembly.performance().nominalSpeed() * 72 - 285) < .1,
                "Original train returns to service after reassembly");
            Create.RAILWAYS.removeTrain(train.id);
            train.carriages.forEach(c -> c.forEachPresentEntity(CarriageContraptionEntity::discard));
            level.removeBlock(station, false);
            for (int i = -260; i <= 1024; i++) {
                var pos = first.south(i);
                if (i >= -94 && i <= 398) TrackWiring.remove(level, pos);
                level.removeBlock(pos, false);
                level.removeBlock(pos.below(), false);
            }
            for (var c : forced) level.setChunkForced(c.x, c.z, false);
            h.succeed();
        }
    }

    // A disconnected server player exercises the standard seat and mascon paths.
    private static final class Driver extends ServerPlayer {
        String message = "";
        Driver(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "J-rescue-test"), ClientInformation.createDefault());
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND),
                    this, CommonListenerCookie.createInitial(getGameProfile(), false)) {
                @Override public void send(Packet<?> packet) {}
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
        }
        @Override public boolean isFakePlayer() { return true; }
        @Override public void displayClientMessage(Component value, boolean actionBar) { message = value.getString(); }
    }
}
