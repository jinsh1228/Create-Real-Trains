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
    public static final int MANUAL_DOOR_TICKS = 9;
    public static final int AIR_OPEN_TICKS = 43, AIR_CONTACT_TICKS = 47, AIR_LOCK_TICKS = 52;
    private static final float MIN_PASSAGE = .60f / 2.25f;
    private static double passageFraction(Carriage carriage) {
        int e5 = E5.number(carriage);
        if (e5 != 0) {
            return .60 / (2 * E5.doorHalf(e5) * E235Layout.COMPACT_SCALE);
        }
        if (Seibu2071.number(carriage)!=0) return .60/(2*Seibu2071.DOOR_HALF*E235Layout.COMPACT_SCALE);
        return carriage.bogeySpacing == E235Layout.BOGEY_SPACING ? MIN_PASSAGE / E235Layout.COMPACT_SCALE : MIN_PASSAGE;
    }
    static final String WAITING = "E235MovingPassages";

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
            if (shinkansen && id < 8) return e5Position(open, from, time - at);
            return value(id, open, from, time - at, pneumatic);
        }

        public boolean unlocked(float time, boolean pneumatic) {
            return open || time - at < (pneumatic ? AIR_LOCK_TICKS : LOCK_TICKS);
        }

        public boolean lit(float time, boolean pneumatic) {
            return lit(time, pneumatic, false);
        }

        public boolean lit(float time, boolean pneumatic, boolean shinkansen) {
            float elapsed = time - at;
            float duration = open ? (shinkansen ? E5_OPEN_TICKS : pneumatic ? AIR_OPEN_TICKS : FULL_OPEN_TICKS)
                                  : (pneumatic ? AIR_LOCK_TICKS : LOCK_TICKS);
            return elapsed >= 0 && elapsed < duration && (int)(elapsed / 5) % 2 == 0;
        }
    }

    // Morioka U14: warning, visible slide, then seal contact. Opening timing estimated.
    static float e5Position(boolean open, float from, float elapsed) {
        float start = open ? 5 : 16;
        float end = open ? E5_OPEN_TICKS : CONTACT_TICKS;
        float t = Mth.clamp((elapsed - start) / (end - start), 0, 1);
        return Mth.lerp(t*t*(3-2*t), from, open ? 1f : 0f);
    }

    private static float position(Carriage car, int id, boolean open, float from, float elapsed) {
        return E5.number(car) != 0 && id < 8 ? e5Position(open, from, elapsed)
            : value(id, open, from, elapsed, Seibu2071.number(car) != 0);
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
        return carriage!=null && Seibu2071.number(carriage)!=0 ? AIR_LOCK_TICKS : LOCK_TICKS;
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
