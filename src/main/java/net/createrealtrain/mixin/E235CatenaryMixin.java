package net.createrealtrain.mixin;

import com.george_vi.electroenergetics.content.railway_electrification.pantograph.TrainPantographEntry;
import com.george_vi.electroenergetics.simulation.infrastructure.CatenaryModule;
import com.george_vi.electroenergetics.simulation.infrastructure.ConnectionEntry;
import com.george_vi.electroenergetics.simulation.infrastructure.WireSimulationState;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import net.createrealtrain.E235HighWire;
import net.createrealtrain.E235Power;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Set;

@Mixin(value=CatenaryModule.class, remap=false)
abstract class E235CatenaryMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private WireSimulationState levelWireSimulationState;

    // CEE 1.1.4: after the active collector's section lookup, before testing its candidates.
    // CEE still owns the electrical contact, circuit, voltage, current and disconnection.
    @Inject(method="buildCircuit", at=@At(value="INVOKE", target="Ljava/util/Set;iterator()Ljava/util/Iterator;", ordinal=0))
    private void createrealtrain$extendPS33(CallbackInfo ci, @Local TrainPantographEntry pan,
            @Local(ordinal=0) Vec3 front, @Local(ordinal=1) Vec3 rear,
            @Local(ordinal=3) LocalRef<Vec3> centre, @Local Set<ConnectionEntry> candidates) {
        if (!pan.active || !E235Power.isPS33(pan.type)) return;
        var hit=E235HighWire.above(levelWireSimulationState,level.getMaxBuildHeight(),pan,centre.get(),rear.subtract(front));
        if (hit == null) return;
        centre.set(hit.point());
        candidates.clear();
        candidates.add(hit.span());
    }
}
