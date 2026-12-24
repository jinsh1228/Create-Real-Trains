package net.createrealtrain;

import com.google.common.collect.Table;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class E235CellBlock extends Block {
    static final IntegerProperty PROFILE = IntegerProperty.create("profile", 0, E235Layout.PALETTE.size() - 1);
    static final BooleanProperty OPEN = BooleanProperty.create("open");
    static final BooleanProperty TRANSITING = BooleanProperty.create("transiting");

    // Set while Block's constructor builds its state definition. Do not reinitialise
    // after super() or construct another index for every state.
    private BlockState[] transitions;

    public Table<Property<?>,Comparable<?>,BlockState> neighbours(BlockState current,Collection<BlockState> states) {
        if (transitions==null) transitions=E235CellTransitions.index(states);
        return new E235CellTransitions(transitions,current);
    }

    E235CellBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(PROFILE, 0).setValue(OPEN, false).setValue(TRANSITING,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PROFILE, OPEN, TRANSITING);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        var surfaces = E235Layout.PALETTE.get(s.getValue(PROFILE));
        return E235Layout.withRoof(l,p,s.getValue(OPEN) ? surfaces.openTarget() : surfaces.closed());
    }
    @Override public VoxelShape getCollisionShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) {
        var surfaces = E235Layout.PALETTE.get(s.getValue(PROFILE));
        return E235Layout.withRoof(l,p,(s.getValue(OPEN) != s.getValue(TRANSITING)) ? surfaces.open() : surfaces.closed());
    }
}

