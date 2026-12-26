package net.createrealtrain;

import io.netty.buffer.ByteBuf;
import java.util.function.Consumer;
import com.simibubi.create.content.trains.entity.Carriage;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Timing from the E235-0 passenger-door reference, at 20 game ticks per second. */
public final class E235DoorCycle {
    public static final float UNLOCK_TICKS = 2.4f, FULL_OPEN_TICKS = 57.6f;
    public static final int CONTACT_TICKS = 52, LOCK_TICKS = 71;
    private static final int E5_OPEN_TICKS = 46;
    public static final int N700S_UNLOCK_TICKS = 62, N700S_OPEN_TICKS = 90;
    public static final int N700S_CONTACT_TICKS = 87, N700S_LOCK_TICKS = 92;
    // J9 opening: command at 2.30 s, unlock at 5.40 s, first lateral travel at 5.65 s.
    private static final int[] J_OPEN_TIMES = {67, 68, 72, 76, 80, 84, 88, N700S_OPEN_TICKS};
    private static final float[] J_OPEN_GAPS = {0, .05f, .20f, .37f, .57f, .78f, .97f, 1};
    // Kakegawa: exhaust at 12.75 s is tick zero. The values are visible gap fractions,
    // not actuator travel. The last three ticks for seating the plug are estimated.
    private static final int[] J_TICKS = {8, 23, 37, 49, 63, 71, 84};
    private static final float[] J_GAPS = {1f, .87f, .66f, .45f, .10f, .04f, 0f};
    private static final float J_PLUG = .06f;
    public static final int MANUAL_DOOR_TICKS = 9;
    public static final int AIR_OPEN_TICKS = 43, AIR_CONTACT_TICKS = 47, AIR_LOCK_TICKS = 52;
    private static final float MIN_PASSAGE = .60f / 2.25f;
    private static double passageFraction(Carriage carriage) {
        int e5 = Shinkansen.number(carriage);
        if (e5 != 0) {
            double clear = .60 / (2 * Shinkansen.doorHalf(e5) * E235Layout.COMPACT_SCALE);
            return Shinkansen.n700(e5) ? .06 + .94 * clear : clear;
        }
        if (Seibu2071.number(carriage)!=0) return .60/(2*Seibu2071.DOOR_HALF*E235Layout.COMPACT_SCALE);
        return carriage.bogeySpacing == E235Layout.BOGEY_SPACING ? MIN_PASSAGE / E235Layout.COMPACT_SCALE : MIN_PASSAGE;
    }
    static final String WAITING = "E235MovingPassages";

    public enum Drive {
        ELECTRIC(LOCK_TICKS), PNEUMATIC(AIR_LOCK_TICKS), E5(LOCK_TICKS), N700S(N700S_LOCK_TICKS);

        public final int lockTicks;

        Drive(int lockTicks) { this.lockTicks = lockTicks; }

        public boolean shinkansen() { return this == E5 || this == N700S; }

        float position(int id, boolean open, float from, float elapsed) {
            if (id < 8 && shinkansen()) {
                if (this == N700S) return open ? n700sOpening(from, elapsed) : n700sClosing(from, elapsed);
                return e5Position(open, from, elapsed);
            }
            return value(id, open, from, elapsed, this == PNEUMATIC);
        }
    }

    public static Drive drive(int key, boolean pneumatic) {
        return Shinkansen.n700(key) ? Drive.N700S : key != 0 ? Drive.E5
            : pneumatic ? Drive.PNEUMATIC : Drive.ELECTRIC;
    }

    static Drive drive(Carriage car) {
        return drive(Shinkansen.number(car), car != null && Seibu2071.number(car) != 0);
    }

    // Cubic Hermite with harmonic-mean slopes. The leaves slow before the seal;
    // a zero slope at each intermediate observation would artificially stop the door.
    private static float slope(int[] times, float[] gaps, int index) {
        if (index == 0 || index == gaps.length - 1) return 0;
        float a = (gaps[index] - gaps[index - 1]) / (times[index] - times[index - 1]);
        float b = (gaps[index + 1] - gaps[index]) / (times[index + 1] - times[index]);
        return 2 * a * b / (a + b);
    }

    private static float gap(int[] times, float[] gaps, float elapsed) {
        if (elapsed <= times[0]) return gaps[0];
        for (int i = 1; i < times.length; i++) {
            if (elapsed > times[i]) continue;
            int span = times[i] - times[i - 1];
            float u = (elapsed - times[i - 1]) / span;
            float v = 1 - u;
            return (1 + 2 * u) * v * v * gaps[i - 1] + u * u * (3 - 2 * u) * gaps[i]
                + span * u * v * (v * slope(times, gaps, i - 1) - u * slope(times, gaps, i));
        }
        return gaps[gaps.length - 1];
    }

    static float n700sOpening(float from, float elapsed) {
        if (elapsed <= N700S_UNLOCK_TICKS || from >= 1) return from;
        if (elapsed >= N700S_OPEN_TICKS) return 1;
        float unseated = Math.max(from, J_PLUG);
        if (elapsed < J_OPEN_TIMES[0]) {
            float u = (elapsed - N700S_UNLOCK_TICKS) / (J_OPEN_TIMES[0] - N700S_UNLOCK_TICKS);
            return from + (unseated - from) * u * u * (3 - 2 * u);
        }
        return unseated + (1 - unseated) * gap(J_OPEN_TIMES, J_OPEN_GAPS, elapsed);
    }

    static float n700sClosing(float from, float elapsed) {
        if (elapsed <= J_TICKS[0] || from <= 0) return from;
        if (elapsed >= N700S_CONTACT_TICKS) return 0;
        // N700S.doorTravel maps [.06, 1] to the clear opening. Retain that offset
        // even when an opening stroke is reversed before reaching its end.
        float seat = Math.min(from, J_PLUG);
        int end = J_TICKS[J_TICKS.length - 1];
        if (elapsed <= end) return seat + (from - seat) * gap(J_TICKS, J_GAPS, elapsed);
        float u = (elapsed - end) / (N700S_CONTACT_TICKS - end);
        return seat * (1 - u * u * (3 - 2 * u));
    }

    /** Renderer state. A replicated block target alone carries no evidence of a new door stroke. */
    public record Stroke(boolean open, float from, float at) {
        private static final Stroke CLOSED = new Stroke(false, 0, Float.NEGATIVE_INFINITY);
        private static final Stroke OPEN = new Stroke(true, 1, Float.NEGATIVE_INFINITY);

        public static Stroke settled(boolean open) {
            return open ? OPEN : CLOSED;
        }

        public static Stroke passenger(Stroke current, boolean target, boolean travelling) {
            if (travelling) return CLOSED;
            return current != null && current.open == target ? current : settled(target);
        }

        public float position(int id, float time, boolean pneumatic) {
            return position(id, time, pneumatic, false);
        }

        public float position(int id, float time, boolean pneumatic, boolean shinkansen) {
            return position(id, time, shinkansen ? Drive.E5 : pneumatic ? Drive.PNEUMATIC : Drive.ELECTRIC);
        }

        public float position(int id, float time, Drive drive) {
            return drive.position(id, open, from, time - at);
        }

        public boolean unlocked(float time, boolean pneumatic) {
            return unlocked(time, pneumatic ? Drive.PNEUMATIC : Drive.ELECTRIC);
        }

        public boolean unlocked(float time, Drive drive) {
            return open || time - at < drive.lockTicks;
        }

        public boolean lit(float time, boolean pneumatic) {
            return lit(time, pneumatic, false);
        }

        public boolean lit(float time, boolean pneumatic, boolean shinkansen) {
            return lit(time, shinkansen ? Drive.E5 : pneumatic ? Drive.PNEUMATIC : Drive.ELECTRIC);
        }

        public boolean lit(float time, Drive drive) {
            float elapsed = time - at;
            float duration = open ? switch (drive) {
                case N700S -> N700S_OPEN_TICKS;
                case E5 -> E5_OPEN_TICKS;
                case PNEUMATIC -> AIR_OPEN_TICKS;
                case ELECTRIC -> FULL_OPEN_TICKS;
            } : drive.lockTicks;
            return elapsed >= 0 && elapsed < duration && (int)(elapsed / 5) % 2 == 0;
        }
    }

    // Morioka U14: warning, visible slide, then seal contact. Opening timing estimated.
    static float e5Position(boolean open, float from, float elapsed) {
        float start = open ? 5 : 26;
        float end = open ? E5_OPEN_TICKS : CONTACT_TICKS;
        float t = Mth.clamp((elapsed - start) / (end - start), 0, 1);
        return Mth.lerp(t*t*(3-2*t), from, open ? 1f : 0f);
    }

    private static float position(Carriage car, int id, boolean open, float from, float elapsed) {
        return drive(car).position(id, open, from, elapsed);
    }

    public static float value(int id,boolean open,float from,float elapsed) {
        return value(id,open,from,elapsed,false);
    }

    public static float value(int id,boolean open,float from,float elapsed,boolean pneumatic) {
        if (pneumatic && id<8) {
            // The valve exhaust starts at the command. After the short reversal delay the
            // cylinder travels quickly, then the end cushion slows the last part of the stroke.
            float start=open ? 6 : 5;
            float end=open ? AIR_OPEN_TICKS : AIR_CONTACT_TICKS;
            float travel=Mth.clamp((elapsed-start)/(end-start),0,1);
            float cushioned=travel*travel*(3-2*travel);
            return Mth.lerp(cushioned,from,open ? 1f : 0f);
        }
        float delay=id<8 && open ? UNLOCK_TICKS : 0;
        float duration=id>=8 ? MANUAL_DOOR_TICKS : open ? FULL_OPEN_TICKS-delay : CONTACT_TICKS;
        float t=Mth.clamp((elapsed-delay)/duration,0,1);
        return Mth.lerp(t*t*(3-2*t),from,open ? 1f : 0f);
    }
    static int lockTicks(Carriage carriage) {
        return drive(carriage).lockTicks;
    }
    public static CompoundTag motion(Carriage carriage,int id) {
        return carriage.leadingBogey().bogeyData.getCompound("E235Door"+id);
    }
    static boolean command(Carriage carriage,int id,boolean open,long time) {
        var previous=motion(carriage,id);
        float from=previous.contains("At") ? position(carriage,id,previous.getBoolean("Open"),previous.getFloat("From"),
            time-previous.getLong("At"))
            : (open ? 0 : 1);
        var current=new CompoundTag();
        current.putLong("At",time);
        current.putFloat("From",from);
        current.putBoolean("Open",open);
        var data=carriage.leadingBogey().bogeyData;
        data.put("E235Door"+id,current);
        boolean waiting=(from>=passageFraction(carriage))!=open;
        int mask=data.getInt(WAITING);
        data.putInt(WAITING,waiting ? mask|(1<<id) : mask&~(1<<id));
        return waiting;
    }
    static boolean passageReady(Carriage carriage,int id,long time) {
        var cmd=motion(carriage,id);
        boolean open=cmd.getBoolean("Open");
        float position=position(carriage,id,open,cmd.getFloat("From"),time-cmd.getLong("At"));
        return (position>=passageFraction(carriage))==open;
    }

    /** Full state for all eight exterior passenger doors. Only the commanded bits start a new stroke and sound. */
    public record Snapshot(int entity, int open, int moving, int commanded, long at) implements CustomPacketPayload {
        static final Type<Snapshot> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains","passenger_doors"));
        static final StreamCodec<ByteBuf,Snapshot> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT,Snapshot::entity, ByteBufCodecs.VAR_INT,Snapshot::open,
            ByteBufCodecs.VAR_INT,Snapshot::moving, ByteBufCodecs.VAR_INT,Snapshot::commanded,
            ByteBufCodecs.VAR_LONG,Snapshot::at, Snapshot::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public static Consumer<Snapshot> client = event -> {};
    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(Snapshot.TYPE,Snapshot.CODEC,(packet,ctx) -> client.accept(packet));
    }
    private E235DoorCycle() {}
}
