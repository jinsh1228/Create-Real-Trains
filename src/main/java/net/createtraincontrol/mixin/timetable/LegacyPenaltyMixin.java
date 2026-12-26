package net.createtraincontrol.mixin.timetable;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.simibubi.create.content.trains.entity.Navigation;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.signal.TrackEdgePoint;
import net.createtraincontrol.timetable.LegacyPenalty;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Create 6.0.10 accounts for the initial edge separately from subsequent frontier entries. */
@Mixin(value = Navigation.class, remap = false)
public abstract class LegacyPenaltyMixin {
    @Unique private static final String CRT_SEARCH = "search(DDZLjava/util/ArrayList;Lcom/simibubi/create/content/trains/entity/Navigation$StationTest;)V";
    @Unique private static final String CRT_POINT = "Lcom/simibubi/create/content/trains/signal/TrackEdgePoint;canNavigateVia(Lcom/simibubi/create/content/trains/graph/TrackNode;)Z";
    @Shadow public Train train;

    @ModifyExpressionValue(method = CRT_SEARCH, require = 0, at = @At(value = "INVOKE", target = CRT_POINT, ordinal = 0))
    private boolean crt$initialRouteCost(boolean allowed, @Local(name = "costRelevant") boolean costs,
                                        @Local(name = "point") TrackEdgePoint point,
                                        @Local(name = "initialPenalty") LocalIntRef total) {
        if (allowed && costs && point instanceof LegacyPenalty marker) {
            total.set(total.get() + marker.cost(train));
        }
        return allowed;
    }

    @ModifyExpressionValue(method = CRT_SEARCH, require = 0, at = @At(value = "INVOKE", target = CRT_POINT, ordinal = 1))
    private boolean crt$nextRouteCost(boolean allowed, @Local(name = "costRelevant") boolean costs,
                                     @Local(name = "point") TrackEdgePoint point,
                                     @Local(name = "newPenalty") LocalIntRef total) {
        if (allowed && costs && point instanceof LegacyPenalty marker) {
            total.set(total.get() + marker.cost(train));
        }
        return allowed;
    }
}
