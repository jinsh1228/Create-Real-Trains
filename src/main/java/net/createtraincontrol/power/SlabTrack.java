package net.createtraincontrol.power;

import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackBlockItem;
import com.simibubi.create.content.trains.track.TrackMaterial;
import com.simibubi.create.content.trains.track.TrackMaterialFactory;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.world.level.block.state.BlockBehaviour;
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
        .trackType(TrackMaterial.TrackType.STANDARD)
        .particle(CreateTrainControl.location("block/" + ID))
        .customModels(() -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/tie")),
            () -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/segment_left")),
            () -> () -> PartialModel.of(CreateTrainControl.location("block/" + ID + "/segment_right")))
        .noRecipeGen()
        .build();

    private SlabTrack() {}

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
