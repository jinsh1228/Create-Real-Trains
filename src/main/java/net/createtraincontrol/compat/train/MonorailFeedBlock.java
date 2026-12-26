package net.createtraincontrol.compat.train;

import com.railwayteam.railways.content.custom_tracks.monorail.MonorailTrackBlock;
import com.railwayteam.railways.registry.CRTrackMaterials;
import com.simibubi.create.content.trains.track.TrackShape;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;

/** A straight Steam 'n' Rails feed beam connected to the common track power grid. */
public final class MonorailFeedBlock extends MonorailTrackBlock {
    public MonorailFeedBlock(Properties properties) {
        super(properties, CRTrackMaterials.MONORAIL);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return super.getStateForPlacement(context).setValue(SHAPE, context.getHorizontalDirection().getAxis() == Direction.Axis.X
            ? TrackShape.XO : TrackShape.ZO);
    }
}
