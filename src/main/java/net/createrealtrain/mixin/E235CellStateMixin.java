package net.createrealtrain.mixin;

import com.google.common.collect.Table;
import java.util.Map;
import net.createrealtrain.E235CellBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(StateHolder.class)
abstract class E235CellStateMixin {
    @Shadow private Table<Property<?>,Comparable<?>,BlockState> neighbours;

    @Inject(method="populateNeighbours", at=@At("HEAD"), cancellable=true)
    private void createrealtrain$indexSurface(Map<Map<Property<?>,Comparable<?>>,BlockState> states,CallbackInfo ci) {
        if (neighbours==null && (Object)this instanceof BlockState state
                && state.getBlock() instanceof E235CellBlock cell && state.getProperties().size()==3) {
            neighbours=cell.neighbours(state,states.values());
            ci.cancel();
        }
    }
}
