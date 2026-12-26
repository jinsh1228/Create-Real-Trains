package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.WeakHashMap;
import net.createrealtrain.E235Sounds;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.network.FriendlyByteBuf;

/** Server-side bulletin state. One update per consist, independent of the number of panels and cars. */
public final class ServiceInformation {
    public enum Kind { NORMAL, SIGNAL, INTERRUPTED, POWER, DELAY, SUSPEND, RESUME }
    enum Phase { ROTATE, JAPANESE, ENGLISH }
    enum Cause {
        UNKNOWN("",""), SIGNAL("信号トラブル","Signal trouble"),
        TRACK("線路支障","Track obstruction"), CONGESTION("列車詰まり","Train congestion"),
        TURNBACK("折返し列車の遅れ","Late incoming train"),
        DWELL("停車時間の延長","Extended station stop"),
        WAITING("信号待ち","Waiting for a signal"), STALLED("列車の停止","Stopped train");
        final String ja,en;
        Cause(String ja,String en) { this.ja=ja; this.en=en; }
        static Cause from(String key) {
            return switch(key) {
                case "signal_malfunction" -> SIGNAL;
                case "signal" -> WAITING;
                case "broken_track" -> TRACK;
                case "stalled" -> STALLED;
                case "platform_occupied","train_ahead","priority_other_train" -> CONGESTION;
                case "previous_journey" -> TURNBACK;
                case "extended_stop" -> DWELL;
                default -> UNKNOWN;
            };
        }
    }
    record Bulletin(Kind kind, String line, int minutes, Cause cause) {
        Bulletin(Kind kind,String line,int minutes) { this(kind,line,minutes,Cause.UNKNOWN); }

        Bulletin localized(StationNames names) {
            if (line.isBlank()) return this;
            var pair=DestinationNames.line(names,line);
            return new Bulletin(kind,pair.en().isBlank()?pair.ja():pair.ja()+"|"+pair.en(),minutes,cause);
        }

        String delayText(String name) {
            String reason=cause==Cause.UNKNOWN ? "" : cause.ja+"の影響で、";
            String subject=line.isBlank() ? "この電車" : name;
            String amount=minutes==0 ? "" : "約"+minutes+"分の";
            return subject+"は、"+reason+(line.isBlank() ? "" : "一部列車に")+amount+"遅れがでています。";
        }

        String title(boolean english) {
            return switch (kind) {
                case SIGNAL -> english ? "Temporarily stopped" : "一時停車中";
                case POWER -> english ? "On emergency power" : "非常用電源で給電中";
                case INTERRUPTED, SUSPEND -> english ? "Service suspended" : "運転見合わせ";
                case DELAY -> english ? (minutes==0 ? "Delayed" : "Delayed by about " + minutes + " min") : "遅延";
                case RESUME -> english ? "Service resumed" : "運転再開";
                case NORMAL -> "";
            };
        }

        String route(String fallback, boolean english) {
            if (line.isBlank()) return fallback.isBlank() ? (english ? "This train" : "この電車") : fallback;
            int sep = line.indexOf('|');
            if (sep < 0) return DestinationNames.line(null,line).text(english);
            return english ? line.substring(sep + 1).strip() : line.substring(0, sep).strip();
        }
    }

    record Screen(Bulletin bulletin, Phase phase) {
        boolean visible(int page) {
            return phase != Phase.ROTATE || bulletin.kind == Kind.INTERRUPTED
                || bulletin.kind != Kind.NORMAL && page % 2 == 0;
        }
        boolean english(boolean rotation) {
            return phase == Phase.ROTATE ? rotation : phase == Phase.ENGLISH;
        }
        void write(FriendlyByteBuf buf) {
            buf.writeEnum(bulletin.kind);
            if (bulletin.kind != Kind.NORMAL) {
                buf.writeUtf(bulletin.line, 241);
                buf.writeVarInt(bulletin.minutes);
                buf.writeEnum(bulletin.cause);
                buf.writeEnum(phase);
            }
        }
        static Screen read(FriendlyByteBuf buf) {
            Kind kind = buf.readEnum(Kind.class);
            return kind == Kind.NORMAL ? OFF :
                new Screen(new Bulletin(kind, buf.readUtf(241), buf.readVarInt(),buf.readEnum(Cause.class)), buf.readEnum(Phase.class));
        }
    }
    record Update(Screen screen, boolean chime) {}
    private static final int PAGE = 70, SIGNAL_WAIT = 100, CUE = 45;
    private static final Map<Train, ServiceInformation> TRAINS = new WeakHashMap<>();
    static final Bulletin NONE = new Bulletin(Kind.NORMAL, "", 0);
    static final Screen OFF = new Screen(NONE, Phase.ROTATE);

    private Bulletin manual = NONE;
    private Bulletin lastManual = NONE;
    private Bulletin active = NONE;
    private boolean automatic;
    private long signalSince = -1, received, nextCue;

    private static ServiceInformation of(Train train) {
        return TRAINS.computeIfAbsent(train, t -> new ServiceInformation());
    }

    public static void publish(Train train, Kind kind, String line, int minutes) {
        of(train).receive(new Bulletin(kind, line, minutes));
    }

    void receive(Bulletin bulletin) {
        manual = bulletin;
        if (bulletin.kind == Kind.NORMAL) lastManual = NONE;
    }

    static Screen tick(Train train, long tick, Kind local, boolean available, Bulletin network, StationNames names,
                       boolean arriving) {
        var state=of(train);
        var update = state.advance(tick, local, available,network);
        if (update.chime) E235Sounds.playInside(train, E235Sounds.INFO_UPDATE, .68f);
        var screen=state.forDisplay(update.screen,arriving);
        return screen.bulletin.line.isBlank() ? screen : new Screen(screen.bulletin.localized(names),screen.phase);
    }

    // A timetable delay discovered on approach (including when reloading a save)
    // must not take the entire door animation. Keep the original notification clock.
    Screen forDisplay(Screen screen, boolean arriving) {
        return arriving && automatic && screen.bulletin.kind == Kind.DELAY && screen.phase != Phase.ROTATE
            ? new Screen(screen.bulletin,Phase.ROTATE) : screen;
    }

    Update advance(long tick, Kind local, boolean available) {
        return advance(tick,local,available,NONE);
    }

    Update advance(long tick, Kind local, boolean available, Bulletin network) {
        // Require a sustained signal stop. An ordinary station dwell never enters this branch.
        if (local != Kind.SIGNAL) signalSince = -1;
        else {
            if (signalSince < 0) signalSince = tick;
            if (tick - signalSince < SIGNAL_WAIT) local = Kind.NORMAL;
        }
        if (!available) return new Update(OFF, false);
        if (manual.kind == Kind.RESUME && manual.equals(active) && tick - received >= 2 * PAGE) receive(NONE);
        boolean auto=local==Kind.NORMAL && manual.kind==Kind.NORMAL && network.kind!=Kind.NORMAL;
        Bulletin current = auto ? network : local == Kind.NORMAL ? manual : new Bulletin(local, "", 0);
        // The live counter may change every few seconds. Only a different
        // incident starts another bilingual page cycle and notification.
        boolean increment=auto && automatic && current.line.equals(active.line) && current.kind==active.kind;
        boolean changed = !current.equals(active) && !increment;
        automatic=auto;
        active=current;
        // Returning from a signal stop must not announce the same other-line report again.
        boolean restored = !auto && local == Kind.NORMAL && current.equals(lastManual);
        if (local == Kind.NORMAL && !auto) lastManual = current;
        if (changed) {
            received = restored ? tick - 2 * PAGE : tick;
        }
        if (current.kind == Kind.NORMAL) return new Update(OFF, false);
        boolean chime = changed && !restored && tick >= nextCue;
        if (chime) nextCue = tick + CUE;
        long age = tick - received;
        Phase phase = age < PAGE ? Phase.JAPANESE : age < 2 * PAGE ? Phase.ENGLISH : Phase.ROTATE;
        return new Update(new Screen(active, phase), chime);
    }
}
