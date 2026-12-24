package net.createrealtrain;

import com.george_vi.electroenergetics.mixin_interfaces.ICEETrainExtension;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.createrealtrain.audio.HornSignal;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

/** The red one-touch emergency switch below the clock. The sender latches until reset.
 * Receivers stop, but never relay the signal or drop their own pantographs. */
public final class CabProtection {
    private static final String SWITCH="E235EmergencySwitch";
    public static final int SENDING=4096, RECEIVING=8192;
    private static final double RANGE=1000;
    private static final Map<Train,Integer> senders=Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Train,Boolean> receivers=Collections.synchronizedMap(new WeakHashMap<>());
    private CabProtection() {}

    public static void clear() { senders.clear(); receivers.clear(); }
    public static boolean sending(Train train) { return senders.containsKey(train); }
    public static boolean receiving(Train train) { return receivers.containsKey(train); }
    public static boolean active(Train train) { return sending(train) || receiving(train); }

    // Same 38.66 degree plane, origin and pixel scale as CabInstruments.draw.
    static final Vec3 BUTTON=new Vec3(-2.23+.003*422,4.187-.003*216*5/Math.sqrt(41),
        -16.731+.003*216*4/Math.sqrt(41));
    static boolean aimed(E235Layout plan,int shift,BlockPos cell,Vec3 start,Vec3 end) {
        var eye=start.subtract(plan.origin).add(0,0,-shift).multiply(1/plan.scaleXZ,1/plan.scaleY,1/plan.scaleXZ);
        if (Math.abs(eye.x)>2.46 || eye.z> -13.3 || eye.z<=BUTTON.z || eye.y<2 || eye.y>5.8
                || !plan.desk.intersects(new AABB(cell).move(0,0,-shift))) return false;
        var ray=end.subtract(start).multiply(1/plan.scaleXZ,1/plan.scaleY,1/plan.scaleXZ);
        var delta=BUTTON.subtract(eye);
        double denom=4*ray.y+5*ray.z;
        if (denom>=-1e-7) return false;
        double t=(4*delta.y+5*delta.z)/denom;
        return t>0 && t<1 && ray.scale(t).distanceToSqr(delta)<=.115*.115;
    }

    static void operate(CarriageContraptionEntity car,Player driver) {
        if (car.level().isClientSide || car.getCarriage()==null) return;
        var train=car.getCarriage().train;
        if (!E235Formation.isE235(train) || driver.isSpectator()) return;
        int index=train.carriages.indexOf(car.getCarriage());
        if (index<0) return;
        var data=train.carriages.getFirst().leadingBogey().bogeyData;
        boolean reset=data.getInt(SWITCH)>0;
        if (reset) {
            if (!driver.isShiftKeyDown() || Math.abs(train.speed)>.00001) {
                message(driver,"stop_first");
                return;
            }
            if (!driver.isCreative() && !driver.getUUID().equals(train.owner)
                    && !car.getControllingPlayer().filter(driver.getUUID()::equals).isPresent()) {
                message(driver,"driver");
                return;
            }
            transmit(train,false);
            data.remove(SWITCH);
            senders.remove(train);
            message(driver,"reset");
        } else {
            if (driver.isShiftKeyDown()) return;
            data.putInt(SWITCH,index+1);
            senders.put(train,index);
            train.targetSpeed=0;
            lower(train);
            transmit(train,true);
            message(driver,"on");
        }
        var at=car.toGlobalVector(E235Layout.point(car.getContraption(),BUTTON.x,BUTTON.y,BUTTON.z),1);
        car.level().playSound(null,at.x,at.y,at.z,reset ? SoundEvents.STONE_BUTTON_CLICK_OFF :
            SoundEvents.STONE_BUTTON_CLICK_ON,SoundSource.BLOCKS,.85f,.8f);
        Create.RAILWAYS.markTracksDirty();
    }

    private static void message(Player player,String key) {
        String fallback=switch(key) {
            case "stop_first" -> "停車後、緊急ボタンをShift＋右クリックで復帰";
            case "driver" -> "復帰には運転権限が必要です";
            case "reset" -> "防護発報を解除しました。パンタグラフは降下中です";
            default -> "緊急防護作動　非常制動・防護発報";
        };
        player.displayClientMessage(Component.translatableWithFallback("message.create_real_trains.te_"+key,fallback),true);
    }

    private static void lower(Train train) {
        var data=((ICEETrainExtension)train).getElectricTrainData();
        for (var p:data.pantographs) p.active=false;
    }

    private static void transmit(Train train,boolean on) {
        int i=senders.getOrDefault(train,-1);
        if (i<0 || i>=train.carriages.size()) return;
        var car=train.carriages.get(i).anyAvailableEntity();
        if (car!=null) PacketDistributor.sendToPlayersTrackingEntity(car,new HornSignal(car.getId(),on?2:0));
    }

    static boolean inRange(Carriage origin,Train other) {
        for (var dim:origin.getPresentDimensions()) {
            var a=origin.getDimensionalIfPresent(dim);
            if (a==null || a.positionAnchor==null) continue;
            for (var unit:other.carriages) {
                var b=unit.getDimensionalIfPresent(dim);
                if (b!=null && b.positionAnchor!=null && a.positionAnchor.distanceToSqr(b.positionAnchor)<=RANGE*RANGE)
                    return true;
            }
        }
        return false;
    }

    public static void survey(Train train) {
        if (train.carriages.isEmpty()) return;
        var first=train.carriages.getFirst().leadingBogey();
        int sender=first==null ? -1 : first.bogeyData.getInt(SWITCH)-1;
        if (sender>=0 && sender<train.carriages.size() && E235Formation.isE235(train)) {
            senders.put(train,sender);
            lower(train);
            var car=train.carriages.get(sender).anyAvailableEntity();
            if (car!=null && car.level().getGameTime()%10==0) transmit(train,Math.abs(train.speed)>.00001);
        } else if (!senders.isEmpty()) senders.remove(train);
        boolean received=false;
        if (!senders.isEmpty()) synchronized (senders) {
            var iterator=senders.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry=iterator.next();
                var source=entry.getKey();
                int cab=entry.getValue();
                if (source==null || Create.RAILWAYS.trains.get(source.id)!=source || cab>=source.carriages.size()) {
                    iterator.remove();
                    continue;
                }
                if (source!=train && inRange(source.carriages.get(cab),train)) received=true;
            }
        }
        if (received) receivers.put(train,true);
        else if (Math.abs(train.speed)<.00001 && !receivers.isEmpty()) receivers.remove(train);
    }
}
