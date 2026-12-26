package net.createtraincontrol.power;

import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.item.HighCapacitySpoolItem;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Server-owned options for a single stack, independent of Create's pending curve selection. */
public record CatenarySettings(boolean automatic, int spacing) {
    static final int MIN = 8, MAX = 64;
    private static final String KEY = "create_real_trains:catenary";
    private static final Map<ServerPlayer, Session> OPEN = new WeakHashMap<>();
    private static int sequence;

    public CatenarySettings {
        spacing = Math.clamp(spacing, MIN, MAX);
    }

    public static CatenarySettings read(ItemStack stack) {
        return read(stack, RailBlocks.AUTO.get(), RailBlocks.SPACING.get());
    }

    static CatenarySettings read(ItemStack stack, boolean allowed, int defaultSpacing) {
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag().getCompound(KEY);
        boolean automatic = allowed && stack.getItem() instanceof ElectricTrackItem
            && (!tag.contains("Auto", Tag.TAG_BYTE) || tag.getBoolean("Auto"));
        return new CatenarySettings(automatic, tag.contains("Spacing", Tag.TAG_INT) ? tag.getInt("Spacing") : defaultSpacing);
    }

    void write(ItemStack stack, boolean allowed, boolean reset) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, root -> {
            if (reset) {
                root.remove(KEY);
                return;
            }
            var data = new CompoundTag();
            // A locked server cannot create an override which enables automatic placement.
            if (allowed && stack.getItem() instanceof ElectricTrackItem) {
                data.putBoolean("Auto", automatic);
            }
            data.putInt("Spacing", spacing);
            root.put(KEY, data);
        });
    }

    static Component text(String key, Object... values) {
        return Component.translatable("power.create_real_trains." + key, values);
    }

    private record Session(int id, InteractionHand hand, int slot, ItemStack original, int expires) { }

    public static InteractionResultHolder<ItemStack> open(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer server && !server.isSpectator()) {
            var settings = read(stack);
            var session = new Session(++sequence, hand, player.getInventory().selected, stack.copy(), player.tickCount + 12000);
            OPEN.put(server, session);
            PacketDistributor.sendToPlayer(server, new Open(session.id, stack.is(net.createtraincontrol.registry.CTItems.SHINKANSEN_SPOOL.get()), stack.getItem() instanceof HighCapacitySpoolItem,
                RailBlocks.AUTO.get(), settings.automatic, settings.spacing, RailBlocks.SPACING.get()));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    record Open(int id, boolean shinkansen, boolean manual, boolean allowed, boolean automatic, int spacing, int serverDefault)
            implements CustomPacketPayload {
        static final Type<Open> TYPE = new Type<>(CreateTrainControl.location("open_catenary_settings"));
        static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.id);
            buf.writeBoolean(p.shinkansen);
            buf.writeBoolean(p.manual);
            buf.writeBoolean(p.allowed);
            buf.writeBoolean(p.automatic);
            buf.writeVarInt(p.spacing);
            buf.writeVarInt(p.serverDefault);
        }, buf -> new Open(buf.readVarInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
            buf.readVarInt(), buf.readVarInt()));

        @Override public Type<Open> type() { return TYPE; }
    }

    record Save(int id, boolean automatic, int spacing, boolean reset) implements CustomPacketPayload {
        static final Type<Save> TYPE = new Type<>(CreateTrainControl.location("save_catenary_settings"));
        static final StreamCodec<RegistryFriendlyByteBuf, Save> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.id);
            buf.writeBoolean(p.automatic);
            buf.writeVarInt(p.spacing);
            buf.writeBoolean(p.reset);
        }, buf -> new Save(buf.readVarInt(), buf.readBoolean(), buf.readVarInt(), buf.readBoolean()));

        @Override public Type<Save> type() { return TYPE; }
    }

    private static void save(ServerPlayer player, Save change) {
        Session session = OPEN.get(player);
        if (session == null || session.id != change.id) {
            return;
        }
        OPEN.remove(player);
        var stack = player.getItemInHand(session.hand);
        if (!player.isAlive() || player.isSpectator() || player.tickCount > session.expires
            || session.hand == InteractionHand.MAIN_HAND && player.getInventory().selected != session.slot
            || !ItemStack.isSameItemSameComponents(session.original, stack)
            || !(stack.getItem() instanceof ElectricTrackItem || stack.getItem() instanceof HighCapacitySpoolItem)
            || change.spacing < MIN || change.spacing > MAX) {
            return;
        }
        new CatenarySettings(change.automatic, change.spacing).write(stack, RailBlocks.AUTO.get(), change.reset);
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.displayClientMessage(text("saved"), true);
    }

    static void register(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("18");
        registrar.playToClient(Open.TYPE, Open.CODEC, (packet, context) ->
            context.enqueueWork(() -> CatenaryScreen.open(packet)));
        registrar.playToServer(Save.TYPE, Save.CODEC, (packet, context) ->
            context.enqueueWork(() -> save((ServerPlayer) context.player(), packet)));
    }
}
