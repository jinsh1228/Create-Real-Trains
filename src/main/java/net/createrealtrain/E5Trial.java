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
    private static final int SOUTH = 336;
    private static final int SPACING = 40;
    private static final int MAX_TICKS = 1800;
    private final ServerLevel level;
    private final ServerPlayer owner;
    private final boolean slab;
    private final BlockPos first, tap, substation;
    private final List<ChunkPos> forced = new ArrayList<>();
    private final long[] tickNanos = new long[MAX_TICKS];
    private int nextRail = -SOUTH, nextWire = -SOUTH + 1, nextCar = 1;
    private int buildTicks, driveTicks;
    private long waitUntil;
    private boolean ready, closed, fed;
    private Train train;
    private CarriageContraptionEntity cab;
    private BlockPos desk;
    private long sequence;
    private enum Stage { PARK, BOARD, RELEASE, START, APPROACH, CRUISE, WEAK, FAST, BRAKE, STOP, DONE }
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
                    LOG.info("E5 TRIAL placed {} rails of {}", NORTH + SOUTH + 1, track.getBlock());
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
            if (nextCar <= 10) {
                var previous = train == null ? null : train.carriages.getLast();
                var result = E235CarItem.place(level, first.south((nextCar - 1) * E5.PITCH), Direction.NORTH,
                        owner, new ItemStack(E5.item(nextCar)), previous, 0);
                require(result.consumesAction(), "placing E5 car " + nextCar);
                if (train == null) {
                    train = Create.RAILWAYS.trains.values().stream()
                        .filter(t -> E5.is(t) && owner.getUUID().equals(t.owner)).findFirst().orElseThrow();
                }
                require(train.carriages.size() == nextCar && E5.number(train.carriages.getLast()) == nextCar,
                        "formation order at car " + nextCar);
                waitUntil = level.getGameTime() + (nextCar++ == 10 ? 40 : 4);
                return false;
            }
            if (train.carriages.stream().anyMatch(c -> c.anyAvailableEntity() == null)) return false;
            var state = TrainTraction.state(train);
            var view = TrainTraction.view(train);
            LOG.info("E5 TRIAL parked doubleEnded={} view={} ratedW={} nominalV={} lineV={}",
                    train.doubleEnded, view, state.ratedElectric, state.nominalVoltage, RailPower.voltage(train));
            require(train.doubleEnded && view.managed() && view.enabled() && state.assembly.valid(), "traction");
            require(Math.abs(view.nominalSpeed() * 72 - 320) < .1 && Math.abs(state.ratedElectric - 9_600_000) < 1
                    && view.kilograms() == 453_500,
                    "traction ratings");
            require(state.nominalVoltage == 25_000 && E235Power.energized(train), "25 kV AC supply");
            require(E235Power.setCar(train, owner, 3, true) && E235Power.raised(train, 2)
                    && !E235Power.raised(train, 6) && RailPower.voltage(train) > 24_000, "collector 3");
            require(E235Power.setCar(train, owner, 7, true) && E235Power.raised(train, 6)
                    && !E235Power.raised(train, 2) && RailPower.voltage(train) > 24_000, "collector 7");
            ready = true;
            LOG.info("E5 TRIAL ready. Cars 1..10, collectors 3 and 7, Shinkansen wire spacing {}, 25 kV AC", SPACING);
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
            for (int i = 0; i < 3; ++i) {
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
            require(!train.derailed && train.carriages.size() == 10 && train.graph != null, "train integrity");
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
            sample();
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
                    if (speed < 300) {
                        require(travel() < 950, "failed to accelerate through 300");
                        input(5);
                    } else {
                        finish();
                        begin(Stage.CRUISE);
                        input(4);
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
                        input(speed < 300 ? 5 : speed > 300.15 ? 0 : 4);
                    }
                }
                case WEAK -> {
                    if (samples >= 40) {
                        finish();
                        require(speed < startKmh - .35, "P1 cannot hold 300 km/h");
                        seed(Stage.FAST, 319.7);
                        input(5);
                    } else {
                        input(1);
                    }
                }
                case FAST -> {
                    if (speed >= 319.999) ++topTicks;
                    if (topTicks >= 65 || first.getZ() - z() > NORTH - 390) {
                        finish();
                        require(maxSpeed >= 319.999 && maxSpeed < 320.001, "320 km/h under power");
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
                        stage = Stage.DONE;
                        close();
                        LOG.info("E5 TRIAL PASS. Separate measured segments with explicit initial speeds.");
                        return true;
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
        LOG.info("E5 TRIAL {} separate initial velocity set to {} km/h", next, speed);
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
        require(minVolts > 20_000 && state.nominalVoltage == 25_000, "AC supply interrupted");
        if (samples % 100 == 0) {
            LOG.info("E5 TRIAL {} tick {} km/h {} travelled {} m", stage, samples, kmh(), travel());
        }
    }

    private void finish() {
        double seconds = (System.nanoTime() - startTime) / 1e9;
        Arrays.sort(tickNanos, 0, samples);
        double p95 = tickNanos[(int)Math.ceil(samples * .95) - 1] / 1e6;
        LOG.info(String.format(Locale.ROOT,
                "E5 TRIAL %s %.3f->%.3f km/h min=%.3f max=%.3f distance=%.3f m ticks=%d"
                + " sim=%.3f s wall=%.3f s mean=%.3f km/h real=%.3f km/h p95=%.2f ms/t"
                + " Vmin=%.1f kWpeak=%.1f lineRegenPeak=%.1f kW batteryPeak=%.1f kW",
                stage, startKmh, kmh(), minSpeed, maxSpeed, travel(), samples, samples / 20d,
                seconds, meanKmh(), travel() * 3.6 / seconds, p95, minVolts, peakKw, peakLine, peakBattery));
    }

    private void require(boolean value, String condition) {
        if (value) return;
        LOG.error("E5 TRIAL FAILED {} {} build={} drive={} speed={} waiting={} view={}", stage, condition,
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
