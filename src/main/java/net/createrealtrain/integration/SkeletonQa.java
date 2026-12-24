package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

/** Shared by the dedicated server and the survival-player trial. */
public final class SkeletonQa {
    private SkeletonQa() {}

    public static void skeletonShots(CarriageContraptionEntity car, LivingEntity passenger) {
        var level = (ServerLevel)car.level();
        var originalDifficulty = level.getDifficulty();
        var originalPosition = passenger.position();
        float originalHealth = passenger.getHealth();
        var skeleton = EntityType.SKELETON.create(level);
        try {
            level.getServer().setDifficulty(Difficulty.NORMAL,true);
            skeleton.setNoAi(true);
            skeleton.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.BOW));
            skeleton.setPos(car.position());
            level.addFreshEntity(skeleton);
            skeleton.setTarget(passenger);
            // Shoot an exposed target first. This also detects invulnerable mock players or a missed shot.
            shot(car,skeleton,passenger,3.7,3.7,-5,0,true,false);
            // Closed side glass, a grazing shot at a passenger against the opposite window,
            // the cab windscreen and the far end's gangway door.
            shot(car,skeleton,passenger,-6,0,8.6,8.6,false,false);
            shot(car,skeleton,passenger,5.2,2.08,-.1,-.1,false,true);
            shot(car,skeleton,passenger,0,0,-21,-15.4,false,false);
            shot(car,skeleton,passenger,0,0,21,15.4,false,false);
            var outside = car.toGlobalVector(E235Layout.point(car.getContraption(),3.2,2.1,0),1);
            var inside = car.toGlobalVector(E235Layout.point(car.getContraption(),1.98,2.1,0),1);
            skeleton.setPos(outside);
            passenger.setPos(inside);
            passenger.invulnerableTime=0;
            float health = passenger.getHealth();
            skeleton.doHurtTarget(passenger);
            if (passenger.getHealth()<health) throw new IllegalStateException("Skeleton struck a nearby passenger through the window");
        } finally {
            skeleton.discard();
            passenger.setPos(originalPosition);
            passenger.setHealth(originalHealth);
            passenger.invulnerableTime = 0;
            level.getServer().setDifficulty(originalDifficulty,true);
        }
    }

    private static void shot(CarriageContraptionEntity car, Skeleton skeleton, LivingEntity passenger,
                             double fromX,double toX,double fromZ,double toZ,boolean exposed,boolean graze) {
        var level = (ServerLevel)car.level();
        var c = car.getContraption();
        Vec3 release = car.toGlobalVector(E235Layout.point(c,fromX,4.2,fromZ),1);
        Vec3 chest = car.toGlobalVector(E235Layout.point(c,toX,4.2,toZ),1);
        skeleton.setPos(release.subtract(0,skeleton.getEyeHeight()-.1,0));
        passenger.setPos(chest.subtract(0,passenger.getBbHeight()*.55,0));
        passenger.invulnerableTime = 0;
        passenger.setHealth(passenger.getMaxHealth());
        boolean visible = skeleton.hasLineOfSight(passenger);
        skeleton.getRandom().setSeed(235);
        skeleton.performRangedAttack(passenger,1);
        var arrows = level.getEntitiesOfClass(AbstractArrow.class,skeleton.getBoundingBox().inflate(2),a -> a.getOwner()==skeleton);
        if (arrows.size()!=1) throw new IllegalStateException("Skeleton did not release one bow projectile");
        var arrow = arrows.getFirst();
        try {
            if (graze) {
                // On this tick the expanded target is hit while the arrow tip is still outside the window.
                var aim = chest.subtract(arrow.position());
                arrow.setDeltaMovement(aim.normalize().scale(aim.length()-.42));
            }
            float health = passenger.getHealth();
            for (int tick=0;tick<12 && arrow.isAlive();tick++) arrow.tick();
            if ((passenger.getHealth()<health) != exposed)
                throw new IllegalStateException("Unexpected skeleton arrow damage from "+fromX+","+fromZ+"; exposed="+exposed);
            if (visible!=exposed) throw new IllegalStateException("Unexpected skeleton sight from "+fromX+","+fromZ);
        } finally {
            arrow.discard();
        }
    }
}
