package net.createrealtrain.integration;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.createtraincontrol.announce.audio.AudioStore;
import net.neoforged.neoforge.event.server.ServerStartingEvent;

/** A catalog entry, never a wildcard broadcast. CTCS owns the stations, speakers and departure hold. */
public final class PlatformAnnouncement {
    static final String NAME = "CRT - Please stand clear of the closing doors (四国めたん).ogg";
    private static final String RESOURCE = "/assets/create_real_trains/sounds/e235_departure_metan.ogg";

    private PlatformAnnouncement() {}
    private static volatile String clipId;

    static boolean standClear(net.createtraincontrol.announce.BroadcastRule rule) {
        return rule.kind().departure() && rule.parts().size()==1 && rule.parts().getFirst().audio().equals(clipId);
    }

    public static void starting(ServerStartingEvent event) {
        var server = event.getServer();
        try (var in = PlatformAnnouncement.class.getResourceAsStream(RESOURCE)) {
            if (in == null) throw new IOException("Missing " + RESOURCE);
            byte[] bytes = in.readAllBytes();
            // CTCS stores clips by content hash. Do not rename a matching pre-existing recording.
            clipId=AudioStore.sha256(bytes);
            if (AudioStore.find(server, clipId).isPresent()) return;
            var clip = AudioStore.put(server, NAME, bytes);
            LogUtils.getLogger().info("Added CTCS platform announcement {} ({} s)", clip.name(), clip.seconds());
        } catch (IOException | IllegalArgumentException e) {
            LogUtils.getLogger().warn("Cannot install CRT platform announcement in the CTCS catalog", e);
        }
    }
}
