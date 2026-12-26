package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.lang.ref.WeakReference;
import java.util.List;
import java.util.WeakHashMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One shared server inventory per E5 rack. The carriage survives chunk unload and train splits. */
public final class E5Baggage {
    private static final String KEY = "CRTE5Baggage";
    private static final int SIZE = 9;
    private static final WeakHashMap<Carriage, Rack> OPEN = new WeakHashMap<>();
    private static final WeakHashMap<CarriageContraptionEntity, List<ItemStack>> DISPLAY = new WeakHashMap<>();

    private E5Baggage() {}

    private record Contents(int entity, List<ItemStack> items) implements CustomPacketPayload {
        static final Type<Contents> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "e5_luggage"));
        static final StreamCodec<RegistryFriendlyByteBuf, Contents> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Contents::entity, ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(SIZE)),
                Contents::items, Contents::new);
        @Override public Type<Contents> type() { return TYPE; }
    }

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Contents.TYPE, Contents.CODEC, (msg, ctx) -> {
            if (ctx.player().level().getEntity(msg.entity()) instanceof CarriageContraptionEntity car) {
                if (msg.items().size() == SIZE) DISPLAY.put(car, List.copyOf(msg.items()));
                else DISPLAY.remove(car);
            }
        });
    }

    public static List<ItemStack> visible(CarriageContraptionEntity car) {
        return DISPLAY.getOrDefault(car, List.of());
    }

    public static SimpleContainer inventory(CarriageContraptionEntity car) {
        int n = E5.number(car.getCarriage());
        if (car.level().isClientSide || n < 1 || n > 9 || car.isRemoved())
            throw new IllegalArgumentException("No server-side E5 baggage rack");
        return OPEN.computeIfAbsent(car.getCarriage(), member -> new Rack(car));
    }

    static void track(CarriageContraptionEntity car, ServerPlayer player) {
        var member = car.getCarriage();
        int number = E5.number(member);
        if (number >= 1 && number <= 9 && !car.isRemoved() && member.leadingBogey().bogeyData.contains(KEY))
            PacketDistributor.sendToPlayer(player, ((Rack) inventory(car)).snapshot(car));
    }

    public static void open(CarriageContraptionEntity car, ServerPlayer player) {
        var rack = inventory(car);
        if (!rack.stillValid(player)) return;
        player.openMenu(new SimpleMenuProvider((id, inv, p) ->
                new ChestMenu(MenuType.GENERIC_9x1, id, inv, rack, 1),
                Component.translatable("container.create_real_trains.e5_baggage", E5.number(car.getCarriage()))));
    }

    private static void save(CompoundTag bogey, NonNullList<ItemStack> items, HolderLookup.Provider registries) {
        var tag = ContainerHelper.saveAllItems(new CompoundTag(), items, false, registries);
        if (tag.isEmpty()) bogey.remove(KEY);
        else bogey.put(KEY, tag);
    }

    static void pack(Carriage member, ItemStack item, HolderLookup.Provider registries) {
        var data = member.leadingBogey().bogeyData;
        if (!data.contains(KEY)) return;
        var items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(data.getCompound(KEY), items, registries);
        item.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(items));
    }

    static void restore(ItemStack item, CompoundTag bogey, HolderLookup.Provider registries) {
        var contents = item.get(DataComponents.CONTAINER);
        if (contents == null) return;
        var items = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        contents.copyInto(items);
        save(bogey, items, registries);
    }

    private static final class Rack extends SimpleContainer {
        private final WeakReference<Carriage> reference;

        Rack(CarriageContraptionEntity car) {
            super(SIZE);
            reference = new WeakReference<>(car.getCarriage());
            var data = car.getCarriage().leadingBogey().bogeyData;
            ContainerHelper.loadAllItems(data.getCompound(KEY), getItems(), car.registryAccess());
        }

        @Override public boolean stillValid(Player player) {
            var member = reference.get();
            if (member == null || player.isSpectator()) return false;
            var dim = member.getDimensionalIfPresent(player.level().dimension());
            var car = dim == null ? null : dim.entity.get();
            if (car == null || car.isRemoved() || car.level() != player.level()
                    || car.getCarriage() != member || car.getContraption() == null) return false;
            int n = E5.number(car.getCarriage());
            var rack = E235Layout.point(car.getContraption(), E5InteriorLayout.baggageSide(n) * 1.03,
                    3.114, E5InteriorLayout.baggageZ(n));
            return player.getEyePosition().distanceToSqr(car.toGlobalVector(rack, 1)) <= 36;
        }

        Contents snapshot(CarriageContraptionEntity car) {
            // Do not forward the contents of nested containers to every observer.
            return new Contents(car.getId(), isEmpty() ? List.of() : getItems().stream().map(stack -> {
                if (stack.isEmpty()) return ItemStack.EMPTY;
                var model = stack.copyWithCount(1);
                model.remove(DataComponents.CONTAINER);
                model.remove(DataComponents.BUNDLE_CONTENTS);
                return model;
            }).toList());
        }

        @Override public void setChanged() {
            super.setChanged();
            var member = reference.get();
            if (member == null) return;
            var live = member.anyAvailableEntity();
            if (live == null || live.isRemoved()) return;
            save(member.leadingBogey().bogeyData, getItems(), live.registryAccess());
            Create.RAILWAYS.markTracksDirty();
            member.forEachPresentEntity(car -> {
                if (!car.isRemoved()) PacketDistributor.sendToPlayersTrackingEntity(car, snapshot(car));
            });
        }
    }
}
