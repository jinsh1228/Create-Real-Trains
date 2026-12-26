package net.createrealtrain.integration;

import java.util.Objects;
import java.util.UUID;

/** One station clock for the whole train. Timings in game ticks, independent of the renderer and wall clock. */
final class TrainVisionCycle {
    enum Stage { RUNNING, ARRIVING, STOPPED }
    enum Content { WIDE, CLOSE, LINEAR, TRANSFER, DOORS, PLATFORM, NOTICE, INFORMATION }
    enum Language { JAPANESE, KANA, ENGLISH }
    enum Side { HERE, OPPOSITE, BOTH, UNKNOWN }

    private UUID focus;
    private Stage stage = Stage.RUNNING;
    private long since = -1;

    // Reset on a real change of station or motion. Falling speed on final braking must not undo "Arriving at".
    void update(long tick, UUID station, boolean stopped, double distance, double speedPerTick) {
        if (since < 0 || tick < since || !Objects.equals(focus, station) || stopped != (stage == Stage.STOPPED)) {
            focus = station;
            stage = stopped ? Stage.STOPPED : Stage.RUNNING;
            since = tick;
        }
        if (station == null || stage != Stage.RUNNING || distance < 0) return;
        // Leave time for "Next" on short Minecraft legs. On full-length legs allow a door and a transfer cycle.
        double seconds = speedPerTick > .002 ? distance / (20 * speedPerTick) : Double.POSITIVE_INFINITY;
        if (distance <= 55 || seconds <= 12 || tick - since >= 240 && seconds <= 26) {
            stage = Stage.ARRIVING;
            since = tick;
        }
    }

    boolean approaching() { return stage == Stage.ARRIVING; }
    long since() { return since; }

    static Side side(String setting, boolean lookingLeft) {
        return switch (setting) {
            case "both" -> Side.BOTH;
            case "left" -> lookingLeft ? Side.HERE : Side.OPPOSITE;
            case "right" -> lookingLeft ? Side.OPPOSITE : Side.HERE;
            default -> Side.UNKNOWN;
        };
    }

    static int carNumber(int index, int length, boolean right, boolean backwards) {
        return right == backwards ? length - index : index + 1;
    }

    static Language language(long age, Stage stage, boolean kana) {
        if (stage == Stage.RUNNING && kana) return switch ((int)(age / 60 % 3)) {
            case 0 -> Language.JAPANESE;
            case 1 -> Language.KANA;
            default -> Language.ENGLISH;
        };
        return age / 60 % 2 == 0 ? Language.JAPANESE : Language.ENGLISH;
    }

    static int transferPage(long age,int connections) {
        // Three bilingual groups at most. Every group fits into a single twelve-second screen.
        int pages=Math.max(1,(connections+3)/4);
        return (int)(Math.floorMod(age,240)*pages/240);
    }

    static Content content(long age, Stage stage, Side side, boolean loop, boolean transfers, boolean stops,
                           ServiceInformation.Screen bulletin) {
        int page = (int)(age / 240 % 4);
        // Forced service bulletins and interruptions still take precedence on final approach.
        // Leave the first page of each leg for the route or transfer map. On
        // short legs a recurring delay used to replace every departure page.
        if (bulletin.visible(stage == Stage.ARRIVING || page == 0 ? 1 : page)) return Content.INFORMATION;
        if (stage == Stage.ARRIVING) {
            if (side == Side.UNKNOWN) return transfers ? Content.TRANSFER : stops ? (loop ? Content.CLOSE : Content.LINEAR) : Content.NOTICE;
            return transfers && page % 2 == 1 ? Content.PLATFORM : Content.DOORS;
        }
        if (stage == Stage.STOPPED && transfers && page % 2 == 0) return Content.TRANSFER;
        if (stage == Stage.RUNNING && page == 3) return transfers ? Content.TRANSFER : Content.NOTICE;
        if (!stops) return Content.NOTICE;
        if (!loop) return Content.LINEAR;
        return stage == Stage.STOPPED || page % 2 == 0 ? Content.WIDE : Content.CLOSE;
    }

    // Two leaves part, hold, then replay. No moving leaves on the closed side.
    static int doorFrame(long age) {
        return Math.min(7, (int)(age % 40) / 3);
    }
}
