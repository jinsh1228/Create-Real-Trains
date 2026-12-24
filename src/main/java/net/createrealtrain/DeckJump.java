package net.createrealtrain;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** Create translates the passenger after floor contact. Carry that velocity through
 * a real jump without adding it to walking velocity (which has vanilla drag). */
public final class DeckJump {
    private DeckJump() {}
    private static final ThreadLocal<WeakHashMap<CarriageContraptionEntity,ArrayList<Flight>>> FLIGHTS=
        ThreadLocal.withInitial(WeakHashMap::new);
    private static final class Flight {
        final WeakReference<LivingEntity> rider;
        final Vec3 velocity;
        final int start;
        Object floor;
        Flight(LivingEntity e,Vec3 v,Object contact) {
            rider=new WeakReference<>(e);
            velocity=v.multiply(1,0,1);
            start=e.tickCount;
            floor=contact;
        }
    }

    static void begin(LivingEvent.LivingJumpEvent event) {
        LivingEntity e=event.getEntity();
        if (e.level().isClientSide ? !(e instanceof Player p && p.isLocalPlayer()) : e instanceof Player) return;
        if (excluded(e)) return;
        // Entities are indexed by anchor chunk. The leading bogie can be more than
        // a chunk away from a passenger standing at the other end of this car.
        for (var car:e.level().getEntitiesOfClass(CarriageContraptionEntity.class,e.getBoundingBox().inflate(30,5,30))) {
            var c=car.getContraption();
            if (c==null || !E235Layout.isCar(c)) continue;
            var pos=car.toLocalVector(e.position(),1).subtract(E235Layout.center(c));
            if (!onDeck(pos,E235Layout.horizontalScale(c),E235Layout.heightScale(c))) continue;
            var speed=car.getContactPointMotion(e.position());
            if (speed.horizontalDistanceSqr()>9 || speed.horizontalDistanceSqr()<1e-8) return;
            var list=FLIGHTS.get().computeIfAbsent(car,key->new ArrayList<>());
            list.removeIf(f->f.rider.get()==e);
            list.add(new Flight(e,speed,car.collidingEntities.get(e)));
            return;
        }
    }

    static boolean onDeck(Vec3 local,double scale,double height) {
        double z=local.z/scale,x=Math.abs(local.x)/scale,y=local.y/height;
        return y>=1.8 && y<3.1 && x<2.49 && (Math.abs(z)<17.2 || Math.abs(z)<18.2 && x<.72);
    }

    private static boolean excluded(LivingEntity e) {
        return !e.isAlive() || e.isPassenger() || e.noPhysics || e.isSpectator() || e.isFallFlying()
            || e.isInWaterOrBubble() || e instanceof Player p && p.getAbilities().flying;
    }

    public static void carry(CarriageContraptionEntity car,BiFunction<Vec3,Entity,Vec3> clip) {
        if (car.level().isClientSide && car.validForRender && !car.firstPositionUpdate) {
            for (Player player:car.level().players()) {
                if (player.isLocalPlayer() && !excluded(player)
                        && car.getBoundingBox().inflate(.5).intersects(player.getBoundingBox()))
                    CabinSupport.support(car,player);
            }
        }
        var map=FLIGHTS.get();
        var list=map.get(car);
        if (list==null) return;
        list.removeIf(f->{
            var e=f.rider.get();
            if (e==null || e.level()!=car.level() || excluded(e) || e.tickCount-f.start>22) return true;
            // registerColliding replaces the counter on every actual contact.
            // Create already applied the car motion on that tick, including on landing.
            var contact=car.collidingEntities.get(e);
            if (contact!=null && contact!=f.floor) {
                f.floor=contact;
                return e.getDeltaMovement().y<=0;
            }
            if (e.onGround() && e.getDeltaMovement().y<=0) return true;
            var delta=clip.apply(f.velocity,e);
            e.setPos(e.position().add(delta.x,0,delta.z));
            return delta.horizontalDistanceSqr()<.25*f.velocity.horizontalDistanceSqr();
        });
        if (list.isEmpty()) map.remove(car);
    }
}
