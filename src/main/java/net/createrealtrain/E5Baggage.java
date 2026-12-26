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
import net.minecraft.world.Container;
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
    // Both decks are vanilla double chests. Keep the original nine indices on the lower deck.
    public static final int PAGE = 54;
    public static final int SIZE = PAGE * 2;
    private static final WeakHashMap<Carriage, Rack> OPEN = new WeakHashMap<>();
    private static final WeakHashMap<CarriageContraptionEntity, List<ItemStack>> DISPLAY = new WeakHashMap<>();

    private E5Baggage() {}

    private record Contents(int entity, int first, List<ItemStack> items) implements CustomPacketPayload {
        static final Type<Contents> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "e5_luggage"));
        static final StreamCodec<RegistryFriendlyByteBuf, Contents> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Contents::entity, ByteBufCodecs.VAR_INT, Contents::first,
                ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list(SIZE)),
                Contents::items, Contents::new);
        @Override public Type<Contents> type() { return TYPE; }
    }

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("2").playToClient(Contents.TYPE, Contents.CODEC, (msg, ctx) -> {
            if (ctx.player().level().getEntity(msg.entity()) instanceof CarriageContraptionEntity car) {
                if (msg.first() < 0 || msg.first() > SIZE - msg.items().size()) return;
                if (msg.items().isEmpty()) {
                    DISPLAY.remove(car);
                    return;
                }
                var models = new java.util.ArrayList<>(DISPLAY.getOrDefault(car, java.util.Collections.nCopies(SIZE, ItemStack.EMPTY)));
                for (int i = 0; i < msg.items().size(); i++)
                    models.set(i + msg.first(), msg.items().get(i));
                DISPLAY.put(car, List.copyOf(models));
            }
        });
    }

    public static List<ItemStack> visible(CarriageContraptionEntity car) {
        var models = DISPLAY.get(car);
        return models == null ? List.of() : models;
    }

    public static SimpleContainer inventory(CarriageContraptionEntity car) {
        int n = Shinkansen.number(car.getCarriage());
        if (car.level().isClientSide || !Shinkansen.hasRack(n) || car.isRemoved())
            throw new IllegalArgumentException("No server-side E5 baggage rack");
        return OPEN.computeIfAbsent(car.getCarriage(), member -> new Rack(car));
    }

    static void track(CarriageContraptionEntity car, ServerPlayer player) {
        var member = car.getCarriage();
        int number = Shinkansen.number(member);
        if (Shinkansen.hasRack(number) && !car.isRemoved() && member.leadingBogey().bogeyData.contains(KEY))
            PacketDistributor.sendToPlayer(player, ((Rack) inventory(car)).snapshot(car, 0, SIZE));
    }

    public static void open(CarriageContraptionEntity car, ServerPlayer player, int page) {
        if (page != 0 && page != 1) return;
        var rack = inventory(car);
        if (!rack.stillValid(player)) return;
        var deck = new Deck(rack, page * PAGE);
        String key = page == 0 ? "container.create_real_trains.e5_baggage_lower"
                               : "container.create_real_trains.e5_baggage_upper";
        player.openMenu(new SimpleMenuProvider((id, inv, p) ->
                new ChestMenu(MenuType.GENERIC_9x6, id, inv, deck, 6),
                Component.translatable(key, Shinkansen.car(Shinkansen.number(car.getCarriage())))));
    }

    // A live view, not a copy. Different passengers may open either deck at once.
    private record Deck(SimpleContainer rack, int first) implements Container {
        private int slot(int index) { return first + java.util.Objects.checkIndex(index, PAGE); }
        @Override public int getContainerSize() { return PAGE; }
        @Override public ItemStack getItem(int i) { return rack.getItem(slot(i)); }
        @Override public boolean isEmpty() {
            for (int i = 0; i < PAGE; i++) if (!getItem(i).isEmpty()) return false;
            return true;
        }
        @Override public void setItem(int i, ItemStack item) { rack.setItem(slot(i), item); }
        @Override public ItemStack removeItem(int i, int count) { return rack.removeItem(slot(i), count); }
        @Override public ItemStack removeItemNoUpdate(int i) { return rack.removeItemNoUpdate(slot(i)); }
        @Override public boolean stillValid(Player player) { return rack.stillValid(player); }
        @Override public void setChanged() { rack.setChanged(); }
        @Override public void clearContent() {
            for (int i = 0; i < PAGE; i++) removeItemNoUpdate(i);
            setChanged();
        }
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
        private final NonNullList<ItemStack> shown = NonNullList.withSize(SIZE, ItemStack.EMPTY);

        Rack(CarriageContraptionEntity car) {
            super(SIZE);
            reference = new WeakReference<>(car.getCarriage());
            var data = car.getCarriage().leadingBogey().bogeyData;
            ContainerHelper.loadAllItems(data.getCompound(KEY), getItems(), car.registryAccess());
            for (int i = 0; i < SIZE; i++) shown.set(i, model(getItem(i)));
        }

        @Override public boolean stillValid(Player player) {
            var member = reference.get();
            if (member == null || player.isSpectator()) return false;
            var dim = member.getDimensionalIfPresent(player.level().dimension());
            var car = dim == null ? null : dim.entity.get();
            if (car == null || car.isRemoved() || car.level() != player.level()
                    || car.getCarriage() != member || car.getContraption() == null) return false;
            int n = Shinkansen.number(car.getCarriage());
            var rack = E235Layout.point(car.getContraption(), Shinkansen.baggageSide(n) * 1.03,
                    3.114, Shinkansen.baggageZ(n));
            return player.getEyePosition().distanceToSqr(car.toGlobalVector(rack, 1)) <= 36;
        }

        private static ItemStack model(ItemStack stack) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            var model = stack.copyWithCount(1);
            model.remove(DataComponents.CONTAINER);
            model.remove(DataComponents.BUNDLE_CONTENTS);
            model.remove(DataComponents.WRITTEN_BOOK_CONTENT);
            model.remove(DataComponents.WRITABLE_BOOK_CONTENT);
            model.remove(DataComponents.CONTAINER_LOOT);
            return model;
        }

        private Contents snapshot(CarriageContraptionEntity car, int first, int end) {
            return new Contents(car.getId(), first, List.copyOf(shown.subList(first, end)));
        }

        @Override public void setChanged() {
            super.setChanged();
            var member = reference.get();
            if (member == null) return;
            var live = member.anyAvailableEntity();
            if (live == null || live.isRemoved()) return;
            save(member.leadingBogey().bogeyData, getItems(), live.registryAccess());
            Create.RAILWAYS.markTracksDirty();
            // Send only the changed span to observers. Counts and nested inventories
            // are handled by the menu, not the public 3D display.
            int first = SIZE, end = 0;
            for (int i = 0; i < SIZE; i++) {
                var item = getItem(i);
                var before = shown.get(i);
                if (ItemStack.isSameItemSameComponents(before, item)) continue;
                var current = model(item);
                if (ItemStack.matches(before, current)) continue;
                shown.set(i, current);
                first = Math.min(first, i);
                end = i + 1;
            }
            if (end <= first) return;
            int from = isEmpty() ? 0 : first;
            int to = isEmpty() ? 0 : end;
            member.forEachPresentEntity(car -> {
                if (!car.isRemoved()) PacketDistributor.sendToPlayersTrackingEntity(car, snapshot(car, from, to));
            });
        }
    }
}
