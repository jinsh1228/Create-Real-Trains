package net.createtraincontrol.wayside;

import com.simibubi.create.content.trains.signal.SignalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class SignalPanel extends BlockEntity {
    private String label = "";
    private String[] choices = {};
    private String identifier = "";
    private int power;
    private boolean open;

    public SignalPanel(BlockPos pos, BlockState state) {
        super(Wayside.PANEL.get(), pos, state);
    }

    Kind kind() {
        return ((Module)getBlockState().getBlock()).kind;
    }

    String label() {
        return label.isBlank() ? kind().initialLabel() : label;
    }

    void setLabel(String text) {
        parse(text);
        setChanged();
        sync();
    }

    private void parse(String text) {
        String clean = text.strip().replaceAll("[\\p{Cntrl}§]", "");
        int limit = kind() == Kind.NAME ? 12 : 80;
        label = clean.substring(0, clean.offsetByCodePoints(0, Math.min(limit, clean.codePointCount(0, clean.length()))));
        int colon = kind() == Kind.YARD ? label.indexOf(':') : -1;
        identifier = colon < 0 ? "" : label.substring(0, colon).strip();
        choices = label().substring(colon + 1).split("\\|", 16);
    }

    String identifier() {
        return identifier;
    }

    String route() {
        if (!open) return "";
        if (choices.length == 0) return label();
        return choices[Math.min(Math.max(0, power - 1), choices.length - 1)].strip();
    }

    String lamps() {
        return kind().lamps(power);
    }

    static int mirror(SignalBlockEntity.SignalState signal) {
        if (signal == SignalBlockEntity.SignalState.GREEN) return 15;
        if (signal == SignalBlockEntity.SignalState.YELLOW) return 6;
        return 0;
    }

    private int input() {
        var rear = worldPosition.relative(getBlockState().getValue(Module.FACING).getOpposite());
        if (!level.hasChunkAt(rear)) return 0;
        if (kind().head() && level.getBlockEntity(rear) instanceof RouteController.Box box) {
            int value = box.aspect();
            // A shunting head has only stop and proceed.
            if (kind() == Kind.SHUNT && value > 0) return 15;
            // YY has no distinct lens combination on three- and four-aspect heads.
            return value == 2 && kind() != Kind.FIVE ? 6 : value;
        }
        if (level.getBlockEntity(rear) instanceof SignalBlockEntity signal)
            return mirror(signal.getState());
        return level.getBestNeighborSignal(worldPosition);
    }

    void refresh() {
        int next = input();
        boolean enabled = false;
        if (kind().route()) {
            var upper = level.getBlockEntity(worldPosition.above());
            if (upper instanceof SignalPanel head && head.kind().head()) {
                enabled = head.getBlockState().getValue(Module.FACING) == getBlockState().getValue(Module.FACING)
                    && head.kind().permits(head.input());
                if (enabled && next == 0 && choices.length == 3) {
                    var rear = head.worldPosition.relative(head.getBlockState().getValue(Module.FACING).getOpposite());
                    if (level.hasChunkAt(rear) && level.getBlockEntity(rear) instanceof RouteController.Box box) {
                        var gate = box.target.getEdgePoint();
                        next = gate == null ? 0 : gate.indication();
                        enabled = next > 0;
                    }
                }
            } else {
                enabled = next > 0;
            }
        }
        if (power == next && enabled == open) return;
        power = next;
        open = enabled;
        sync();
    }

    private void sync() {
        if (level != null && !level.isClientSide)
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!label.isEmpty()) tag.putString("Label", label);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        parse(tag.getString("Label"));
        power = Math.clamp(tag.getInt("AspectPower"), 0, 15);
        open = tag.getBoolean("RouteOpen");
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag = saveWithoutMetadata(registries);
        tag.putInt("AspectPower", power);
        tag.putBoolean("RouteOpen", open);
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
