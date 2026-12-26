package net.createtraincontrol.wayside;

import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.*;

public final class Wayside {
    private static final String ID = CreateTrainControl.MOD_ID;
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);

    public static final DeferredBlock<RouteController> CONTROLLER = BLOCKS.register("route_controller", RouteController::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RouteController.Box>> BOX =
        TYPES.register("route_controller", () -> BlockEntityType.Builder.of(RouteController.Box::new, CONTROLLER.get()).build(null));
    static {
        ITEMS.registerItem("route_controller", properties -> new com.simibubi.create.content.trains.track.TrackTargetingBlockItem(
            CONTROLLER.get(), properties, net.createtraincontrol.registry.CTTrains.ROUTE));
    }

    public static final DeferredBlock<Module> THREE = module("signal_3", Kind.THREE);
    public static final DeferredBlock<Module> FOUR = module("signal_4", Kind.FOUR);
    public static final DeferredBlock<Module> FIVE = module("signal_5", Kind.FIVE);
    public static final DeferredBlock<Module> SHUNT = module("shunting_signal", Kind.SHUNT);
    public static final DeferredBlock<Module> NAME = module("signal_name", Kind.NAME);
    public static final DeferredBlock<Module> ROUTE = module("route_indicator", Kind.ROUTE);
    public static final DeferredBlock<Module> DEPARTURE = module("route_departure", Kind.DEPARTURE);
    public static final DeferredBlock<Module> HOME = module("route_home", Kind.HOME);
    public static final DeferredBlock<Module> MATRIX = module("route_matrix", Kind.MATRIX);
    public static final DeferredBlock<Module> YARD = module("route_shunt", Kind.YARD);
    public static final DeferredBlock<Module> ATS = module("ats_p_confirmation", Kind.ATS);
    public static final DeferredBlock<Module> BRIDGE = module("signal_bridge", Kind.BRIDGE);
    public static final DeferredBlock<Module> MAST = module("signal_mast", Kind.MAST);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SignalPanel>> PANEL =
        TYPES.register("wayside_panel", () -> BlockEntityType.Builder.of(SignalPanel::new,
            THREE.get(), FOUR.get(), FIVE.get(), SHUNT.get(), NAME.get(), ROUTE.get(), ATS.get(),
            DEPARTURE.get(), HOME.get(), MATRIX.get(), YARD.get()).build(null));

    private static DeferredBlock<Module> module(String name, Kind kind) {
        DeferredBlock<Module> block = BLOCKS.register(name, () -> kind.structure() ? new Module(kind) : new Module.Panel(kind));
        ITEMS.registerSimpleBlockItem(name, block);
        return block;
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey().location().equals(ResourceLocation.fromNamespaceAndPath(ID, "main")))
                ITEMS.getEntries().forEach(i -> e.accept(i.get()));
        });
    }

    private Wayside() {}
}
