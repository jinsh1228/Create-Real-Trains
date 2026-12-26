package net.createtraincontrol.train;

import com.simibubi.create.content.trains.graph.TrackEdge;
import net.minecraft.resources.ResourceLocation;

/** Beam sections use the native rail grid without an overhead collector. */
public final class MonorailPower {
    private static final ResourceLocation MONORAIL = ResourceLocation.fromNamespaceAndPath("railways", "monorail");

    private MonorailPower() { }

    public static boolean isMonorail(TrackEdge edge) {
        return edge != null && !edge.isInterDimensional() && edge.getTrackMaterial().trackType.id.equals(MONORAIL);
    }
}
