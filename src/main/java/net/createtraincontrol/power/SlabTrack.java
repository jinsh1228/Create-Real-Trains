package net.createtraincontrol.power;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackMaterialFactory;
import com.simibubi.create.content.trains.track.TrackShape;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tohoku-style concrete slab bed. Create still places the rails, owns curves and routes trains. */
public final class SlabTrack {
    private static final String ID = "shinkansen_slab_track";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateTrainControl.MOD_ID);
    public static final DeferredBlock<TrackBlock> BLOCK = BLOCKS.register(ID, SlabTrack::create);
    public static final DeferredItem<TrackBlockItem> ITEM = RailBlocks.ITEMS.registerItem(ID,
        properties -> new TrackBlockItem(BLOCK.get(), properties));
    public static final TrackMaterial MATERIAL = TrackMaterialFactory.make(CreateTrainControl.location(ID))
        .lang("Shinkansen Slab Track")
        .block(() -> BLOCK::get)
        .customBlockFactory(SlabBlock::new)
        .trackType(TrackMaterial.TrackType.STANDARD)
        .particle(CreateTrainControl.location("block/" + ID))
        .customModels(() -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/tie")),
            () -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/segment_left")),
            () -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/segment_right")))
        .noRecipeGen()
        .build();

    private SlabTrack() {}

    /** Only the chunk mesh changes. The block states, graph and placement are Create's own. */
    private static final class SlabBlock extends TrackBlock {
        SlabBlock(BlockBehaviour.Properties properties, TrackMaterial material) {
            super(properties, material);
        }

        @Override
        protected boolean skipRendering(BlockState state, BlockState adjacent, Direction face) {
            var shape = state.getValue(SHAPE);
            if ((shape == TrackShape.XO && face.getAxis() == Direction.Axis.X
                    || shape == TrackShape.ZO && face.getAxis() == Direction.Axis.Z)
                    && adjacent.is(this) && adjacent.getValue(SHAPE) == shape) return true;
            return super.skipRendering(state, adjacent, face);
        }

        // WeightedBakedModel in 1.21.1 selects abs((int) nextLong()) modulo total weight.
        // The two concrete finishes and the joint have weights 3/3/1 (straight), 2/2/1
        // (diagonal). These seeds select slots 0/0, 4/2, 6/4 respectively. Keeping the
        // usual weighted models gives other renderers the same average slab length.
        private static final long CONCRETE = 0, WEATHERED = 18, JOINT = 52;

        @Override
        protected long getSeed(BlockState state, BlockPos pos) {
            var shape = state.getValue(SHAPE);
            int pitch = switch (shape) {
                case XO, ZO -> 7;
                case PD, ND -> 5;
                default -> 0;
            };
            if (pitch == 0) return super.getSeed(state, pos);
            int along = shape == TrackShape.XO ? pos.getX() : pos.getZ();
            if (Math.floorMod(along, pitch) == 2) return JOINT;
            return (super.getSeed(state, pos) & 1) == 0 ? CONCRETE : WEATHERED;
        }
    }

    private static TrackBlock create() {
        return MATERIAL.createBlock(BlockBehaviour.Properties.ofFullCopy(AllBlocks.TRACK.get()));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        bus.addListener((BlockEntityTypeAddBlocksEvent event) -> {
            var type = AllBlockEntityTypes.TRACK.get();
            if (!type.isValid(BLOCK.get().defaultBlockState())) event.modify(type, BLOCK.get());
        });
    }
}
