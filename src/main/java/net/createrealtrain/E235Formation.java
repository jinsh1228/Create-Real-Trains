package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createtraincontrol.train.TrainTraction;
import net.createrealtrain.mixin.E235StressAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import java.util.ArrayList;
import java.util.List;

/** Mutates only the end of a stopped native train. Existing carriage handles, the train UUID,
 * schedule, owner, station reservation and railway navigation all remain attached. */
public final class E235Formation {
    static final int GAP = E235Layout.CAR_PITCH-E235Layout.BOGEY_SPACING;

    public static boolean isStock(Train train) {
        return !train.carriages.isEmpty() && E235Stock.cabStyle(train.carriages.getFirst().leadingBogey().getStyle().id);
    }

    // The bogey styles, unlike the full contraption, are also available to remote listeners.
    public static boolean isE235(Train train) {
        return train != null && !train.carriages.isEmpty() && train.carriages.getFirst().leadingBogey() != null
            && E235Stock.BOGEY.equals(train.carriages.getFirst().leadingBogey().getStyle().id)
            && !Seibu2071.is(train);
    }

    public static boolean isE235Motor(Carriage car) {
        return car.leadingBogey() != null && E235Stock.MOTOR_BOGEY.equals(car.leadingBogey().getStyle().id);
    }

    static InteractionResult couple(CarriageContraptionEntity car, Player owner, ItemStack item) {
        if (!(car.level() instanceof ServerLevel world) || car.getCarriage() == null || item.isEmpty()
            || !(item.getItem() instanceof E235CarItem stock)) return InteractionResult.FAIL;
        var previous = car.getCarriage();
        var train = previous.train;
        boolean joining = stock.e5 && E5.number(previous) == E5Coupling.UNIT
            || stock.n700s && N700S.number(previous) == E5Coupling.J_UNIT;
        if (joining && !E5Coupling.ready(previous, item))
            return E235CarItem.fail(owner, stock.n700s ? "n700s_nose" : "e5_nose");
        if (!owner.mayBuild() || (!owner.isCreative() && !owner.getUUID().equals(train.owner))
            || train.graph == null || train.derailed || Math.abs(train.speed) > .00001 || !isStock(train)
            || !Create.RAILWAYS.trains.containsKey(train.id) || previous != train.carriages.getLast()
            || (!joining && E235Layout.isReversed(car.getContraption())) || previous.presentInMultipleDimensions())
            return E235CarItem.fail(owner,"couple_end");
        if (!E235Layout.isUniform(car.getContraption()))
            return E235CarItem.fail(owner,"couple_height");
        if (stock.e5 != E5.is(train) || stock.n700s != N700S.is(train)) {
            return E235CarItem.fail(owner, "couple_stock");
        }
        if (stock.n700s && !N700S.accepts(E5Coupling.nextNumber(previous), item))
            return E235CarItem.fail(owner, "n700s_order");
        if (stock.e5 && !E5.accepts(E5Coupling.nextNumber(previous), item)) {
            return E235CarItem.fail(owner, "e5_order");
        }
        if (stock.seibu != Seibu2071.is(train)) return E235CarItem.fail(owner,"couple_stock");
        int length = train.carriages.size();
        if (stock.seibu && (length >= Seibu2071.NUMBERS.size() || E235CarItem.isMotor(item) != (length < 7)))
            return E235CarItem.fail(owner,"seibu_order");
        if (E235CarItem.isTrailer(item) && length!=1) return E235CarItem.fail(owner,"saha_position");
        Vec3 lead = previous.leadingBogey().getAnchorPosition(), tail = previous.trailingBogey().getAnchorPosition();
        if (lead == null || tail == null) return E235CarItem.fail(owner,"straight");
        Vec3 direction = lead.subtract(tail).normalize();
        Direction front = Direction.getNearest(direction.x, direction.y, direction.z);
        Vec3 forward = Vec3.atLowerCornerOf(front.getNormal());
        if (!front.getAxis().isHorizontal() || direction.dot(forward) < .99999)
            return E235CarItem.fail(owner,"straight");
        Vec3 center = tail.subtract(forward.scale(stock.e5 || stock.n700s ? (joining ? E5Coupling.pitch(train) : E5.PITCH) - E5.BOGEY_SPACING / 2. : GAP + E235Layout.BOGEY_SPACING / 2.)).add(0,-1,0);
        BlockPos track = BlockPos.containing(center.add(0,.01,0));
        Vec3 residual = center.subtract(Vec3.atBottomCenterOf(track));
        double drift = residual.dot(forward);
        if (residual.subtract(forward.scale(drift)).lengthSqr() > .0001)
            return E235CarItem.fail(owner,"straight");
        var result = E235CarItem.place(world, track, front, owner, item, previous, drift);
        if (joining && result.consumesAction())
            owner.displayClientMessage(net.minecraft.network.chat.Component.translatable(stock.n700s
                ? "message.create_real_trains.n700s_attached" : "message.create_real_trains.e5_attached"), true);
        return result;
    }

    static void append(ServerLevel world, Train train, Carriage added, ItemStack item) {
        boolean joining = E5.number(added) == 1 || N700S.number(added) == 1;
        boolean coach = E235CarItem.isIntermediate(item);
        boolean reversed = !joining && !coach;
        var prefab = new E235Prefab(world, item, coach, reversed, Seibu2071.number(added), Shinkansen.number(added), joining);
        if (joining) added.leadingBogey().bogeyData.putInt(CabDoors.MASK, 1 << E5Coupling.COVER);
        var priorCars = train.carriages;
        var priorGaps = train.carriageSpacing;
        var cars = new ArrayList<>(priorCars);
        var gaps = new ArrayList<>(priorGaps);
        cars.add(added);
        gaps.add(Shinkansen.is(train) ? (joining ? E5Coupling.pitch(train) : E5.PITCH) - E5.BOGEY_SPACING : GAP);
        added.setTrain(train);
        resize(train,cars,gaps);
        try {
            added.setContraption(world,prefab);
        } catch (RuntimeException failure) {
            resize(train,priorCars,priorGaps);
            throw failure;
        }
        train.doubleEnded = reversed;
        if (E5.is(train) || joining && N700S.is(train)) {
            var at = added.leadingBogey().getAnchorPosition();
            if (N700S.is(train) && at != null) {
                var opposite = priorCars.getLast().trailingBogey().getAnchorPosition();
                if (opposite != null) at = at.lerp(opposite, .5);
            }
            if (at != null) {
                world.playSound(null, at.x, at.y, at.z, (N700S.is(train) ? E235Sounds.N700S_COUPLE : E235Sounds.E5_COUPLE).get(),
                    net.minecraft.sounds.SoundSource.NEUTRAL, .8f, 1);
            }
        }
        refresh(world,train);
    }

    static void detachLast(ServerLevel world, Train train) {
        var cars = new ArrayList<>(train.carriages);
        var gaps = new ArrayList<>(train.carriageSpacing);
        cars.removeLast();
        gaps.removeLast();
        resize(train,cars,gaps);
        train.doubleEnded = Shinkansen.last(Shinkansen.number(cars.getLast()));
        refresh(world,train);
    }

    static void detachRescue(ServerLevel world, Train train) {
        int kept = E5Coupling.unit(train);
        resize(train, new ArrayList<>(train.carriages.subList(0, kept)),
            new ArrayList<>(train.carriageSpacing.subList(0, kept - 1)));
        train.doubleEnded = true;
        refresh(world, train);
    }

    private static void resize(Train train,List<Carriage> cars,List<Integer> gaps) {
        train.carriages = cars;
        train.carriageSpacing = gaps;
        ((E235StressAccess)train).createrealtrain$setCouplingStress(new double[gaps.size()]);
    }

    static void refresh(ServerLevel world, Train train) {
        E235Variant.stop(train);
        var data = TrainAssemblyData.get(world);
        data.trains().remove(train.id);
        data.setDirty();
        TrainTraction.invalidate(train);
        TrainTraction.update(world,train);
        train.collectInitiallyOccupiedSignalBlocks();
        Create.RAILWAYS.markTracksDirty();
        PacketDistributor.sendToAllPlayers(new FormationUpdate(train));
    }

    /** The client's existing carriage entities already reference the retained prefix. Keep
     * those objects when publishing a resized consist rather than replacing their Train. */
    record FormationUpdate(Train train) implements CustomPacketPayload {
        static final Type<FormationUpdate> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains","formation"));
        static final StreamCodec<RegistryFriendlyByteBuf,FormationUpdate> CODEC = Train.STREAM_CODEC.map(FormationUpdate::new,FormationUpdate::train);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    static void packets(RegisterPayloadHandlersEvent event) {
        E5Coupling.packets(event);
        event.registrar("1").playToClient(FormationUpdate.TYPE,FormationUpdate.CODEC,(packet,ctx) -> {
            var incoming = packet.train();
            var manager = Create.RAILWAYS.sided(ctx.player().level());
            var existing = manager.trains.get(incoming.id);
            if (existing == null) {
                manager.trains.put(incoming.id,incoming);
                return;
            }
            var cars = new ArrayList<Carriage>();
            for (int i=0;i<incoming.carriages.size();i++) {
                var car = i<existing.carriages.size() ? existing.carriages.get(i) : incoming.carriages.get(i);
                car.setTrain(existing);
                cars.add(car);
            }
            resize(existing,cars,new ArrayList<>(incoming.carriageSpacing));
            existing.doubleEnded = incoming.doubleEnded;
            if (N700S.is(incoming) && N700S.is(existing)) {
                existing.carriages.getFirst().leadingBogey().bogeyData.putBoolean(N700S.SANYO,
                    N700S.limit(incoming) == N700S.SANYO_KMH);
            }
        });
    }
    private E235Formation() {}
}

