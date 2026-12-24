package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.time.ZoneId;

/** Observe the two cab panels and intermediate side display on the native two-stop schedule. */
final class SeasonalDisplayQa {
    private static final Vec3 END_EYE = new Vec3(.08,5.88,-22.4);
    private static final Vec3 END_DISPLAY = new Vec3(0,5.80,-17.25);
    private static final Vec3 SIDE_EYE = new Vec3(-5.95,5.62,.08);
    private static final Vec3 SIDE_DISPLAY = new Vec3(-2.60,5.58,0);
    private static final ZoneId TOKYO = ZoneId.of("Asia/Tokyo");
    private final boolean[] frames = new boolean[2];
    private boolean sideShot, stopShot, watchingSide;
    private int steadyTicks;

    void observe(Minecraft mc, CarriageContraptionEntity lead, boolean stoppedAtStation) {
        var train = lead.getCarriage().train;
        var rear = train.carriages.getLast().anyAvailableEntity();
        var coach = train.carriages.get(1).anyAvailableEntity();
        if (rear == null || coach == null) return;
        var head = OnboardClient.car(lead);
        var tail = OnboardClient.car(rear);
        var middle = OnboardClient.car(coach);
        if (tail == null || tail.state == null || head == null || head.state == null || middle == null || middle.state == null) return;
        long time = mc.level.getGameTime();
        boolean running = tail.state.flowerMonth() > 0;
        boolean side = frames[0] && frames[1] && !sideShot && running;
        if (side != watchingSide) {
            watchingSide = side;
            steadyTicks = 0;
        }
        if (steadyTicks++ % 2 == 0)
            VehicleQa.camera(mc,rear, side ? SIDE_EYE : END_EYE, side ? SIDE_DISPLAY : END_DISPLAY);
        if (OnboardDisplay.flowerPanel(head.state,2) || OnboardDisplay.flowerPanel(middle.state,2)
                || OnboardDisplay.flowerPanel(tail.state,3) || OnboardDisplay.flowerPanel(middle.state,3))
            throw new IllegalStateException("Seasonal flowers leaked onto the leading cab or a side destination display");
        if (running) {
            if (head.state.cabLights() != CabLights.HEAD || tail.state.cabLights() != CabLights.TAIL
                    || middle.state.cabLights() != CabLights.OFF
                    || tail.state.speed() <= 0 || tail.state.flowerMonth() != LocalDate.now(TOKYO).getMonthValue()
                    || !OnboardDisplay.flowerPanel(tail.state,2))
                throw new IllegalStateException("Invalid seasonal display at the moving rear cab: " + tail.state);
            long elapsed = time-tail.state.flowerSince();
            int frame = OnboardDisplay.flowerFrame(elapsed);
            if (frame != Math.floorMod(Math.max(0,elapsed)/60,2))
                throw new IllegalStateException("Flower frame changed outside the three-second interval");
            // Screenshots grab the preceding rendered frame. Stay clear of a page transition.
            if (steadyTicks > 5 && Math.floorMod(elapsed,60) >= 6 && Math.floorMod(elapsed,60) < 55) {
                if (side) {
                    if (OnboardDisplay.destinationText(tail.state,time,true).isBlank())
                        throw new IllegalStateException("Moving side destination is empty");
                    VehicleQa.shoot(mc,"moving-side-destination");
                    sideShot = true;
                } else if (!frames[frame]) {
                    VehicleQa.shoot(mc,"moving-seasonal-" + (frame == 0 ? "a" : "b"));
                    frames[frame] = true;
                }
            }
        } else if (stoppedAtStation && !stopShot && steadyTicks > 5 && tail.state.speed() < .01
                && !watchingSide && time/80%2 == 1 && Math.floorMod(time,80) >= 6) {
            if (OnboardDisplay.flowerPanel(tail.state,2) || !OnboardDisplay.destinationText(tail.state,time,false).equals(tail.state.route().terminal().ja()))
                throw new IllegalStateException("Stationary rear cab did not restore the schedule destination");
            VehicleQa.shoot(mc,"stopped-rear-destination");
            stopShot = true;
        }
    }

    void verify() {
        if (!frames[0] || !frames[1] || !sideShot || !stopShot)
            throw new IllegalStateException("Incomplete seasonal panel trial: A=" + frames[0] + ", B=" + frames[1]
                    + ", moving side=" + sideShot + ", stationary end=" + stopShot);
    }

    boolean hasStoppedPhoto() { return stopShot; }
}
