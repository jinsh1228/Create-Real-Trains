package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.trains.bogey.BogeySizes;
import com.simibubi.create.content.trains.bogey.BogeyStyle;
import net.createrealtrain.client.E235BogeyVisual;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.function.Supplier;

public final class E235Stock {
    private static final String MOD = "create_real_trains";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD);
    static final ResourceLocation BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "tr264");
    static final ResourceLocation MOTOR_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "dt80");
    static final ResourceLocation TRAILER_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "tr255a");
    static final ResourceLocation SEIBU_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "fs072");
    static final ResourceLocation SEIBU_MOTOR_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "fs372a");
    static final ResourceLocation E5_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "tr7008");
    static final ResourceLocation E5_MOTOR_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "dt209");
    public static final Supplier<Item> E5_CAB = e5("e5_cab");
    public static final Supplier<Item> E5_MOTOR = e5("e5_motor");
    public static final Supplier<Item> E5_GREEN = e5("e5_green");
    public static final Supplier<Item> E5_GRAN = e5("e5_granclass");

    static final ResourceLocation N700S_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "ttr7005");
    static final ResourceLocation N700S_MOTOR_BOGEY = ResourceLocation.fromNamespaceAndPath(MOD, "tdt207");
    public static final Supplier<Item> N700S_CAB = n700s("n700s_cab");
    public static final Supplier<Item> N700S_MOTOR = n700s("n700s_motor");
    public static final Supplier<Item> N700S_GREEN = n700s("n700s_green");
    public static final Supplier<Item> N700S_REAR = n700s("n700s_rear");

    private static Supplier<Item> n700s(String id) {
        return ITEMS.register(id, () -> new E235CarItem(new Item.Properties().stacksTo(1), false, false, true));
    }

    private static Supplier<Item> e5(String id) {
        return ITEMS.register(id, () -> new E235CarItem(new Item.Properties().stacksTo(1), false, true));
    }

    public static final Supplier<Block> BODY = BLOCKS.register("e235_body", () -> new Marker(properties()));
    static final Supplier<Block> TRACTION_BUS = BLOCKS.register("formation_traction_bus", () -> new Marker(properties()));
    static final Supplier<E235CellBlock> CELL = BLOCKS.register("e235_surface", () -> new E235CellBlock(properties().dynamicShape()));
    static final Supplier<E235ControlsBlock> CONTROLS = BLOCKS.register("e235_desk", () -> new E235ControlsBlock(properties()));
    public static final Supplier<Item> KIT = ITEMS.register("e235_1000_kit", E235Variant.Kit::new);
    public static final Supplier<Item> ATOS = ITEMS.register("atos_console",
        () -> new net.createrealtrain.integration.AtosConsole(new Item.Properties().stacksTo(1)));
    public static final Supplier<Item> CAR = ITEMS.register("e235_0", () -> new E235CarItem(new Item.Properties().stacksTo(1)));
    public static final Supplier<Item> MOTOR = ITEMS.register("e235_motor", () -> new E235CarItem(new Item.Properties().stacksTo(1)));
    public static final Supplier<Item> TRAILER = ITEMS.register("e235_saha_4611", () -> new E235CarItem(new Item.Properties().stacksTo(1)));
    public static final Supplier<Item> SEIBU_CAB = ITEMS.register("seibu_2071_cab",
        () -> new E235CarItem(new Item.Properties().stacksTo(1), true));
    public static final Supplier<Item> SEIBU_MOTOR = ITEMS.register("seibu_2071_motor",
        () -> new E235CarItem(new Item.Properties().stacksTo(1), true));

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().noOcclusion().strength(-1, 3600000).noLootTable();
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener(E235Stock::setup);
        bus.addListener(E235Stock::creativeTab);
        bus.addListener(net.createrealtrain.integration.AtosConsole::register);
        bus.addListener(E235Formation::packets);
        bus.addListener(E235DoorCycle::packets);
        bus.addListener(E5Seats::packets);
        bus.addListener(N700SSeats::packets);
        bus.addListener(E5Baggage::packets);
        bus.addListener(ImpactBurst::packets);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(E235BogeyMigration::started);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(E235Interaction::startTracking);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(E5AutomaticDoors::tick);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(E235Clearance::finish);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(DeckJump::begin);
        bus.addListener(net.createrealtrain.audio.HornSignal::register);
        bus.addListener(net.createrealtrain.audio.DepartureRequest::register);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            var interaction = new E235Interaction();
            MovingInteractionBehaviour.REGISTRY.register(CELL.get(), interaction);
            MovingInteractionBehaviour.REGISTRY.register(CONTROLS.get(), interaction);
            // Use Create wheel physics while the car meshes draw their own running gear.
            for (var id : java.util.List.of(BOGEY,MOTOR_BOGEY,TRAILER_BOGEY,SEIBU_BOGEY,SEIBU_MOTOR_BOGEY,E5_BOGEY,E5_MOTOR_BOGEY,N700S_BOGEY,N700S_MOTOR_BOGEY)) {
                new BogeyStyle.Builder(id,id).size(BogeySizes.SMALL,AllBlocks.SMALL_BOGEY,
                    () -> E235BogeyVisual::renderer).build();
            }
        });
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            event.accept(CAR.get());
            event.accept(MOTOR.get());
            event.accept(TRAILER.get());
            event.accept(KIT.get());
            event.accept(ATOS.get());
            event.accept(SEIBU_CAB.get());
            event.accept(SEIBU_MOTOR.get());
            event.accept(E5_CAB.get());
            event.accept(E5_MOTOR.get());
            event.accept(E5_GREEN.get());
            event.accept(E5_GRAN.get());
            event.accept(N700S_CAB.get());
            event.accept(N700S_MOTOR.get());
            event.accept(N700S_GREEN.get());
            event.accept(N700S_REAR.get());
        }
    }

    static boolean cabStyle(ResourceLocation style) { return style.equals(BOGEY) || style.equals(SEIBU_BOGEY) || style.equals(E5_BOGEY) || style.equals(N700S_BOGEY); }
    static boolean intermediateStyle(ResourceLocation style) {
        return style.equals(MOTOR_BOGEY) || style.equals(TRAILER_BOGEY) || style.equals(SEIBU_MOTOR_BOGEY) || style.equals(E5_MOTOR_BOGEY) || style.equals(N700S_MOTOR_BOGEY);
    }

    private static final class Marker extends Block {
        Marker(Properties properties) { super(properties); }
        @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
        @Override public VoxelShape getShape(BlockState s, BlockGetter l, BlockPos p, CollisionContext c) { return Shapes.empty(); }
    }

    private E235Stock() {}
}

