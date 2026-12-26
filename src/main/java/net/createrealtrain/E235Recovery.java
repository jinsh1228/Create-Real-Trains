package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.RemoveTrainPacket;
import com.simibubi.create.content.trains.entity.Train;
import net.createmod.catnip.platform.CatnipServices;
import net.createrealtrain.integration.MediaLink;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import java.util.ArrayList;

/** Station disassembly returns the whole consist. A wrench takes only its free last car. */
public final class E235Recovery {
    private static boolean occupied(CarriageContraptionEntity car) {
        return car.isVehicle() || N700S.number(car.getCarriage()) != 0
            && !((E235CarriageAccess) car.getCarriage()).createrealtrain$savedPassengers().isEmpty();
    }

    public static boolean pack(CarriageContraptionEntity car, BlockPos drop, Player recipient) {
        var train = car.getCarriage().train;
        if (recipient == null) return stationPack(train,drop);
        if (!(car.level() instanceof ServerLevel world) || !removable(train) || occupied(car)
            || E5Coupling.linked(car.getCarriage()) || car.getCarriage().presentInMultipleDimensions() || car.getCarriage() != train.carriages.getLast()
            || !recipient.mayBuild() || (!recipient.isCreative() && !recipient.getUUID().equals(train.owner))) return false;
        var stock = stock(car);
        if (train.carriages.size()>1) {
            E235Formation.detachLast(world,train);
        } else {
            var schedule = train.runtime.returnSchedule(world.registryAccess());
            if (!schedule.isEmpty()) recipient.getInventory().placeItemBackInInventory(schedule);
            remove(train);
        }
        car.discard();
        recipient.getInventory().placeItemBackInInventory(stock);
        return true;
    }

    public static boolean stationPack(Train train,BlockPos drop) {
        if (!removable(train) || !train.canDisassemble()) return false;
        var cars = new ArrayList<CarriageContraptionEntity>();
        for (var carriage : train.carriages) {
            var car = carriage.anyAvailableEntity();
            if (car == null || occupied(car) || !E235Layout.isCar(car.getContraption())) return false;
            cars.add(car);
        }
        var level = cars.getFirst().level();
        var items = cars.stream().map(E235Recovery::stock).toList();
        remove(train);
        cars.forEach(CarriageContraptionEntity::discard);
        items.forEach(item -> Block.popResource(level,drop,item));
        return true;
    }

    private static boolean removable(Train train) {
        return E235Formation.isStock(train) && Math.abs(train.speed)<.001 && Create.RAILWAYS.trains.get(train.id)==train;
    }
    static ItemStack stock(CarriageContraptionEntity car) {
        var c = car.getContraption();
        boolean coach=E235Layout.isCoach(c);
        ItemStack item = new ItemStack(Shinkansen.number(c) != 0 ? Shinkansen.item(Shinkansen.number(c)) : Seibu2071.number(c)!=0
            ? (coach ? E235Stock.SEIBU_MOTOR.get() : E235Stock.SEIBU_CAB.get())
            : (E235Layout.isTrailer(c) ? E235Stock.TRAILER.get() : coach ? E235Stock.MOTOR.get() : E235Stock.CAR.get()));
        var info = E235Layout.bodyInfo(c);
        MediaLink.copyToItem(MediaLink.displaySource(car.getCarriage().train, info.nbt()), item);
        net.createrealtrain.integration.PosterAds.copyToItem(car.getCarriage().leadingBogey().bogeyData,item);
        E5Stripe.pack(car.getCarriage(), item);
        if (N700S.number(c) != 0) {
            N700SSeats.pack(car.getCarriage(), item);
            N700S.packCab(car.getCarriage(), item, car.registryAccess());
        }
        if (Shinkansen.number(c) != 0) E5Baggage.pack(car.getCarriage(), item, car.registryAccess());
        if (car.getCarriage()==car.getCarriage().train.carriages.getFirst()) {
            if (!N700S.is(car.getCarriage().train)) E235Variant.pack(car.getCarriage().train,item);
            item.set(DataComponents.CUSTOM_NAME,car.getCarriage().train.name.copy());
        }
        return item;
    }
    private static void remove(Train train) {
        var station = train.getCurrentStation();
        if (station != null) station.cancelReservation(train);
        Create.RAILWAYS.removeTrain(train.id);
        Create.RAILWAYS.markTracksDirty();
        CatnipServices.NETWORK.sendToAllClients(new RemoveTrainPacket(train));
    }
    private E235Recovery() {}
}

