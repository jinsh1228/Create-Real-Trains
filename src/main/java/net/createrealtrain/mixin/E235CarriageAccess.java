package net.createrealtrain.mixin;

import com.simibubi.create.content.trains.entity.Carriage;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=Carriage.class,remap=false)
public interface E235CarriageAccess {
    @Accessor("serialisedPassengers") java.util.Map<Integer, CompoundTag> createrealtrain$savedPassengers();
    @Accessor("serialisedEntity") CompoundTag createrealtrain$savedEntity();
}
