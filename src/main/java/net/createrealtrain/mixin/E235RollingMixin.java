package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.CarriageSounds;
import net.createrealtrain.E235Formation;
import net.createrealtrain.audio.spatial.SpatialAudio;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Apply the exterior crossfade after CTCS has calculated the volume. Preserve the seated loop. */
@Mixin(value = CarriageSounds.class, remap = false, priority = 900)
abstract class E235RollingMixin {
    @Shadow CarriageContraptionEntity entity;

    @ModifyArg(method = "finalizeSharedVolume", require = 0, order = 1100, at =
        @At(value = "INVOKE", ordinal = 0,
            target = "Lcom/simibubi/create/content/trains/entity/CarriageSounds$LoopingSound;setVolume(F)V"))
    private float createrealtrain$wheels(float level) { return createrealtrain$exterior(level); }

    @ModifyArg(method = "finalizeSharedVolume", require = 0, order = 1100, at =
        @At(value = "INVOKE", ordinal = 2,
            target = "Lcom/simibubi/create/content/trains/entity/CarriageSounds$LoopingSound;setVolume(F)V"))
    private float createrealtrain$roar(float level) { return createrealtrain$exterior(level); }

    @org.spongepowered.asm.mixin.Unique
    private float createrealtrain$exterior(float level) {
        var car = entity.getCarriage();
        return car != null && (E235Formation.isE235(car.train) || net.createrealtrain.Shinkansen.is(car.train)) ? level * SpatialAudio.stockGain(car.train.id) : level;
    }
}
