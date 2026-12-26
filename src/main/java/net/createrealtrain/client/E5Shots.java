package net.createrealtrain.client;

import com.mojang.logging.LogUtils;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.List;
import net.createrealtrain.E5Baggage;
import net.createrealtrain.E5Trial;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E5;
import net.createrealtrain.E235Interaction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Exclusive to the fresh flat DocShots fixture. All carriage mutations run on server ticks. */
public final class E5Shots {
    private enum Phase { NEW, BUILD, PARKED, DRIVE, FINISHED, ERROR }
    private static volatile Phase phase = Phase.NEW;
    private static volatile int cruise, fast;
    private static E5Trial trial;
    private static boolean gotCruise, gotFast;
    private static volatile boolean snow;
    private static boolean slab;
    private static volatile double wheelZ;
    private static int rollTicks, photo, samples, frameRateSum;
    private static double maxRawGap, maxDisplayedGap;
    private static int joints, directionTicks;
    private static double direction, noseZ = Double.POSITIVE_INFINITY;
    private static final int[] TRIGGERS = {-91, -105, -117, -238, -399, -451, -504, -580};

    private E5Shots() {}

    private static double maxCamera, maxResidual, maxAngle;
    private static int cameraFrames;

    public static void camera(double error, double residual, CarriageContraptionEntity car, float tick) {
        if (phase != Phase.DRIVE || snow) return;
        var view = Minecraft.getInstance().gameRenderer.getMainCamera();
        var forward = car.applyRotation(new net.minecraft.world.phys.Vec3(0,0,-1),tick);
        double angle = Math.toDegrees(Math.acos(Math.clamp(
                forward.dot(new net.minecraft.world.phys.Vec3(view.getLookVector())), -1d, 1d)));
        if (angle > Math.max(30, maxAngle) || error > Math.max(.01,maxCamera))
            LogUtils.getLogger().info("E5 driver discrepancy: before={}m after={}m forwardAngle={} cameraYaw={} carYaw={} partial={}",
                    Math.sqrt(error), Math.sqrt(residual), angle, view.getYRot(), car.getViewYRot(tick), tick);
        cameraFrames++;
        maxCamera = Math.max(maxCamera, error);
        maxResidual = Math.max(maxResidual, residual);
        maxAngle = Math.max(maxAngle, angle);
    }

    public static boolean ready(boolean slabTrack) {
        if (phase == Phase.NEW) {
            slab = slabTrack;
            phase = Phase.BUILD;
            NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, E5Shots::tick);
            E5TrialHud.tick();
        }
        if (phase == Phase.ERROR) {
            Minecraft.getInstance().stop();
        }
        return phase == Phase.PARKED;
    }

    /** A short roll changes the normal OnboardSystems direction memory; no light flags are injected. */
    public static void roll(boolean reverse) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> {
            direction = reverse ? -.018 : .018;
            directionTicks = 12;
        });
    }

    public static void cover(boolean open) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> trial.train().carriages.getLast().forEachPresentEntity(
                car -> E235Interaction.setDoor(car, 12, open)));
    }

    public static void stripe(boolean purple) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayers().getFirst();
            var test = trial.train().carriages;
            var dye = new net.minecraft.world.item.ItemStack(purple
                    ? net.minecraft.world.item.Items.PURPLE_DYE : net.minecraft.world.item.Items.WET_SPONGE);
            var car = test.getLast().anyAvailableEntity();
            if (car == null || !E235Interaction.paintE5(car, player, dye)
                    || test.stream().anyMatch(c -> (net.createrealtrain.E5Stripe.finish(c) != 0) != purple)) {
                LogUtils.getLogger().error("E5 stripe check failed on test formation");
                phase = Phase.ERROR;
                return;
            }
            LogUtils.getLogger().info("E5 stripe check passed: {} cars, purple={}",test.size(),purple);
        });
    }

    public static void baggage(String action) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> {
            if (phase != Phase.PARKED || trial == null) return;
            var car = trial.train().carriages.get(1).anyAvailableEntity();
            if (car == null || E5.number(car.getContraption()) != 2) {
                LogUtils.getLogger().error("E5 baggage shot requires car 2");
                phase = Phase.ERROR;
                return;
            }
            var player = server.getPlayerList().getPlayers().getFirst();
            if ("fill".equals(action)) {
                var storage = E5Baggage.inventory(car);
                var items = List.of(Items.BLUE_CONCRETE, Items.BOOK, Items.RED_SHULKER_BOX,
                    Items.CYAN_CONCRETE, Items.BREAD, Items.YELLOW_CONCRETE,
                    Items.CLOCK, Items.GREEN_SHULKER_BOX, Items.LEATHER_BOOTS);
                for (int i = 0; i < items.size(); i++) storage.setItem(i, new ItemStack(items.get(i)));
                LogUtils.getLogger().info("E5 baggage filled {} slots on car 2", items.size());
            } else if ("open".equals(action)) {
                E5Baggage.open(car, player);
            }
        });
    }

    public static void doors(boolean open) {
        var server = Minecraft.getInstance().getSingleplayerServer();
        server.execute(() -> {
            for (var carriage : trial.train().carriages) {
                carriage.forEachPresentEntity(car -> E235Interaction.setPassengerDoors(car, open ? 255 : 0));
            }
        });
    }

    private static void measureJoints(Minecraft mc) {
        if (mc.level == null) return;
        for (var entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof CarriageContraptionEntity car) || !E5Renderer.aligned(car)) continue;
            var member = car.getCarriage();
            if (member == null || member.train == null || E5.number(car.getContraption()) == 0) continue;
            int i = member.train.carriages.indexOf(member);
            if (i == 0) {
                var nose = E235Layout.point(car.getContraption(),0,1.9,-24.45);
                noseZ = car.toGlobalVector(nose,.5f).add(E5Renderer.displayOffset(car,.5f)).z;
            }
            if (i < 1) continue;
            var mate = member.train.carriages.get(i-1).anyAvailableEntity();
            if (!E5Renderer.aligned(mate) || car.level() != mate.level()) continue;
            var a = car.toGlobalVector(E235Layout.center(car.getContraption()), .5f);
            var b = mate.toGlobalVector(E235Layout.center(mate.getContraption()), .5f);
            maxRawGap = Math.max(maxRawGap, Math.abs(a.distanceTo(b) - E5.PITCH));
            a = a.add(E5Renderer.displayOffset(car,.5f));
            b = b.add(E5Renderer.displayOffset(mate,.5f));
            double gap = Math.abs(a.distanceTo(b) - E5.PITCH);
            if (gap > Math.max(maxDisplayedGap, .01))
                LogUtils.getLogger().info("E5 joint {} gap={} m at {} {} age={}/{}",i,gap,a,b,car.tickCount,mate.tickCount);
            maxDisplayedGap = Math.max(maxDisplayedGap, gap);
            joints++;
        }
    }

    public static boolean drive(Minecraft mc, boolean snowShot) {
        if (phase == Phase.PARKED) {
            snow = snowShot;
            mc.options.hideGui = snowShot;
            phase = Phase.DRIVE;
        }
        if (phase == Phase.DRIVE && mc.getFps() > 0) {
            if (snow) measureJoints(mc);
            samples++;
            frameRateSum += mc.getFps();
        }
        if (phase == Phase.FINISHED && samples > 0) {
            LogUtils.getLogger().info("E5 client average of {} FPS readings = {}", samples, (double) frameRateSum / samples);
            if (snow) LogUtils.getLogger().info("E5 straight: {} joint samples, maximum pitch error {} m raw, {} m rendered",
                    joints, maxRawGap, maxDisplayedGap);
            if (!snow) LogUtils.getLogger().info("E5 driver camera: {} frames maxBefore={}m maxAfter={}m maxForwardAngle={}",
                    cameraFrames, Math.sqrt(maxCamera), Math.sqrt(maxResidual), maxAngle);
            samples = 0;
        }
        if (snow && photo < TRIGGERS.length
                && ((photo < 3 ? noseZ : wheelZ) <= TRIGGERS[photo] || wheelZ < -655)) {
            Screenshot.grab(mc.gameDirectory, "e5-pass-" + (++photo) + ".png", mc.getMainRenderTarget(), ignored -> {});
            LogUtils.getLogger().info("E5 snow photo {} at wheel z={}, rendered nose z={}", photo, wheelZ, noseZ);
        }
        if (!gotCruise && cruise >= 70) {
            Screenshot.grab(mc.gameDirectory, "e5-300.png", mc.getMainRenderTarget(), ignored -> {});
            gotCruise = true;
        }
        if (!gotFast && fast >= 48) {
            Screenshot.grab(mc.gameDirectory, "e5-320.png", mc.getMainRenderTarget(), ignored -> {});
            gotFast = true;
        }
        if (phase == Phase.ERROR) {
            mc.stop();
        }
        return phase == Phase.FINISHED;
    }

    private static void tick(ServerTickEvent.Post event) {
        try {
            var server = event.getServer();
            if (phase == Phase.BUILD) {
                if (trial == null) {
                    trial = new E5Trial(server.overworld(), server.getPlayerList().getPlayers().getFirst(),
                        new BlockPos(8, -60, 0), slab);
                }
                if (trial.build()) {
                    phase = Phase.PARKED;
                }
            } else if (phase == Phase.PARKED) {
                trial.build();
                if (directionTicks > 0) {
                    trial.train().speed = trial.train().targetSpeed = --directionTicks == 0 ? 0 : direction;
                }
            } else if (phase == Phase.DRIVE) {
                if (snow) {
                    // Camera-only fixture, never used for acceleration, power or speed measurements.
                    trial.build();
                    var train = trial.train();
                    if (train.derailed || train.graph == null || ++rollTicks > 300)
                        throw new IllegalStateException("E5 snow pass lost track");
                    wheelZ = train.carriages.getFirst().getLeadingPoint().getPosition(train.graph).z;
                    train.speed = train.targetSpeed = wheelZ < -685 ? 0 : 300 / 72d;
                    if (wheelZ < -685) {
                        trial.close();
                        phase = Phase.FINISHED;
                    }
                    return;
                }
                if (trial.cruising()) {
                    cruise++;
                }
                if (trial.fast()) {
                    fast++;
                }
                if (trial.drive()) {
                    trial.close();
                    phase = Phase.FINISHED;
                }
            }
        } catch (RuntimeException failure) {
            phase = Phase.ERROR;
            LogUtils.getLogger().error("E5 QA stopped", failure);
            if (trial != null) {
                trial.close();
            }
        }
    }
}
