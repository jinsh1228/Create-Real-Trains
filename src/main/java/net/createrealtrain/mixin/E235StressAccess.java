package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.Train;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=Train.class, remap=false)
public interface E235StressAccess {
    @Accessor("stress") void createrealtrain$setCouplingStress(double[] values);
}

