package net.createrealtrain.mixin;

import com.george_vi.electroenergetics.simulation.simulator.Network;
import com.george_vi.electroenergetics.simulation.util.SparseMatrix;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.createrealtrain.CatenaryCircuit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value=Network.class,remap=false)
public abstract class CatenaryMatrixMixin {
    @Unique private static final boolean createrealtrain$reuseGrid=Boolean.getBoolean("createrealtrain.fastGrid");

    @WrapOperation(method="formMatrix",require=0,at=@At(value="NEW",
        target="(I)Lcom/george_vi/electroenergetics/simulation/util/SparseMatrix;"))
    private SparseMatrix createrealtrain$emptyMatrix(int size,Operation<SparseMatrix> original) {
        if (createrealtrain$reuseGrid && CatenaryCircuit.reusable(size)) {
            var matrix=CatenaryCircuit.take(size);
            if (matrix!=null) return matrix;
        }
        return original.call(size);
    }
}
