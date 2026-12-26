package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.RailPower;
import net.createtraincontrol.power.TrackWiring;
import net.createtraincontrol.train.MasconInputPacket;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Opt-in integrated server fixture for a fresh, disposable DocShots world.
 * Call build and drive once per server tick with any parked photo session in between.
 * Only the initial velocities for explicitly separate short tests are set directly.
 */
public final class E5Trial implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger("CRT-E5-Trial");
    // Leave room for the P1 → P5 ramp, top speed dwell and service braking.
    private static final int NORTH = 3840;
    private final boolean j;
    private final int cars;
    private final int south;
    private static final int SPACING = 40;
    private static final int MAX_TICKS = 2400;
    private final ServerLevel level;
    private final ServerPlayer owner;
    private final boolean slab;
    private final BlockPos first, tap, substation;
    private final List<ChunkPos> forced = new ArrayList<>();
    private final long[] tickNanos = new long[MAX_TICKS];
    private int nextRail, nextWire, nextCar = 1;
    private int buildTicks, driveTicks;
    private long waitUntil;
    private boolean ready, closed, fed;
    private Train train;
    private CarriageContraptionEntity cab;
    private BlockPos desk;
    private long sequence;
    private enum Stage { PARK, BOARD, RELEASE, START, APPROACH, CRUISE, WEAK, FAST, BRAKE, STOP, ISOLATE, BATTERY, HALT, REPOWER, DONE }
    private volatile Stage stage = Stage.PARK;
    private long startTime, startTick;
    private double startZ, startKmh, minSpeed, maxSpeed, minVolts, peakKw, peakBattery, peakLine;
    private int samples;
    private volatile int topTicks;

    public record HudReading(int entity, int notch, int ats, double pattern, TrainTraction.View view) {}
    private static volatile HudReading hud;
    public static HudReading hud() { return hud; }
    public boolean cruising() { return stage == Stage.CRUISE; }
    public boolean fast() { return stage == Stage.FAST && topTicks > 0; }
    public Train train() { return train; }

    public E5Trial(ServerLevel level, ServerPlayer owner, BlockPos firstCenter) {
        this(level, owner, firstCenter, false);
    }

    public E5Trial(ServerLevel level, ServerPlayer owner, BlockPos firstCenter, boolean slab) {
        this(level, owner, firstCenter, slab, false);
    }

    public E5Trial(ServerLevel level, ServerPlayer owner, BlockPos firstCenter, boolean slab, boolean j) {
        this.j = j;
        cars = j ? 16 : 10;
        south = j ? 560 : 336;
        nextRail = -south;
        nextWire = 1 - south;
        if (System.getProperty("createtraincontrol.docShots") == null || level.getServer().isDedicatedServer()
                || !"crt-doc-shots".equals(level.getServer().getWorldData().getLevelName())
                || owner.serverLevel() != level || !owner.isCreative()) {
            throw new IllegalStateException("E5 trial requires a new creative crt-doc-shots world");
        }
        this.level = level;
        this.owner = owner;
        this.slab = slab;
        first = firstCenter.immutable();
        tap = first.north(1100);
        substation = tap.west(6);
    }

    public void gate(int coach, boolean install, int style) {
        require(ready && !closed && stage == Stage.PARK, "parked fixture");
        var car = train.carriages.get(coach - 1).anyAvailableEntity();
        require(car != null && car.getContraption() != null, "visible car " + coach);
        var body = car.getContraption();
        double z = E235Layout.passengerDoorZ(body, j || coach == 10 ? 0 : 1);
        var door = car.toGlobalVector(E235Layout.point(body, 0, 2, z), 1);
        var anchor = BlockPos.containing(door.add(3,.5,0));
        if (install) {
            require(owner.isCreative(), "need a creative fixture");
            var floor = anchor.below();
            for (int dx=0; dx<=5; dx++) for (int dz=-8; dz<=8; dz++) {
                var pos = floor.offset(dx,0,dz);
                if (level.isEmptyBlock(pos)) level.setBlockAndUpdate(pos, (dx == 1
                    ? Blocks.YELLOW_CONCRETE : Blocks.SMOOTH_STONE).defaultBlockState());
            }
            var kit = new ItemStack((j ? net.createrealtrain.platform.ShinkansenGates.N700S_ITEM
                    : net.createrealtrain.platform.ShinkansenGates.E5_ITEM).get());
            var placed = net.createrealtrain.platform.ShinkansenGates.placeOpening(level, owner, kit, anchor, Direction.WEST);
            require(placed.consumesAction(), "place at " + anchor);
        }
        var gate = (net.createrealtrain.platform.ShinkansenGate)level.getBlockEntity(anchor);
        require(gate != null, "missing gate at " + anchor);
        if (j && style >= 0) {
            gate.setStyle(style);
            require(gate.style() == style, "gate style " + style);
            LOG.info("HSR GATE style={}", style);
        }
        LOG.info("HSR GATE {} car={} at={} number={} target={} opening={} blocked={}",
            j ? "J" : "E5", coach, anchor, gate.carNumber(), gate.open(), gate.position(level.getGameTime()), gate.blocked());
    }

    /** Strike a mob with the leading nose through the ordinary server sweep while the train stays parked for the camera. */
    public void impact(String mob, double kmh, double side) {
        require(ready && !closed && stage == Stage.PARK, "parked fixture");
        var car = train.carriages.getFirst().anyAvailableEntity();
        var frame = E235Clearance.at(train.carriages.getFirst(), level.dimension());
        require(car != null && frame != null, "visible leading car");
        var type = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE
            .get(net.minecraft.resources.ResourceLocation.parse(mob));
        if (!(type.create(level) instanceof net.minecraft.world.entity.LivingEntity victim))
            throw new IllegalStateException("not a living victim: " + mob);
        double reach = Shinkansen.reach(frame.stock(), true, Math.abs(side) / frame.horizontal(), 0) * frame.horizontal();
        victim.setPos(frame.center().add(frame.forward().scale(reach + victim.getBbWidth() * .5 + .05))
            .add(frame.right().scale(side)));
        level.addFreshEntity(victim);
        double previous = train.speed;
        int cooldown = car.nonDamageTicks;
        try {
            car.nonDamageTicks = 0;
            train.speed = kmh / 72;
            TrainImpact.sweep(train, level);
        } finally {
            train.speed = previous;
            car.nonDamageTicks = cooldown;
        }
        require(!victim.isAlive(), mob + " survived " + kmh + " km/h");
        LOG.info("HSR TRIAL impact {} {} km/h side {}", mob, kmh, side);
    }

    /** Exercise the real assembly/recovery paths while the test client watches the joint. */
    public void rescue(boolean join) {
        require(j && ready && !closed && stage == Stage.PARK && owner.isCreative(), "J rescue fixture");
        var car = train.carriages.get(15).anyAvailableEntity();
        require(car != null && train.carriages.size() == (join ? 16 : 17), "J rescue order");
        var result = join ? E235Formation.couple(car,owner,new ItemStack(N700S.item(1))) : E5Coupling.release(car,owner);
        require(result.consumesAction() && train.carriages.size() == (join ? 17 : 16)
                && E5Coupling.linked(car.getCarriage()) == join, "J rescue " + join);
        LOG.info("N700S TRIAL rescue linked={} length={} speed limit={}",join,train.carriages.size(),TrainTraction.view(train).nominalSpeed()*72);
    }

    public boolean build() {
        try {
            if (ready) {
                if (!closed) charge();
                return true;
            }
            require(!closed && ++buildTicks <= 800, "build timeout");
            if (fed) charge();
            if (level.getGameTime() < waitUntil) return false;
            if (nextRail <= NORTH) {
                var track = (slab ? net.createtraincontrol.power.SlabTrack.BLOCK.get().defaultBlockState()
                    : AllBlocks.TRACK.getDefaultState()).setValue(TrackBlock.SHAPE, TrackShape.ZO);
                for (int i = 0; i < 32 && nextRail <= NORTH; ++i, ++nextRail) {
                    BlockPos rail = first.north(nextRail);
                    pin(rail);
                    require(level.isEmptyBlock(rail), "occupied rail " + rail);
                    level.setBlockAndUpdate(rail.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                    require(level.setBlockAndUpdate(rail, track), "rail " + rail);
                }
                // Create publishes edges after placement, including when two graphs are joined.
                if (nextRail > NORTH) {
                    LOG.info("HSR TRIAL placed {} rails of {}", NORTH + south + 1, track.getBlock());
                    waitUntil = level.getGameTime() + 30;
                }
                return false;
            }
            if (nextWire < NORTH - 1) {
                int end = Math.min(nextWire + 480, NORTH - 1);
                int count = TrackWiring.connectShinkansen(level, first.north(nextWire), first.north(end), owner, SPACING);
                require(count > 0, "Shinkansen wire " + nextWire + ".." + end);
                nextWire = end;
                return false;
            }
            if (!fed) {
                installSubstation();
                waitUntil = level.getGameTime() + 10;
                return false;
            }
            if (nextCar <= cars) {
                var previous = train == null ? null : train.carriages.getLast();
                var result = E235CarItem.place(level, first.south((nextCar - 1) * E5.PITCH), Direction.NORTH,
                        owner, new ItemStack(j ? N700S.item(nextCar) : E5.item(nextCar)), previous, 0);
                require(result.consumesAction(), "placing high speed car " + nextCar);
                if (train == null) {
                    train = Create.RAILWAYS.trains.values().stream()
                        .filter(t -> (j ? N700S.is(t) : E5.is(t)) && owner.getUUID().equals(t.owner)).findFirst().orElseThrow();
                }
                require(train.carriages.size() == nextCar && Shinkansen.car(Shinkansen.number(train.carriages.getLast())) == nextCar,
                        "formation order at car " + nextCar);
                waitUntil = level.getGameTime() + (nextCar++ == cars ? 40 : 4);
                return false;
            }
            if (train.carriages.stream().anyMatch(c -> c.anyAvailableEntity() == null)) return false;
            var state = TrainTraction.state(train);
            var view = TrainTraction.view(train);
            LOG.info("HSR TRIAL parked doubleEnded={} view={} ratedW={} nominalV={} lineV={}",
                    train.doubleEnded, view, state.ratedElectric, state.nominalVoltage, RailPower.voltage(train));
            require(train.doubleEnded && view.managed() && view.enabled() && state.assembly.valid(), "traction");
            if (j) {
                require(view.kilograms() == 700_000 && Math.abs(view.nominalSpeed()*72 - 285) < .1
                        && Math.abs(state.ratedElectric - 17_080_000) < 1, "Tokaido ratings");
                require(state.nominalVoltage == 25_000 && E235Power.energized(train), "25 kV 60 Hz");
                require(E235Power.raised(train,4) && E235Power.raised(train,11), "5 and 12 raised");
                require(E235Power.setCar(train,owner,5,false) && E235Power.raised(train,11)
                        && RailPower.voltage(train) > 24_000, "independent TPS305 on 12");
                require(E235Power.setCar(train,owner,12,false) && !E235Power.energized(train), "no collectors");
                require(E235Power.setCar(train,owner,5,true) && E235Power.setCar(train,owner,12,true)
                        && RailPower.voltage(train) > 24_000, "25 kV restored");
                train.carriages.getFirst().leadingBogey().bogeyData.putBoolean(N700S.SANYO,true);
                E235Formation.refresh(level,train);
                require(Math.abs(TrainTraction.view(train).nominalSpeed()*72 - 300) < .1, "Sanyo rating");
                LOG.info("N700S TRIAL 16 cars, 700t model, 17.08MW, 285/300, 5/12, AC25 kV 60 Hz.");
                ready = true;
                return true;
            }
            require(Math.abs(view.nominalSpeed() * 72 - 320) < .1 && Math.abs(state.ratedElectric - 9_600_000) < 1
                    && view.kilograms() == 453_500,
                    "traction ratings");
            require(state.nominalVoltage == 25_000 && E235Power.energized(train), "25 kV AC supply");
            require(E235Power.setCar(train, owner, 3, true) && E235Power.raised(train, 2)
                    && !E235Power.raised(train, 6) && RailPower.voltage(train) > 24_000, "collector 3");
            require(E235Power.setCar(train, owner, 7, true) && E235Power.raised(train, 6)
                    && !E235Power.raised(train, 2) && RailPower.voltage(train) > 24_000, "collector 7");
            ready = true;
            LOG.info("HSR TRIAL ready. Cars 1..10, collectors 3 and 7, Shinkansen wire spacing {}, 25 kV AC", SPACING);
            return true;
        } catch (RuntimeException ex) {
            close();
            throw ex;
        }
    }

    private void pin(BlockPos pos) {
        var chunk = new ChunkPos(pos);
        if (!level.getForcedChunks().contains(chunk.toLong()) && level.setChunkForced(chunk.x, chunk.z, true)) {
            forced.add(chunk);
        }
    }

    private void installSubstation() {
        pin(substation);
        require(level.isEmptyBlock(substation), "occupied substation");
        level.setBlockAndUpdate(substation.below(), Blocks.SMOOTH_STONE.defaultBlockState());
        require(level.setBlockAndUpdate(substation, RailBlocks.SUBSTATION.get().defaultBlockState()), "substation");
        var hit = new BlockHitResult(Vec3.atCenterOf(substation), Direction.UP, substation, false);
        boolean sneaking = owner.isShiftKeyDown();
        try {
            owner.setShiftKeyDown(true);
            for (int i = 0; i < (j ? 4 : 3); ++i) {
                level.getBlockState(substation).useWithoutItem(level, owner, hit);
            }
        } finally {
            owner.setShiftKeyDown(sneaking);
        }
        for (int i = 0; i < 10; ++i) charge();
        require(RailPower.connectFeeder(level, substation, tap), "feeder");
        fed = true;
    }

    private void charge() {
        var port = level.getCapability(Capabilities.EnergyStorage.BLOCK, substation, Direction.WEST);
        require(port != null, "substation FE port");
        port.receiveEnergy(50_000, false);
    }

    public boolean drive() {
        if (stage == Stage.DONE) return true;
        try {
            require(ready && !closed && ++driveTicks <= MAX_TICKS, "drive timeout");
            charge();
            require(!train.derailed && train.carriages.size() == cars && train.graph != null, "train integrity");
            long now = level.getGameTime();
            if (stage == Stage.PARK) {
                owner.stopRiding();
                require(owner.isCreative(), "driver must be in creative mode");
                E235Interaction.secureConsist(train, now, true);
                cab = train.carriages.getFirst().anyAvailableEntity();
                require(cab != null, "front cab");
                var car = cab.getContraption();
                desk = E235Layout.controlPosition(car);
                Vec3 seat = cab.toGlobalVector(E235Layout.seatCushion(car, car.getSeats().getLast()), 1);
                owner.teleportTo(level, seat.x, seat.y, seat.z, 180f, 5f);
                stage = Stage.BOARD;
                waitUntil = now + 20;
                return false;
            }
            if (stage == Stage.BOARD) {
                if (now < waitUntil || E235Interaction.interlocked(train, now)) return false;
                cab.addSittingPassenger(owner, cab.getContraption().getSeats().size() - 1);
                require(owner.getVehicle() == cab && cab.startControlling(desk, owner), "cab seat and controls");
                cab.setControllingPlayer(owner.getUUID());
                stage = Stage.RELEASE;
                waitUntil = now + 35;
                input(0);
                return false;
            }
            require(owner.getVehicle() == cab && TrainMascon.facing(train) == 1, "front cab driver");
            require(first.getZ() - z() < NORTH - 50, "end of test track");
            if (stage == Stage.RELEASE) {
                if (now < waitUntil) {
                    input(0);
                    return false;
                }
                require(Math.abs(kmh()) < .01, "standing start");
                begin(Stage.START);
                input(5);
                return false;
            }
            double speed = kmh();
            if (stage != Stage.ISOLATE && stage != Stage.REPOWER) sample();
            switch (stage) {
                case START -> {
                    if (speed >= 15) {
                        finish();
                        require(travel() > 1 && peakKw > 0, "powered departure");
                        seed(Stage.APPROACH, 299);
                    }
                    input(5);
                }
                case APPROACH -> {
                    if (speed < (j ? 299.999 : 300)) {
                        require(travel() < 950, "failed to accelerate through 300");
                        input(5);
                    } else {
                        finish();
                        begin(Stage.CRUISE);
                        input(j ? 5 : 4);
                    }
                }
                case CRUISE -> {
                    if (travel() >= 1000) {
                        finish();
                        require(minSpeed >= 299.5 && maxSpeed <= 300.5 && Math.abs(meanKmh() - 300) < 1,
                                "300 km/h cruise over 1 km");
                        begin(Stage.WEAK);
                        input(1);
                    } else {
                        input(j || speed < 300 ? 5 : speed > 300.15 ? 0 : 4);
                    }
                }
                case WEAK -> {
                    if (samples >= 40) {
                        finish();
                        require(speed < startKmh - .35, "P1 cannot hold 300 km/h");
                        seed(Stage.FAST, j ? 299.7 : 319.7);
                        input(5);
                    } else {
                        input(1);
                    }
                }
                case FAST -> {
                    if (speed >= (j ? 299.999 : 319.999)) ++topTicks;
                    if (topTicks >= 65 || first.getZ() - z() > NORTH - 390) {
                        finish();
                        require(Math.abs(maxSpeed - (j ? 300 : 320)) <= .001, "rated speed under power");
                        begin(Stage.BRAKE);
                        input(-8);
                    } else {
                        input(5);
                    }
                }
                case BRAKE -> {
                    if (samples >= 60) {
                        finish();
                        require(speed < startKmh - 1, "high speed service braking");
                        seed(Stage.STOP, 15);
                    }
                    input(-8);
                }
                case STOP -> {
                    if (speed > .001) {
                        input(-8);
                    } else {
                        finish();
                        require(travel() > 1 && Math.abs(speed) <= .001, "low speed service stop");
                        if (!j) return completed();
                        require(E235Power.setCar(train,owner,5,false) && E235Power.setCar(train,owner,12,false)
                            && !E235Power.energized(train), "isolate both shoes for evacuation test");
                        input(0);
                        stage = Stage.ISOLATE;
                        waitUntil = now + 30;
                    }
                }
                case ISOLATE -> {
                    input(0);
                    if (now >= waitUntil) {
                        level.getServer().getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "n700s battery on");
                        require(N700S.batteryRunning(train), "activate the N700S pack using the driver's command");
                        begin(Stage.BATTERY);
                        input(5);
                    }
                }
                case BATTERY -> {
                    require(maxSpeed <= N700S.BATTERY_KMH + .01 && !E235Power.energized(train), "battery envelope");
                    if (samples >= 310) {
                        finish();
                        require(travel() > 20 && maxSpeed > 5 && N700S.batteryCharge(train) < .99999, "battery movement and draw");
                        begin(Stage.HALT);
                        input(-8);
                    } else input(5);
                }
                case HALT -> {
                    if (speed > .001) input(-8);
                    else {
                        finish();
                        input(0);
                        require(E235Power.setCar(train,owner,5,true) && E235Power.setCar(train,owner,12,true), "raise collectors");
                        stage = Stage.REPOWER;
                        waitUntil = now + 20;
                    }
                }
                case REPOWER -> {
                    input(0);
                    if (now >= waitUntil) {
                        require(E235Power.energized(train) && !N700S.batteryRunning(train), "automatic restoration");
                        LOG.info("N700S TRIAL restoration at {} V, remaining fraction {}", RailPower.voltage(train), N700S.batteryCharge(train));
                        return completed();
                    }
                }
                default -> throw new IllegalStateException("Unexpected E5 trial stage " + stage);
            }
            return false;
        } catch (RuntimeException ex) {
            close();
            throw ex;
        }
    }

    private boolean completed() {
        stage = Stage.DONE;
        close();
        LOG.info("HSR TRIAL PASS. Separate measured segments with explicit initial speeds.");
        return true;
    }

    private void input(int notch) {
        TrainMascon.receive(owner, new MasconInputPacket(cab.getId(), desk, notch, 1, false, ++sequence, false));
        var session = TrainMascon.session(train);
        require(session != null && session.notch() == notch && !session.failsafe(), "mascon input " + notch);
        var protection = TrainTraction.state(train).protection;
        int ats = !protection.guarded() ? 0 : protection.braking() ? 2 : 1;
        hud = new HudReading(cab.getId(), session.notch(), ats, protection.pattern() * 72, TrainTraction.view(train));
    }

    private double kmh() { return train.speed * 72; }
    private double z() { return train.carriages.getFirst().getLeadingPoint().getPosition(train.graph).z; }
    private double travel() { return startZ - z(); }
    private double meanKmh() { return travel() * 72 / samples; }

    private void seed(Stage next, double speed) {
        LOG.info("HSR TRIAL {} separate initial velocity set to {} km/h", next, speed);
        train.speed = speed / 72;
        begin(next);
    }

    private void begin(Stage next) {
        startTick = level.getGameTime();
        startTime = System.nanoTime();
        startZ = z();
        minSpeed = maxSpeed = startKmh = kmh();
        minVolts = Double.POSITIVE_INFINITY;
        peakKw = peakBattery = peakLine = 0;
        samples = 0;
        stage = next;
    }

    private void sample() {
        long[] times = level.getServer().getTickTimesNanos();
        tickNanos[samples++] = times[Math.floorMod(level.getServer().getTickCount() - 1, times.length)];
        require(samples == level.getGameTime() - startTick, "missing server tick");
        var state = TrainTraction.state(train);
        minSpeed = Math.min(minSpeed, kmh());
        maxSpeed = Math.max(maxSpeed, kmh());
        peakKw = Math.max(peakKw, state.electricalWatts / 1000);
        peakBattery = Math.max(peakBattery, state.brakes.recoveredWatts() / 1000);
        peakLine = Math.max(peakLine, state.brakes.lineReturnWatts() / 1000);
        minVolts = Math.min(minVolts, state.voltage);
        if (stage != Stage.BATTERY && stage != Stage.HALT)
            require(minVolts > 20_000 && state.nominalVoltage == 25_000, "AC supply interrupted");
        if (samples % 100 == 0) {
            LOG.info("HSR TRIAL {} tick {} km/h {} travelled {} m", stage, samples, kmh(), travel());
        }
    }

    private void finish() {
        double seconds = (System.nanoTime() - startTime) / 1e9;
        Arrays.sort(tickNanos, 0, samples);
        double p95 = tickNanos[(int)Math.ceil(samples * .95) - 1] / 1e6;
        LOG.info(String.format(Locale.ROOT,
                "HSR TRIAL %s %.3f->%.3f km/h min=%.3f max=%.3f distance=%.3f m ticks=%d"
                + " sim=%.3f s wall=%.3f s mean=%.3f km/h real=%.3f km/h p95=%.2f ms/t"
                + " Vmin=%.1f kWpeak=%.1f lineRegenPeak=%.1f kW batteryPeak=%.1f kW",
                stage, startKmh, kmh(), minSpeed, maxSpeed, travel(), samples, samples / 20d,
                seconds, meanKmh(), travel() * 3.6 / seconds, p95, minVolts, peakKw, peakLine, peakBattery));
    }

    private void require(boolean value, String condition) {
        if (value) return;
        LOG.error("HSR TRIAL FAILED {} {} build={} drive={} speed={} waiting={} view={}", stage, condition,
                buildTicks, driveTicks, train == null ? null : kmh(), train == null ? null : train.carriageWaitingForChunks,
                train == null ? null : TrainTraction.view(train));
        throw new IllegalStateException("E5 trial " + stage + " failed: " + condition);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        hud = null;
        if (cab != null) {
            TrainMascon.remove(train.id);
            cab.setControllingPlayer(null);
            if (owner.getVehicle() == cab) owner.stopRiding();
        }
        for (var chunk : forced) level.setChunkForced(chunk.x, chunk.z, false);
        forced.clear();
    }
}
