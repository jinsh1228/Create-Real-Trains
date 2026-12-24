package net.createrealtrain.diy;

import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.api.behaviour.movement.MovementBehaviour;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.content.contraptions.actors.seat.SeatInteractionBehaviour;
import com.simibubi.create.content.contraptions.actors.seat.SeatMovementBehaviour;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class DiySeats {
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "create_real_trains");
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "create_real_trains");
    public static final Supplier<Block> SEAT = BLOCKS.register("e235_seat", () -> new SeatModule(
        BlockBehaviour.Properties.of().strength(.8f).sound(SoundType.WOOL).noOcclusion()));
    public static final Supplier<Block> HANDRAIL = BLOCKS.register("e235_seat_handrail", () -> new SeatEndRail(
        BlockBehaviour.Properties.of().strength(1.5f).sound(SoundType.METAL).noOcclusion(), false));
    public static final Supplier<Block> POLE = BLOCKS.register("e235_seat_pole", () -> new SeatEndRail(
        BlockBehaviour.Properties.of().strength(1.5f).sound(SoundType.METAL).noOcclusion(), true));
    private static final Supplier<Item> SEAT_ITEM = ITEMS.register("e235_seat", () -> new BlockItem(SEAT.get(), new Item.Properties()));
    private static final Supplier<Item> RAIL_ITEM = ITEMS.register("e235_seat_handrail", () -> new BlockItem(HANDRAIL.get(), new Item.Properties()));
    private static final Supplier<Item> POLE_ITEM = ITEMS.register("e235_seat_pole", () -> new BlockItem(POLE.get(), new Item.Properties()));

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(DiySeats::setup);
        bus.addListener(DiySeats::creativeTab);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            MovementBehaviour.REGISTRY.register(SEAT.get(), new SeatMovementBehaviour());
            MovingInteractionBehaviour.REGISTRY.register(SEAT.get(), new SeatInteractionBehaviour());
            BlockMovementChecks.registerAttachedCheck(SeatEndRail::connectedHalf);
        });
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            event.accept(SEAT_ITEM.get());
            event.accept(RAIL_ITEM.get());
            event.accept(POLE_ITEM.get());
        }
    }

    private DiySeats() {}
}
