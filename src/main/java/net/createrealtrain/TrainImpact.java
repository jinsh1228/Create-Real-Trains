package net.createrealtrain;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.foundation.damageTypes.CreateDamageSources;
import com.simibubi.create.infrastructure.config.AllConfigs;
import java.util.WeakHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.EnderDragonPart;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server-authoritative sweep of the exposed leading face and contact along the sides. */
public final class TrainImpact {
    private static final WeakHashMap<LivingEntity,Integer> HIT=new WeakHashMap<>();
    private static final ResourceKey<DamageType> MOB_STRIKE=ResourceKey.create(Registries.DAMAGE_TYPE,
        ResourceLocation.fromNamespaceAndPath("create_real_trains","mob_strike"));
    private TrainImpact() {}

    /** Run before Create can push a standing victim out of the way or give it the train's velocity. */
    public static void beforeCollisions(CarriageContraptionEntity car) {
        if (!(car.level() instanceof ServerLevel level)) return;
        var carriage=car.getCarriage();
        if (carriage==null || carriage.train==null) return;
        var train=carriage.train;
        if (train.derailed || !E235Formation.isStock(train) || Math.abs(train.speed)<3/72d
                || !AllConfigs.server().trains.trainsCauseDamage.get()) return;
        if (carriage==(train.speed>0 ? train.carriages.getFirst() : train.carriages.getLast())) sweep(train,level);
        if (car.nonDamageTicks>0) return;
        var frame=E235Clearance.at(carriage,level.dimension());
        if (frame==null) return;
        for (var body:level.getEntities(car,car.getBoundingBox())) {
            if (!(body instanceof LivingEntity || body instanceof EnderDragonPart)) continue;
            var part=body instanceof EnderDragonPart dragonPart ? dragonPart : null;
            var target=part==null ? (LivingEntity)body : part.parentMob;
            if (!target.isAlive() || target.isSpectator() || (target.noPhysics && !(target instanceof Mob))
                    || (part==null && target instanceof EnderDragon) || target instanceof Player p && p.isCreative()
                    || target.getRootVehicle() instanceof CarriageContraptionEntity
                    || HIT.getOrDefault(target,-1)>level.getServer().getTickCount()) continue;
            int side=CarSideContact.side(frame,body.getBoundingBox());
            if (side==0 || !CarSideContact.touches(car,frame,body.getBoundingBox())) continue;
            Vec3 normal=frame.right().scale(side);
            double slip=train.speed-target.getDeltaMovement().dot(frame.forward());
            double inward=Math.max(0,-target.getDeltaMovement().dot(normal));
            // A glancing collision transfers only part of the along-track speed.
            double severity=Math.hypot(.3*slip,inward)*72;
            if (severity<3) continue;
            Vec3 impulse=normal.add(frame.forward().scale(.5*Math.signum(slip))).normalize();
            hit(level,car,target,part,impulse,severity,side);
            // Prevent Create's normal collision handling from applying the same hit again.
            car.registerColliding(target);
        }
    }

    static void sweep(Train train,ServerLevel level) {
        double distance=Math.abs(train.speed);
        if (distance<3/72d || !AllConfigs.server().trains.trainsCauseDamage.get()) return;
        var lead=train.speed>0 ? train.carriages.getFirst() : train.carriages.getLast();
        for (var dim:lead.getPresentDimensions()) {
            var car=lead.getDimensional(dim).entity.get();
            if (car==null || !(car.level() instanceof ServerLevel world) || car.nonDamageTicks>0) continue;
            var f=E235Clearance.at(lead,dim);
            if (f==null) continue;
            var dir=f.forward().scale(Math.signum(train.speed));
            var nose=f.center().add(dir.scale(17.24*f.horizontal()));
            var end=nose.add(dir.scale(distance+(f.stock()==0 ? 0
                : Math.max(0,Shinkansen.reach(f.stock(),cabLeads(f,train.speed),0,0)-17.24)*f.horizontal())));
            var area=new AABB(nose,end).inflate(3*f.horizontal()+1).expandTowards(f.up().scale(6*f.vertical()));
            for (var body:world.getEntities(car,area,e->e instanceof LivingEntity || e instanceof EnderDragonPart)) {
                // The dragon's large parent box is nonphysical. Only a real part can take the hit.
                var part=body instanceof EnderDragonPart contact ? contact : null;
                var target=part==null ? (LivingEntity)body : part.parentMob;
                if (!target.isAlive() || target.isSpectator() || (target.noPhysics && !(target instanceof Mob))
                    || (part==null && target instanceof EnderDragon)
                    || target instanceof Player p && p.isCreative()
                    || target.getRootVehicle() instanceof CarriageContraptionEntity
                    || HIT.getOrDefault(target,-1)>level.getServer().getTickCount()
                    || !touches(f,train.speed,body.getBoundingBox())
                    || f.stock()!=0 && standing(car,body)) continue;
                double closing=distance-target.getDeltaMovement().dot(dir);
                if (closing<3/72d) continue;
                if (part!=null && touches(f,train.speed,part.parentMob.head.getBoundingBox())) part=part.parentMob.head;
                Vec3 lateral=new Vec3(-dir.z,0,dir.x).normalize();
                double offset=body.getBoundingBox().getCenter().subtract(nose).dot(lateral)/(2.46*f.horizontal());
                hit(world,car,target,part,dir,closing*72,Math.clamp(offset,-1,1));
            }
        }
    }

    private static boolean cabLeads(E235Clearance.Frame f,double speed) {
        return Shinkansen.cab(f.stock()) && Shinkansen.last(f.stock())==speed<0;
    }

    /** Someone already carried on top of the long, low nose is not in front of it. */
    private static boolean standing(CarriageContraptionEntity car,net.minecraft.world.entity.Entity body) {
        return body.onGround() && car.collidingEntities.containsKey(body);
    }

    static boolean touches(E235Clearance.Frame f,double speed,AABB box) {
        if (f.stock()!=0) return touchesNose(f,speed,box);
        Vec3 dir=f.forward().scale(Math.signum(speed));
        Vec3 d=box.getCenter().subtract(f.center());
        double z=d.dot(dir)-17.24*f.horizontal(), y=d.dot(f.up());
        double depth=extent(box,dir), height=extent(box,f.up());
        // Include the projecting coupler and the leading edge of the skirt.
        double reach=(y-height<5.41*f.vertical() && Math.abs(d.dot(f.right()))-extent(box,f.right())<.95*f.horizontal()
            ? .96 : .54)*f.horizontal();
        if (z+depth<-.06 || z-depth>Math.abs(speed)+reach || y+height<.40*f.vertical() || y-height>6.05*f.vertical()) return false;
        double side=Math.abs(d.dot(f.right()))-extent(box,f.right());
        return side<2.46*f.horizontal() && (y+height>=1.58*f.vertical() || side<1.9*f.horizontal());
    }

    // The tip is 7 to 9 units ahead of the flat E235 face and tapers in both directions.
    private static boolean touchesNose(E235Clearance.Frame f,double speed,AABB box) {
        Vec3 dir=f.forward().scale(Math.signum(speed));
        Vec3 d=box.getCenter().subtract(f.center());
        double low=(d.dot(f.up())-extent(box,f.up()))/f.vertical(), high=(d.dot(f.up())+extent(box,f.up()))/f.vertical();
        double side=Math.max(0,Math.abs(d.dot(f.right()))-extent(box,f.right()))/f.horizontal();
        if (high<.40 || low>6.2 || side>=(high<1.58 ? 2.76 : 2.98)) return false;
        double z=d.dot(dir), depth=extent(box,dir);
        return z+depth>=17.18*f.horizontal() && z-depth<=Math.abs(speed)
            +Shinkansen.reach(f.stock(),cabLeads(f,speed),side,Math.max(0,low))*f.horizontal();
    }

    private static double extent(AABB b,Vec3 a) {
        return .5*(Math.abs(a.x)*b.getXsize()+Math.abs(a.y)*b.getYsize()+Math.abs(a.z)*b.getZsize());
    }

    static boolean fragments(LivingEntity victim,double kmh) {
        return victim.isDeadOrDying() && kmh>=20;
    }

    private static float damage(double kmh) {
        return (float)Math.min(1024,1+kmh*kmh/6);
    }

    private static boolean apply(ServerLevel world,CarriageContraptionEntity car,LivingEntity victim,
                                 EnderDragonPart part,float amount) {
        if (!(victim instanceof Mob mob)) return victim.hurt(CreateDamageSources.runOver(world,car),amount);
        var type=world.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(MOB_STRIKE);
        var source=new DamageSource(type,car);
        float before=mob.getHealth();
        if (part!=null) {
            var dragon=part.parentMob;
            if (dragon.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.DYING) return false;
            part.hurt(source,amount);
            // The dragon normally returns to the portal with 1 HP. Complete a train kill here
            // and retain the final 50 ticks for the normal XP and End fight bookkeeping.
            if (dragon.getPhaseManager().getCurrentPhase().getPhase()==EnderDragonPhase.DYING) dragon.setHealth(0);
        } else mob.hurt(source,amount);
        // Some mobs implement a separate immune state outside the standard damage tags.
        if (mob.isAlive() && mob.getHealth()>=before) {
            mob.setHealth(Math.max(0,before-amount));
            if (mob.isDeadOrDying()) mob.die(source);
        }
        if (mob instanceof EnderDragon dragon && dragon.isDeadOrDying()) dragon.dragonDeathTime=150;
        return mob.getHealth()<before;
    }

    private static void hit(ServerLevel world,CarriageContraptionEntity car,LivingEntity e,EnderDragonPart part,
                            Vec3 dir,double kmh,double offset) {
        if (!apply(world,car,e,part,damage(kmh))) return;
        HIT.put(e,world.getServer().getTickCount()+12);
        var p=e.getBoundingBox().getCenter();
        double kick=Math.min(1.65,kmh/43);
        if (part==null) {
            e.push(dir.x*kick,kick*.32,dir.z*kick);
            e.hurtMarked=true;
        }
        boolean fatal=fragments(e,kmh);
        world.playSound(null,e.blockPosition(),fatal?SoundEvents.PLAYER_ATTACK_CRIT:SoundEvents.PLAYER_ATTACK_STRONG,
            SoundSource.NEUTRAL,1.35f,.65f);
        if (fatal) {
            PacketDistributor.sendToPlayersTrackingEntityAndSelf(e,new ImpactBurst(e.getId(),car.getId(),
                dir.toVector3f(),(float)kmh,(float)offset));
        } else world.sendParticles(ParticleTypes.DAMAGE_INDICATOR,p.x,p.y,p.z,3,.26,.22,.26,.14);
    }
}
