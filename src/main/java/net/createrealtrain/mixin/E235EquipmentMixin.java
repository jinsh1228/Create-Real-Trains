package net.createrealtrain.mixin;

import com.simibubi.create.content.contraptions.Contraption;
import java.util.Map;
import net.createrealtrain.E235Layout;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = Contraption.class, remap = false)
abstract class E235EquipmentMixin {
    @Shadow protected Map<BlockPos, StructureBlockInfo> blocks;
    @Shadow protected Map<BlockPos, CompoundTag> updateTags;

    @Inject(method = "readBlocksCompound", at = @At(value = "INVOKE",
        target = "Lcom/simibubi/create/content/contraptions/Contraption;resetClientContraption()V"))
    private void createrealtrain$removeOldMachine(Tag tag, Level level, boolean palette, CallbackInfo ci) {
        var marker = E235Layout.findBody(blocks);
        if (marker == null) return;
        boolean motor = marker.nbt() != null && marker.nbt().getBoolean("MotorCoach");
        var pos = marker.pos().offset(0, 0, motor ? -4 : -9);
        var old = blocks.get(pos);
        if (old == null) return;
        var id = BuiltInRegistries.BLOCK.getKey(old.state().getBlock());
        if ((id.getNamespace().equals("create_train_controlling_systems")
                || id.getNamespace().equals("create_frontier_science"))
                && id.getPath().equals(motor ? "underfloor_sic_vvvf" : "underfloor_ats")) {
            blocks.remove(pos);
            updateTags.remove(pos);
        }
    }
}
