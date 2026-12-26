package net.createrealtrain;

import java.util.UUID;
import java.util.function.IntUnaryOperator;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.createtraincontrol.power.RailPower;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** Track fixtures share the same contact geometry and feeding sections as normal vehicles. */
public final class E235TestPower {
    public static final double LIVE_VOLTAGE = 1_500;
    private static UUID photoTrain;

    private E235TestPower() { }

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end) {
        return build(level, rail, start, end, false);
    }

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end, boolean highCapacity) {
        return build(level, rail, start, end, highCapacity, z -> 6);
    }

    public static BlockPos build(ServerLevel level, BlockPos rail, int start, int end, boolean highCapacity,
                                 IntUnaryOperator wireHeight) {
        return RailPower.testLine(level, rail, start, end, wireHeight, LIVE_VOLTAGE);
    }

    public static boolean voltage(ServerLevel level, BlockPos supply, double volts) {
        return RailPower.setVoltage(level, supply, volts);
    }

    /** The documentation world is opt-in. Use the ordinary placement and coupling paths. */
    public static void photoCar(ServerLevel level, net.minecraft.server.level.ServerPlayer player,
                                BlockPos rail, int index) {
        if (System.getProperty("createtraincontrol.docShots")==null) return;
        var item=new net.minecraft.world.item.ItemStack(index==1 ? E235Stock.MOTOR.get() : E235Stock.CAR.get());
        if (index==0) {
            photoTrain = null;
            E235CarItem.place(level,rail,net.minecraft.core.Direction.NORTH,player,item,null,0);
            return;
        }
        for (var train:com.simibubi.create.Create.RAILWAYS.trains.values()) {
            if (!player.getUUID().equals(train.owner) || !E235Formation.isE235(train) || train.carriages.size()!=index) continue;
            var last=train.carriages.getLast().anyAvailableEntity();
            if (last==null) continue;
            var result = E235Formation.couple(last,player,item);
            if (!result.consumesAction()) {
                com.mojang.logging.LogUtils.getLogger().warn("DOC SHOTS E235: failed to couple car {}",index+1);
                return;
            }
            if (index==2 && train.carriages.size()==3) {
                photoTrain = train.id;
                var motor=train.carriages.get(1).anyAvailableEntity();
                var strip=motor.toGlobalVector(E235Layout.point(motor.getContraption(),0,E235Power.collectorHeight(motor),CatenaryContact.HEAD),1);
                com.mojang.logging.LogUtils.getLogger().info("DOC SHOTS E235: 3 cars, strip={}, voltage={} V",
                    strip,RailPower.voltage(train));
            }
            return;
        }
    }

    /** DocShots only. A rolling take on the short straight, using Create's real bogeys and sync packets.
     * "stockRun" is the distance before the first picture, "stockSpeed" is the rolling speed in km/h. */
    public static final class PhotoRun {
        private final ResourceKey<Level> dimension;
        private final UUID owner;
        private final double trigger, speed;
        private volatile boolean ready;
        private volatile String failure;
        private Train train;
        private Vec3 start;
        private int ticks;
        private boolean ended;

        public PhotoRun(ResourceKey<Level> dimension, UUID owner, double trigger, double speedKmh) {
            if (System.getProperty("createtraincontrol.docShots") == null || !(trigger > 0 && trigger <= 9)
                    || !(speedKmh >= 4 && speedKmh <= 36)) {
                throw new IllegalArgumentException("Expected stockRun in (0,9] m and stockSpeed in [4,36] km/h");
            }
            this.dimension = dimension;
            this.owner = owner;
            this.trigger = trigger;
            speed = speedKmh / 72.0;
        }

        public boolean ready() { return ready; }
        public String failure() { return failure; }

        private Vec3 wheel() {
            return train.carriages.getFirst().getLeadingPoint().getPosition(train.graph);
        }

        public void tick(MinecraftServer server) {
            if (ended) return;
            if (train == null) {
                var staged = photoTrain == null ? null : Create.RAILWAYS.trains.get(photoTrain);
                if (staged == null || !server.isSingleplayer() || !owner.equals(staged.owner)
                        || staged.carriages.size() != 3 || staged.graph == null || staged.derailed
                        || !E235Formation.isE235(staged) || staged.navigation.destination != null) {
                    abort("no stationary, three-car stockCar fixture");
                    return;
                }
                var motor = staged.carriages.get(1).anyAvailableEntity();
                if (motor == null || motor.level() != server.getLevel(dimension) || RailPower.voltage(staged) <= 0) {
                    abort("motor car is not under live catenary");
                    return;
                }
                train = staged;
                start = wheel();
            }
            if (++ticks > 240 || train.derailed || train.graph == null || Create.RAILWAYS.trains.get(train.id) != train) {
                abort("lost track or rolling take timed out");
                return;
            }
            double moved = start.distanceTo(wheel());
            if (!ready && moved >= trigger) {
                com.mojang.logging.LogUtils.getLogger().info(
                    "DOC SHOTS E235 rolling: moved={} m, speed={} km/h, voltage={} V, wheel={}",
                    moved, train.speed * 72, RailPower.voltage(train), wheel());
                ready = true;
            }
            // Leave a margin before the rail end, even if the client stops requesting frames.
            if (moved >= 9.99) {
                stop();
                return;
            }
            train.speed = train.targetSpeed = Math.min(speed, 10 - moved);
        }

        private void abort(String reason) {
            stop();
            failure = reason;
        }

        public void stop() {
            if (ended) return;
            ended = true;
            if (train != null) {
                train.speed = train.targetSpeed = 0;
                if (train.graph != null && !train.derailed) {
                    com.mojang.logging.LogUtils.getLogger().info("DOC SHOTS E235 stopped after {} m", start.distanceTo(wheel()));
                }
            }
        }
    }
}
