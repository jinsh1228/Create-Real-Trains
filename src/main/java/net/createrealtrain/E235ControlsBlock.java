package net.createrealtrain;

import com.simibubi.create.content.contraptions.actors.trainControls.ControlsBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A real Create control for movement and integrations which inspect the block class. */
final class E235ControlsBlock extends ControlsBlock {
    static final BooleanProperty J_SERIES = BooleanProperty.create("j_series");
    static final BooleanProperty SHINKANSEN = BooleanProperty.create("shinkansen");
    static final BooleanProperty COMPACT = BooleanProperty.create("compact");
    static final BooleanProperty SCALED = BooleanProperty.create("scaled");
    static final BooleanProperty SEIBU = BooleanProperty.create("seibu");

    E235ControlsBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(COMPACT,false).setValue(SCALED,false).setValue(SEIBU,false).setValue(SHINKANSEN,false).setValue(J_SERIES,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(COMPACT,SCALED,SEIBU,SHINKANSEN,J_SERIES);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        var layout = s.getValue(SHINKANSEN) ? E235Layout.e5(s.getValue(J_SERIES) ? Shinkansen.J + 1 : 1) : s.getValue(SEIBU) ? E235Layout.seibuLayout(false)
            : E235Layout.layout(false,s.getValue(SCALED) ? 4 : s.getValue(COMPACT) ? 3 : 2);
        return E235Layout.PALETTE.get(layout.cells.get(layout.controls).palette).closed();
    }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        return getShape(s,l,p,c);
    }
}

