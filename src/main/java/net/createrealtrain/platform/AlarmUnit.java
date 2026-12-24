package net.createrealtrain.platform;

import java.util.UUID;
import net.createrealtrain.E235Sounds;
import net.createtraincontrol.announce.audio.AudioPackets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

final class AlarmUnit extends BlockEntity {
    private UUID station;
    private boolean pressed;
    private boolean firstTick = true;
    int retrySound;
    AlarmUnit(BlockPos pos, BlockState state) { super(PlatformAlarm.TYPE.get(),pos,state); }

    boolean bind(ServerLevel level, UUID id) {
        if (pressed || getBlockState().getValue(AlarmBlock.ACTIVE)) return false;
        station = id;
        setChanged();
        update(level);
        return true;
    }
    boolean signal() { return getBlockState().is(PlatformAlarm.SIGNAL.get()); }
    private boolean input(ServerLevel world) {
        var rear = getBlockState().getValue(AlarmBlock.FACE).getOpposite();
        return world.getSignal(worldPosition.relative(rear),rear) > 0;
    }

    void interact(ServerPlayer player, boolean reset) {
        ServerLevel level = player.serverLevel();
        if (!level.mayInteract(player,worldPosition)) return;
        var point = PlatformAlarm.find(level, station);
        if (signal()) {
            if (point == null) PlatformAlarm.message(player, "select");
            else PlatformAlarm.message(player,"linked",point.name);
            return;
        }
        if (reset && !AudioPackets.mayEdit(player)) { PlatformAlarm.message(player,"permission"); return; }
        if (reset && input(level)) { PlatformAlarm.message(player,"powered"); return; }
        latch(level,!reset);
        if (point == null) PlatformAlarm.message(player, "local");
        else PlatformAlarm.message(player, !reset ? "pressed" : AlarmState.stations().contains(station) ? "other" : "reset",point.name);
    }

    void latch(ServerLevel world, boolean value) {
        if (signal() || pressed == value) return;
        pressed = value;
        setChanged();
        AlarmState.get(world.getServer()).set(world,worldPosition,value ? station : null);
        update(world);
    }

    static boolean flash(long tick) { return Math.floorMod(tick,24) < 12; }

    void tick(ServerLevel world) {
        if (firstTick) {
            firstTick = false;
            if (!signal()) AlarmState.get(world.getServer()).set(world,worldPosition,pressed ? station : null);
            update(world);
        } else if (signal()) update(world);
    }
    void update(ServerLevel world) {
        var state = getBlockState();
        boolean lamp = signal();
        if (!lamp && !pressed && input(world)) { latch(world,true); return; }
        boolean on = lamp ? (station == null ? input(world) : AlarmState.stations().contains(station)) : pressed;
        boolean lit = on && (!lamp || flash(world.getGameTime()));
        if (state.getValue(AlarmBlock.ACTIVE) == on && state.getValue(AlarmBlock.LIT) == lit) return;
        boolean change = state.getValue(AlarmBlock.ACTIVE) != on;
        world.setBlock(worldPosition,state.setValue(AlarmBlock.ACTIVE,on).setValue(AlarmBlock.LIT,lit),change ? 3 : 2);
        if (change && lamp && !on)
            world.playSound(null,worldPosition,E235Sounds.PLATFORM_SOS_END.get(),SoundSource.BLOCKS,.72f,1f);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag,registries);
        if (station != null) tag.putUUID("Platform",station);
        tag.putBoolean("Pressed",pressed);
    }
    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag,registries);
        station = tag.hasUUID("Platform") ? tag.getUUID("Platform") : null;
        pressed = tag.getBoolean("Pressed");
        firstTick = true;
    }
}
