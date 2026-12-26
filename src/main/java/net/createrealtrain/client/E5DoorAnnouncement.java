package net.createrealtrain.client;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.util.WeakHashMap;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235Layout;
import net.createrealtrain.integration.OnboardClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/** One PA per listener and movement, even when twenty doors report the same command. */
final class E5DoorAnnouncement {
    private static final WeakHashMap<Train, Cue> RECENT = new WeakHashMap<>();
    private static final SoundEvent OPEN = voice("opening"), CLOSE = voice("closing");

    private record Cue(long tick, boolean open, SimpleSoundInstance voice) {}

    private E5DoorAnnouncement() {}

    private static SoundEvent voice(String key) {
        return SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath(
                "create_real_trains", "e5_door_" + key + "_pa"));
    }

    static void command(CarriageContraptionEntity car, E235DoorCycle.Snapshot event) {
        var member = car.getCarriage();
        if (member == null || member.train == null || OnboardClient.supply(car) == E235Auxiliary.Supply.DARK) return;
        var mc = Minecraft.getInstance();
        var eye = car.toLocalVector(mc.gameRenderer.getMainCamera().getPosition(), 1)
                .subtract(E235Layout.center(car.getContraption()));
        boolean inside = Math.abs(eye.x) <= 2.19 && Math.abs(eye.z) <= 16 && eye.y > 1.34 && eye.y < 4.69;
        if (!inside) {
            boolean near = false;
            for (int bits = event.commanded() & 255; bits != 0; bits &= bits - 1) {
                int d = Integer.numberOfTrailingZeros(bits);
                double z = E235Layout.passengerDoorZ(car.getContraption(), d) * E235Layout.COMPACT_SCALE;
                if (eye.distanceToSqr(d < 4 ? -2.1 : 2.1, 3.3, z) < 25) near = true;
            }
            if (!near) return;
        }
        boolean opening = (event.commanded() & event.open()) != 0;
        var current = RECENT.get(member.train);
        if (current != null && event.at() >= current.tick() && event.at() - current.tick() < 24
                && current.open() == opening) return;
        var sounds = mc.getSoundManager();
        if (current != null) sounds.stop(current.voice());
        var voice = new SimpleSoundInstance((opening ? OPEN : CLOSE).getLocation(), SoundSource.VOICE,
                inside ? .79f : .39f, 1f, SoundInstance.createUnseededRandom(), false, 0,
                SoundInstance.Attenuation.NONE, 0, 0, 0, true);
        RECENT.put(member.train, new Cue(event.at(), opening, voice));
        sounds.play(voice);
    }
}
