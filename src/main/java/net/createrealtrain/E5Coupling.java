package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.createrealtrain.integration.MediaLink;
import net.createrealtrain.integration.PosterAds;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.WeakHashMap;

/**
 * Optional E5 rescue / extension. One native Create train, at most two sets.
 * The join is always the rear-facing E514 of set A against the E523 of set B.
 * All information needed to restore it is already in the native bogeys and gap list.
 */
public final class E5Coupling {
    static final int UNIT = 10;
    public static final int PITCH = 36;
    static final int COVER = 12;
    // Time from the first visible seam movement to full stowage, near 88.3–94.5 s
    // in the opening clip. The return stroke spans about 145.0–149.5 s in the release clip.
    public static final int OPEN_TICKS = 124;
    public static final int CLOSE_TICKS = 90;
    private static final String MOTION = "CRTE5CouplerCover";
    private static final WeakHashMap<CarriageContraptionEntity, Stroke> CLIENT = new WeakHashMap<>();

    private record Stroke(int id, boolean opening, float from, long started) implements CustomPacketPayload {
        static final Type<Stroke> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "e5_coupler_cover"));
        static final StreamCodec<ByteBuf, Stroke> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, Stroke::id, ByteBufCodecs.BOOL, Stroke::opening,
            ByteBufCodecs.FLOAT, Stroke::from, ByteBufCodecs.VAR_LONG, Stroke::started, Stroke::new);
        @Override public Type<Stroke> type() { return TYPE; }
    }

    static void packets(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(Stroke.TYPE, Stroke.CODEC, (packet, ctx) -> {
            if (ctx.player().level().getEntity(packet.id()) instanceof CarriageContraptionEntity entity) {
                CLIENT.put(entity, packet);
            }
        });
    }

    /** Preserve visible position if a closing command interrupts the opening sequence. */
    public static float coverProgress(boolean opening, float from, float elapsed) {
        float end = opening ? 1 : 0;
        float portion = Math.abs(end - from);
        float duration = (opening ? OPEN_TICKS : CLOSE_TICKS) * portion;
        if (duration <= 0 || elapsed >= duration) return end;
        float u = Math.max(0, elapsed) / duration;
        return from + (end - from) * u * u * (3 - 2 * u);
    }

    private static Stroke motion(CarriageContraptionEntity entity) {
        var member = entity.getCarriage();
        if (member == null) return null;
        var data = member.leadingBogey().bogeyData.getCompound(MOTION);
        return data.contains("At") ? new Stroke(entity.getId(), data.getBoolean("Open"),
            data.getFloat("From"), data.getLong("At")) : null;
    }

    public static float cover(CarriageContraptionEntity entity, float partialTick) {
        if (linked(entity.getCarriage())) return 1;
        var stroke = entity.level().isClientSide ? CLIENT.get(entity) : motion(entity);
        boolean opening = E235Layout.doorOpen(entity.getContraption(), COVER);
        if (stroke == null || stroke.opening() != opening) return opening ? 1 : 0;
        return coverProgress(opening, stroke.from(), entity.level().getGameTime() - stroke.started() + partialTick);
    }

    static void track(CarriageContraptionEntity car, ServerPlayer player) {
        int number = E5.number(car.getCarriage());
        if (number != 1 && number != UNIT) return;
        var stroke = motion(car);
        if (stroke != null) PacketDistributor.sendToPlayer(player, stroke);
    }

    static int closeOffline(Carriage member, int mask) {
        if ((mask & (1 << COVER)) == 0 || linked(member) || E5.number(member) == 0) return 0;
        member.leadingBogey().bogeyData.remove(MOTION);
        return CLOSE_TICKS;
    }

    static void command(CarriageContraptionEntity entity, boolean open) {
        long now = entity.level().getGameTime();
        var before = motion(entity);
        float from = before == null ? (open ? 0 : 1)
            : coverProgress(before.opening(), before.from(), now - before.started());
        var data = new CompoundTag();
        data.putBoolean("Open", open);
        data.putFloat("From", from);
        data.putLong("At", now);
        var member = entity.getCarriage();
        member.leadingBogey().bogeyData.put(MOTION, data);
        PacketDistributor.sendToPlayersTrackingEntity(entity, new Stroke(entity.getId(), open, from, now));
        if (!open) E235Interaction.holdDepartureUntil(member.train, now + (long) Math.ceil(CLOSE_TICKS * from));
    }


    private E5Coupling() {}

    public static boolean linked(Carriage carriage) {
        if (carriage == null || carriage.train == null) return false;
        var cars = carriage.train.carriages;
        if (cars.size() <= UNIT || (carriage != cars.get(UNIT - 1) && carriage != cars.get(UNIT))) return false;
        return E5.number(cars.get(UNIT - 1)) == UNIT && E5.number(cars.get(UNIT)) == 1;
    }

    static int nextNumber(Carriage previous) {
        if (previous == null) return 1;
        int size = previous.train.carriages.size();
        if (size < 1 || size >= 2 * UNIT || !ordered(previous.train)) return 0;
        return size % UNIT + 1;
    }

    private static boolean ordered(Train train) {
        for (int i = 0; i < train.carriages.size(); i++) {
            if (E5.number(train.carriages.get(i)) != i % UNIT + 1) return false;
        }
        return true;
    }

    static boolean ready(Carriage last, ItemStack item) {
        if (last == null || last.train == null || !E5.accepts(1, item)) return false;
        var train = last.train;
        if (train.carriages.size() != UNIT || train.carriages.getLast() != last || !ordered(train)
                || !stationary(train)) return false;
        var tail = last.anyAvailableEntity();
        return tail != null && E235Layout.isReversed(tail.getContraption())
            && E235Layout.doorOpen(tail.getContraption(), COVER) && cover(tail, 0) >= 1;
    }

    private static boolean stationary(Train train) {
        if (train.graph == null || train.derailed || Math.abs(train.speed) > 1e-5
                || Create.RAILWAYS.trains.get(train.id) != train) return false;
        for (var member : train.carriages) {
            if (member.presentInMultipleDimensions()) return false;
            var car = member.anyAvailableEntity();
            if (car != null && car.getControllingPlayer().isPresent()) return false;
        }
        return true;
    }

    static InteractionResult release(CarriageContraptionEntity target, Player owner) {
        var member = target.getCarriage();
        if (!(target.level() instanceof ServerLevel world) || !linked(member) || owner.isSpectator()
                || !owner.mayBuild() || (!owner.isCreative() && !owner.getUUID().equals(member.train.owner))
                || !stationary(member.train) || !ordered(member.train) || member.train.carriages.size() > 2 * UNIT) {
            return E235CarItem.fail(owner, "e5_release");
        }
        var train = member.train;
        var tail = train.carriages.get(UNIT - 1);
        // Preflight every saved rider and stock body before changing any entity or inventory.
        // A 20-car train is longer than the normal simulation distance.
        var items = new ArrayList<ItemStack>();
        var entities = new ArrayList<CarriageContraptionEntity>();
        for (int index = UNIT; index < train.carriages.size(); index++) {
            var unit = train.carriages.get(index);
            var saved = (E235CarriageAccess) unit;
            var car = unit.anyAvailableEntity();
            if (!saved.createrealtrain$savedPassengers().isEmpty()
                    || car != null && (car.level() != world || car.isVehicle() || car.isRemoved()
                    || E5.number(car.getContraption()) != E5.number(unit))) {
                return E235CarItem.fail(owner, "e5_release");
            }
            if (car != null) entities.add(car);
            ItemStack item = car == null ? savedStock(unit, saved.createrealtrain$savedEntity(), world) : E235Recovery.stock(car);
            if (item.isEmpty()) return E235CarItem.fail(owner, "e5_release");
            items.add(item);
        }
        var at = target.toGlobalVector(E235Layout.point(target.getContraption(), 0, 1.85, -24.2), 1);
        E235Formation.detachRescue(world, train);
        entities.forEach(CarriageContraptionEntity::discard);
        var tailEntity = tail.anyAvailableEntity();
        if (tailEntity != null) E235Interaction.setDoor(tailEntity, COVER, false);
        else closeSavedCover(tail);
        world.playSound(null, at.x, at.y, at.z, E235Sounds.E5_COUPLE.get(), SoundSource.NEUTRAL, .8f, .86f);
        items.forEach(owner.getInventory()::placeItemBackInInventory);
        owner.displayClientMessage(Component.translatable("message.create_real_trains.e5_detached", items.size()), true);
        return InteractionResult.CONSUME;
    }

    // A player can stand at the E523 half of the coupler while the opposite
    // cab is outside simulation range. Leave its other doors and riders alone.
    private static void closeSavedCover(Carriage tail) {
        var saved = ((E235CarriageAccess) tail).createrealtrain$savedEntity();
        var blocks = saved.getCompound("Contraption").getCompound("Blocks");
        var palette = blocks.getList("Palette", Tag.TAG_COMPOUND);
        var entries = blocks.getList("BlockList", Tag.TAG_COMPOUND);
        var cells = E235Layout.e5(UNIT).doorCells.get(COVER);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            var pos = BlockPos.of(entry.getLong("Pos")).offset(0, 0, E5.BOGEY_SPACING);
            if (!cells.contains(pos)) continue;
            var state = palette.getCompound(entry.getInt("State")).copy();
            if (!state.getString("Name").equals("create_real_trains:e235_surface")) continue;
            state.getCompound("Properties").putString("open", "false");
            int id = palette.indexOf(state);
            if (id < 0) {
                id = palette.size();
                palette.add(state);
            }
            entry.putInt("State", id);
        }
        var flags = tail.leadingBogey().bogeyData;
        flags.putInt(CabDoors.MASK, flags.getInt(CabDoors.MASK) & ~(1 << COVER));
        flags.remove(MOTION);
    }

    private static ItemStack savedStock(Carriage car, CompoundTag saved, ServerLevel world) {
        var blocks = saved.getCompound("Contraption").getCompound("Blocks");
        var palette = blocks.getList("Palette", Tag.TAG_COMPOUND);
        var entries = blocks.getList("BlockList", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            var block = entries.getCompound(i);
            if (!palette.getCompound(block.getInt("State")).getString("Name").equals("create_real_trains:e235_body")) continue;
            var data = block.getCompound("Data");
            if (E5.number(data) != E5.number(car)) return ItemStack.EMPTY;
            var item = new ItemStack(E5.item(E5.number(car)));
            MediaLink.copyToItem(MediaLink.displaySource(car.train, data), item);
            PosterAds.copyToItem(car.leadingBogey().bogeyData, item);
            E5Stripe.pack(car, item);
            E5Baggage.pack(car, item, world.registryAccess());
            return item;
        }
        return ItemStack.EMPTY;
    }
}