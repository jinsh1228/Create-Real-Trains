package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.E235Layout;
import net.createrealtrain.Shinkansen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One landing gate and one independently controlled passenger door, even at a pair of adjacent car ends. */
public final class ShinkansenGate extends BlockEntity {
    public record Dock(CarriageContraptionEntity car, int door) {}
    // Simulated travel in ticks. Actual platform equipment is operated by station staff.
    public static final int OPEN_TICKS = 46, CLOSE_TICKS = 52;
    // Approximate the travel of the long Tokaido barrier in the supplied platform clip.
    public static final int J_OPEN_TICKS = 188, J_CLOSE_TICKS = 192;
    static final int RETRY_TICKS = 20;
    private boolean open, blocked, detected, powered;
    boolean powerDirty = true;
    private long changed, clearAfter;
    private float from;
    private int number, style;
    private int lastCar = -1, lastDoor = -1;

    ShinkansenGate(BlockPos pos, BlockState state) {
        super(ShinkansenGates.TYPE.get(), pos, state);
    }

    public boolean j() { return getBlockState().is(ShinkansenGates.N700S.get()); }
    public Direction facing() { return getBlockState().getValue(ShinkansenGateBlock.FACING); }
    public Direction along() { return facing().getClockWise(); }
    public Vec3 center() { return Vec3.atBottomCenterOf(worldPosition); }
    public boolean open() { return open; }
    public boolean blocked() { return blocked; }
    public boolean detected() { return detected; }
    public int carNumber() { return number; }
    public int style() { return style; }

    /** Tokaido: 0 rubber-edged pair, 1 large glazed sliding leaf, 2 stainless windowed pair. */
    public void setStyle(int style) {
        if (!j() || style < 0 || style > 2 || style == this.style || level == null || level.isClientSide
                || open || blocked || position(level.getGameTime()) != 0) return;
        this.style = style;
        sync();
    }

    void cycleStyle(Player player) {
        int before = style;
        setStyle((before + 1) % 3);
        String suffix = style == before ? "busy" : Integer.toString(style);
        player.displayClientMessage(Component.translatable("message.create_real_trains.shinkansen_gate_style_" + suffix), true);
    }

    public double half() { return 1.08; }
    public double height() { return j() ? 1.60 : 1.65; }
    public double leafHeight() { return height() - .15; }

    private int duration() {
        int ticks = j() ? (open ? J_OPEN_TICKS : J_CLOSE_TICKS) : (open ? OPEN_TICKS : CLOSE_TICKS);
        return (int) Math.ceil(ticks * (open ? 1.0 - from : from));
    }

    public double position(double time) {
        int duration = duration();
        if (duration == 0) return open ? 1 : 0;
        double t = Math.clamp((time - changed) / duration, 0, 1);
        return from + ((open ? 1 : 0) - from) * (t * t * (3 - 2 * t));
    }

    void configure(int car) {
        if (number != car) {
            number = car;
            sync();
        }
    }

    private void sync() {
        setChanged();
        if (level instanceof ServerLevel server)
            server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    private boolean signal(ServerLevel server) {
        for (int col = -1; col <= 2; col++) {
            var pos = worldPosition.relative(along(), col);
            if (!server.hasChunkAt(pos)) continue;
            if (server.hasNeighborSignal(pos) || server.hasNeighborSignal(pos.above())) return true;
        }
        return false;
    }

    private boolean occupied(ServerLevel server, Dock dock) {
        Vec3 mid = center();
        Vec3 edge = Vec3.atLowerCornerOf(along().getNormal()).scale(half() - .04);
        Vec3 normal = Vec3.atLowerCornerOf(facing().getNormal());
        // Cover the gate leaf and the gap up to the vehicle side, excluding the saloon.
        var zone = new AABB(mid.subtract(edge).subtract(normal.scale(.13)).add(0, .03, 0),
            mid.add(edge).add(normal.scale(dock == null ? .13 : .87)).add(0, height(), 0));
        return !server.getEntitiesOfClass(LivingEntity.class, zone, e -> {
            if (!e.isAlive() || e.isSpectator()) return false;
            if (dock == null) return true;
            if (e.getVehicle() == dock.car()) return false;
            var body = dock.car().getContraption();
            double lateral = dock.car().toLocalVector(e.getBoundingBox().getCenter(), 1).x - E235Layout.center(body).x;
            return Math.abs(lateral) > 2.93 * E235Layout.COMPACT_SCALE;
        }).isEmpty();
    }

    private void request(Dock dock, boolean value) {
        if (E235Layout.doorOpen(dock.car().getContraption(), dock.door()) != value)
            E235Interaction.setDoor(dock.car(), dock.door(), value);
    }

    void button(Player player) {
        if (!(level instanceof ServerLevel server)) return;
        var dock = ShinkansenGateLink.find(server, this);
        if (dock == null) {
            player.displayClientMessage(Component.translatable("message.create_real_trains.shinkansen_gate_no_train"), true);
            return;
        }
        request(dock, !E235Layout.doorOpen(dock.car().getContraption(), dock.door()));
        follow(server, dock);
    }

    void tick(ServerLevel server) {
        // Stagger independent units down the platform. No entity or train collection is retained.
        if (!powerDirty && ((server.getGameTime() + worldPosition.hashCode()) & 1) != 0) return;
        var dock = ShinkansenGateLink.find(server, this);
        boolean before = powered;
        if (powerDirty) {
            powered = signal(server);
            powerDirty = false;
        }
        if (dock == null) {
            lastCar = lastDoor = -1;
            if (open || blocked || position(server.getGameTime() - 2) > 0) protect(server, false, null);
            return;
        }
        boolean arrival = dock.car().getId() != lastCar || dock.door() != lastDoor;
        lastCar = dock.car().getId();
        lastDoor = dock.door();
        // An edge controls this single door. A held signal cannot undo a later manual closure.
        if (arrival ? powered : powered != before) request(dock, powered);
        follow(server, dock);
    }

    private void follow(ServerLevel server, Dock dock) {
        var member = dock.car().getCarriage();
        configure(Shinkansen.car(Shinkansen.number(member)));
        long now = server.getGameTime();
        boolean wanted = E235Layout.doorOpen(dock.car().getContraption(), dock.door());
        // Tokaido begins the same closing cycle. Tohoku waits for the vehicle leaves to meet.
        if (!j() && !wanted && open && !blocked) {
            var command = E235DoorCycle.motion(member, dock.door());
            long age = now - command.getLong("At");
            wanted = command.contains("At") && !command.getBoolean("Open")
                && age >= 0 && age < E235DoorCycle.CONTACT_TICKS;
        }
        protect(server, wanted, dock);
        boolean closed = !open && !blocked && position(now) == 0;
        PlatformDoors.report(member.train, now, closed);
        if (!closed) E235Interaction.holdDepartureUntil(member.train,
            open ? now + 4 : Math.max(now + 3, changed + duration()));
    }

    void protect(ServerLevel server, boolean requested, Dock dock) {
        long now = server.getGameTime();
        boolean wasBlocked = blocked, wasDetected = detected;
        detected = false;
        if (requested) {
            blocked = false;
        } else if (open || blocked || position(now - 2) > 0) {
            if (occupied(server, dock)) {
                detected = blocked = true;
                clearAfter = now + RETRY_TICKS;
            } else if (blocked && now >= clearAfter && position(now) >= 1) {
                blocked = false;
            }
        }
        boolean next = requested || blocked;
        if (next != open) {
            from = (float) position(now);
            changed = now;
            open = next;
            sync();
            ShinkansenGateLink.chime(server, this, next);
        } else if (wasBlocked != blocked || wasDetected != detected) sync();
    }

    VoxelShape shape(BlockState state) {
        int row = state.getValue(ShinkansenGateBlock.ROW);
        int column = state.getValue(ShinkansenGateBlock.SECTION) - 1;
        double amount = position(level == null ? 0 : level.getGameTime());
        var pockets = Shapes.or(interval(-1.5, -half(), column, row, 0, height()),
            interval(half(), 2.5, column, row, 0, height()));
        // Only the large-window barrier retracts to +along. The other types meet at centre.
        if (j() && style == 1) return Shapes.or(pockets, interval(-half() + 2 * half() * amount, half(), column, row, .15, leafHeight()));
        return Shapes.or(pockets, interval(-half(), -half() * amount, column, row, .15, leafHeight()),
            interval(half() * amount, half(), column, row, .15, leafHeight()));
    }

    private VoxelShape interval(double a, double b, int column, int row, double bottom, double top) {
        double lo = Math.max(0, a - column + .5), hi = Math.min(1, b - column + .5);
        double y0 = Math.max(0, bottom - row), y1 = Math.min(1, top - row);
        if (hi <= lo || y1 <= y0) return Shapes.empty();
        if (along().getAxisDirection() == Direction.AxisDirection.NEGATIVE) {
            double swap = 1 - lo;
            lo = 1 - hi;
            hi = swap;
        }
        return along().getAxis() == Direction.Axis.X
            ? Shapes.box(lo, y0, .35, hi, y1, .65) : Shapes.box(.35, y0, lo, .65, y1, hi);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putBoolean("Open", open);
        tag.putBoolean("Blocked", blocked);
        tag.putLong("Start", changed);
        tag.putLong("Retry", clearAfter);
        tag.putFloat("From", from);
        tag.putInt("Car", number);
        if (j()) tag.putInt("Style", style);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        open = tag.getBoolean("Open");
        blocked = tag.getBoolean("Blocked");
        detected = tag.getBoolean("Detected");
        changed = tag.getLong("Start");
        clearAfter = tag.getLong("Retry");
        float value = tag.getFloat("From");
        from = Float.isFinite(value) ? Math.clamp(value, 0f, 1f) : 0;
        number = Math.clamp(tag.getInt("Car"), 0, j() ? 16 : 10);
        int savedStyle = tag.getInt("Style");
        style = j() && savedStyle >= 0 && savedStyle <= 2 ? savedStyle : 0;
        powerDirty = true;
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = saveCustomOnly(registries);
        tag.putBoolean("Detected", detected);
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
