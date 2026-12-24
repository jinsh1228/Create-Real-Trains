package net.createrealtrain.diy;

import java.util.function.Supplier;
import net.createrealtrain.platform.PlatformDoors;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DiyPassengerDoors {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "create_real_trains");
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "create_real_trains");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "create_real_trains");
    public static final Supplier<PassengerDoorBlock> DOOR = BLOCKS.register("e235_passenger_door", () ->
        new PassengerDoorBlock(BlockBehaviour.Properties.of().strength(2.5f, 6).sound(SoundType.METAL).noOcclusion(), false));
    public static final Supplier<Item> ITEM = ITEMS.register("e235_passenger_door", () -> new BlockItem(DOOR.get(), new Item.Properties()));
    static final Supplier<BlockEntityType<PassengerDoorController>> CONTROLLER = ENTITIES.register("diy_sliding_door",
        () -> BlockEntityType.Builder.of(PassengerDoorController::new, DOOR.get(), PlatformDoors.DIY_GATE.get()).build(null));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((FMLCommonSetupEvent event) -> event.enqueueWork(() -> PassengerDoorBlock.registerBehaviours(DOOR.get())));
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) event.accept(ITEM.get());
        });
        bus.addListener(PassengerDoorCue::register);
    }

    private DiyPassengerDoors() {}
}
