package net.createtraincontrol.power;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A 3 x 3 x 4 transformer has one kinetic block entity at its bottom centre. Cells 3 and 5
 * are open at the shaft ends. Cell 22 carries the upper model. No part stores a second supply.
 */
public final class SubstationPart extends Block {
    static final int COUNT = 36;
    static final IntegerProperty PART = IntegerProperty.create("part", 0, COUNT - 1);
    private static final VoxelShape[] SHAPES = new VoxelShape[COUNT];

    static {
        for (int i = 0; i < COUNT; i++) {
            int z = i / 3 % 3 - 1;
            int x = i % 3 - 1;
            int y = i / 9;
            if (y < 3) {
                double inset = y == 0 ? .25 : y == 1 ? 2 : 4.5;
                SHAPES[i] = box(x == -1 ? .25 : 0, 0, z == -1 ? inset : 0,
                    x == 1 ? 15.75 : 16, 16, z == 1 ? 16 - inset : 16);
                continue;
            }
            // The top layer contains three narrow bushings in front of the rear conservator.
            // Keep the gaps selectable through the model instead of filling the air between them.
            double bushing = 8 - 4 * x;
            double left = x == -1 ? 3.25 : 0;
            double right = x == 1 ? 12.75 : 16;
            double tankHeight = x == 0 ? 6.75 : 6;
            SHAPES[i] = switch (z) {
                case -1 -> box(bushing - 3, 0, 12, bushing + 3, 11.25, 16);
                case 1 -> box(left, 0, 0, right, tankHeight, 8.25);
                default -> Shapes.or(box(bushing - 3, 0, 0, bushing + 3, 11.25, 2),
                    box(bushing - .75, 0, 2, bushing + .75, 11.25, 7.25),
                    box(left, 0, 10.75, right, tankHeight, 16));
            };
        }
    }

    SubstationPart() {
        super(RailBlocks.metal().pushReaction(PushReaction.BLOCK).noLootTable());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(PART)];
    }

    static boolean occupied(int i) {
        return i < 3 || i > 5;
    }

    static BlockPos cell(BlockPos center, int i) {
        return center.offset(i % 3 - 1, i / 9, i / 3 % 3 - 1);
    }

    static BlockPos center(BlockPos pos, int i) {
        return pos.offset(1 - i % 3, -i / 9, 1 - i / 3 % 3);
    }

    private static BlockPos owner(Level level, BlockPos pos, BlockState state) {
        int i = state.getValue(PART);
        BlockPos root = center(pos, i);
        return occupied(i) && level.getBlockState(root).is(RailBlocks.SUBSTATION.get()) ? root : null;
    }

    static void clear(ServerLevel level, BlockPos root) {
        // The root has already been replaced. Each filler points back to this exact position
        // through its index. Other machines and both feed ports must be left untouched.
        for (int i = 0; i < COUNT; i++) {
            if (!occupied(i)) {
                continue;
            }
            var pos = cell(root, i);
            var state = level.getBlockState(pos);
            if (state.is(RailBlocks.SUBSTATION_PART.get()) && state.getValue(PART) == i) {
                level.removeBlock(pos, false);
            }
        }
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(RailBlocks.SUBSTATION.get());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        var root = owner(level, pos, state);
        return root == null ? InteractionResult.PASS
            : RailBlocks.SUBSTATION.get().useWithoutItem(level.getBlockState(root), level, root, player, hit);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
                                       boolean willHarvest, FluidState fluid) {
        if (level instanceof ServerLevel server) {
            var root = owner(server, pos, state);
            if (root != null) {
                // Player harvesting requests loot after removal, by which time the owner is gone.
                return server.mayInteract(player, root) && server.destroyBlock(root, willHarvest && !player.isCreative(), player);
            }
        }
        return super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        // World destruction and explosions request loot before removal. Orphans never drop a machine.
        var origin = builder.getOptionalParameter(LootContextParams.ORIGIN);
        var level = builder.getLevel();
        var root = origin == null ? null : owner(level, BlockPos.containing(origin), state);
        return root == null ? List.of() : level.getBlockState(root).getDrops(builder);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!replacement.is(this) && level instanceof ServerLevel server) {
            var root = owner(server, pos, state);
            if (root != null) {
                server.removeBlock(root, false);
            }
        }
        super.onRemove(state, level, pos, replacement, moved);
    }

    /** Only regular item placement expands the footprint. Commands and existing saves keep their exact blocks. */
    static final class PlacementItem extends BlockItem {
        PlacementItem(Properties properties) {
            super(RailBlocks.SUBSTATION.get(), properties);
        }

        @Override
        protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
            var level = context.getLevel();
            var root = context.getClickedPos();
            var player = context.getPlayer();
            var incoming = RailBlocks.SUBSTATION_PART.get().defaultBlockState();
            var collision = player == null ? CollisionContext.empty() : CollisionContext.of(player);
            var previous = new BlockState[COUNT];
            previous[4] = level.getBlockState(root);
            for (int i = 0; i < COUNT; i++) {
                if (!occupied(i)) {
                    continue;
                }
                var pos = cell(root, i);
                if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.hasChunkAt(pos) || player != null && (!level.mayInteract(player, pos)
                    || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))) {
                    return false;
                }
                previous[i] = level.getBlockState(pos);
                if (previous[i].hasBlockEntity() || !previous[i].canBeReplaced()
                    || !level.isUnobstructed(incoming.setValue(PART, i), pos, collision)) {
                    return false;
                }
            }
            if (!super.placeBlock(context, state)) {
                return false;
            }
            if (level.isClientSide) {
                return true;
            }
            for (int i = 0; i < COUNT; i++) {
                if (!occupied(i)) {
                    continue;
                }
                var pos = cell(root, i);
                var part = incoming.setValue(PART, i);
                if (level.getBlockState(pos) != previous[i] || !level.setBlock(pos, part, Block.UPDATE_ALL)) {
                    // A neighbour may have changed during placement. Restore only cells we wrote.
                    if (level.getBlockState(root).is(getBlock())) {
                        level.setBlock(root, previous[4], Block.UPDATE_ALL);
                    }
                    for (int j = 0; j < i; j++) {
                        if (occupied(j) && !previous[j].isAir() && level.getBlockState(cell(root, j)).isAir()) {
                            level.setBlock(cell(root, j), previous[j], Block.UPDATE_ALL);
                        }
                    }
                    return false;
                }
            }
            return true;
        }
    }
}
