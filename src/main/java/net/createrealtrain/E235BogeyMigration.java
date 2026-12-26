package net.createrealtrain;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlockEntity;
import com.simibubi.create.content.trains.entity.Carriage;
import java.util.ArrayList;
import java.util.List;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.createtraincontrol.registry.LegacyIds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Create resolves styles in its own map, outside NeoForge's registry aliases. An unknown
 * style becomes create:standard when the train is saved. Recover from the prefab itself. */
final class E235BogeyMigration {
    private static final String STYLE = AbstractBogeyBlockEntity.BOGEY_STYLE_KEY;

    private E235BogeyMigration() {}

    // Create loads its saved trains with the overworld. Repair before initial client sync,
    // including cars in unloaded chunks, without changing how ordinary bogeys resolve.
    static void started(ServerStartedEvent event) {
        int count = 0;
        for (var train : Create.RAILWAYS.trains.values()) count += restore(train.carriages);
        if (count == 0) return;
        Create.RAILWAYS.markTracksDirty();
        com.mojang.logging.LogUtils.getLogger().info("Restored {} E235 bogey styles from saved car bodies", count);
    }

    private record Change(CompoundTag data, String style) {}

    static int restore(List<Carriage> cars) {
        var changes = new ArrayList<Change>();
        for (var car : cars) {
            var style = style(car);
            if (style == null || (car == cars.getFirst() && !style.equals(E235Stock.BOGEY))) return 0;
            for (var bogey : List.of(car.leadingBogey(), car.trailingBogey())) {
                var data = bogey.bogeyData;
                if (otherStock(data)) return 0;
                String old = data.getString(STYLE);
                if (old.equals(style.toString())) continue;
                if (!old.equals("create:standard") && !old.equals(LegacyIds.PREVIOUS_CRT + ":" + style.getPath())) return 0;
                changes.add(new Change(data, style.toString()));
            }
        }
        // No partial conversions if the consist is mixed or any custom style conflicts.
        for (var change : changes) change.data.putString(STYLE, change.style);
        return changes.size();
    }

    private static boolean otherStock(CompoundTag tag) {
        return tag.contains(E5.CAR) || tag.contains(N700S.CAR) || tag.contains(Seibu2071.CAR_NUMBER);
    }

    private static ResourceLocation style(Carriage car) {
        if (!car.isOnTwoBogeys() || car.bogeySpacing != E235Layout.BOGEY_SPACING
                && car.bogeySpacing != E235Layout.OLD_BOGEY_SPACING) return null;
        var saved = ((E235CarriageAccess) car).createrealtrain$savedEntity();
        if (saved == null || !"create:carriage_contraption".equals(saved.getString("id"))) return null;
        var body = saved.getCompound("Contraption");
        if (!"create:carriage".equals(body.getString("Type"))) return null;
        var blocks = body.getCompound("Blocks");
        var palette = blocks.getList("Palette", Tag.TAG_COMPOUND);
        boolean surface = false;
        CompoundTag marker = null;
        for (var raw : blocks.getList("BlockList", Tag.TAG_COMPOUND)) {
            var entry = (CompoundTag) raw;
            if (!entry.contains("State", Tag.TAG_INT)) return null;
            String name = palette.getCompound(entry.getInt("State")).getString("Name");
            switch (name) {
                case "createrealtrain:e235_surface", "create_real_trains:e235_surface" -> surface = true;
                case "createrealtrain:e235_desk", "create_real_trains:e235_desk",
                     "createrealtrain:formation_traction_bus", "create_real_trains:formation_traction_bus" -> {}
                case "createrealtrain:e235_body", "create_real_trains:e235_body" -> {
                    var pos = BlockPos.of(entry.getLong("Pos"));
                    if (marker != null || pos.getX() != 0 || pos.getY() != -1
                            || Math.abs(pos.getZ()) * 2 != car.bogeySpacing) return null;
                    marker = entry.getCompound("Data");
                    if (otherStock(marker) || otherStock(entry.getCompound("UpdateTag"))) return null;
                }
                default -> { return null; }
            }
        }
        if (!surface || marker == null || marker.getInt("LayoutVersion") < 1 || marker.getInt("LayoutVersion") > 5)
            return null;
        // A SaHa is an intermediate body and may also carry the MotorCoach flag.
        if (E235Layout.isTrailer(marker)) return E235Stock.TRAILER_BOGEY;
        return marker.getBoolean("MotorCoach") ? E235Stock.MOTOR_BOGEY : E235Stock.BOGEY;
    }
}
