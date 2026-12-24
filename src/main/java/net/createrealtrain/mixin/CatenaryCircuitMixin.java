package net.createrealtrain.mixin;

import com.george_vi.electroenergetics.simulation.simulator.SimulationTicker;
import com.george_vi.electroenergetics.simulation.simulator.Network;
import com.george_vi.electroenergetics.simulation.util.SparseMatrix;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.createrealtrain.CatenaryCircuit;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Opt-in for the multi-track trial. Leave the LU path and small grids alone. */
@Mixin(value=SimulationTicker.class,remap=false)
public abstract class CatenaryCircuitMixin {
    @Unique private static final boolean createrealtrain$fastGrid=Boolean.getBoolean("createrealtrain.fastGrid");

    @WrapOperation(method="lambda$tick$1",require=0,at=@At(value="INVOKE",
        target="Lcom/george_vi/electroenergetics/simulation/util/CholeskySolver;solve(Lcom/george_vi/electroenergetics/simulation/util/SparseMatrix;[D)[D"))
    private double[] createrealtrain$solve(SparseMatrix network,double[] current,Operation<double[]> original) {
        if (createrealtrain$fastGrid && current.length>=128 && current.length==network.size)
            return CatenaryCircuit.solve(network,current);
        return original.call(network,current);
    }

    // Only detach the consumed Cholesky workspace once this microtick has read
    // its results. The next microtick calls formMatrix before accessing it again.
    @WrapOperation(method="lambda$tick$1",require=0,at=@At(value="INVOKE",
        target="Lcom/george_vi/electroenergetics/simulation/simulator/Network;getResults([D[DII)V"))
    private void createrealtrain$finishGrid(Network grid,double[] voltage,double[] values,int step,int count,
                                            Operation<Void> original) {
        original.call(grid,voltage,values,step,count);
        if (createrealtrain$fastGrid && !grid.voltageSourcesInMatrix && grid.conductanceMatrix!=null
                && CatenaryCircuit.reusable(grid.conductanceMatrix.size)) {
            var matrix=grid.conductanceMatrix;
            grid.conductanceMatrix=null;
            CatenaryCircuit.release(matrix);
        }
    }
}
