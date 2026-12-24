package net.createrealtrain.platform;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.GlobalStation;
import com.simibubi.create.content.trains.station.StationBlockEntity;
import java.util.UUID;
import java.util.function.Supplier;
import net.createrealtrain.E235Stock;
import net.createtraincontrol.announce.audio.AudioPackets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** One physical Create station per circuit. Duplicate station names are intentional. */
public final class PlatformAlarm {
    private static final String MOD = "create_real_trains";
    private static final String LINK = "CRTPlatformSOS";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD);
    static final Supplier<AlarmBlock> BUTTON = BLOCKS.register("platform_sos_button", () -> new AlarmBlock(properties(), false));
    static final Supplier<AlarmBlock> SIGNAL = BLOCKS.register("platform_sos_signal", () -> new AlarmBlock(properties(), true));
    static final Supplier<BlockEntityType<AlarmUnit>> TYPE = ENTITIES.register("platform_sos",
        () -> BlockEntityType.Builder.of(AlarmUnit::new, BUTTON.get(), SIGNAL.get()).build(null));
    private static final Supplier<Item> BUTTON_ITEM = ITEMS.register("platform_sos_button",
        () -> new BlockItem(BUTTON.get(), new Item.Properties()));
    private static final Supplier<Item> SIGNAL_ITEM = ITEMS.register("platform_sos_signal",
        () -> new BlockItem(SIGNAL.get(), new Item.Properties()));

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().strength(2.5f,6).noOcclusion().sound(SoundType.METAL)
            .pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(BlockStateProperties.LIT) ? 10 : 0);
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
                e.accept(BUTTON_ITEM.get());
                e.accept(SIGNAL_ITEM.get());
            }
        });
        NeoForge.EVENT_BUS.addListener(PlatformAlarm::link);
        NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> AlarmState.get(e.getServer()).publish());
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent e) -> AlarmState.clear());
    }

    static GlobalStation find(ServerLevel world, UUID id) {
        if (id == null) return null;
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            var s = graph.getPoint(EdgePointType.STATION, id);
            if (s != null && world.dimension().equals(s.getBlockEntityDimension())) return s;
        }
        return null;
    }

    static void message(ServerPlayer player, String key, Object... args) {
        player.displayClientMessage(Component.translatable("message.create_real_trains.sos_" + key, args), true);
    }

    private static void link(PlayerInteractEvent.RightClickBlock event) {
        var stack = event.getItemStack();
        if (!event.getEntity().isShiftKeyDown() || !stack.is(E235Stock.ATOS.get())) return;
        var world = event.getLevel();
        BlockPos pos = event.getPos();
        var be = world.getBlockEntity(pos);
        if (!(be instanceof StationBlockEntity || be instanceof AlarmUnit)) return;
        event.setCancellationResult(InteractionResult.sidedSuccess(world.isClientSide));
        event.setCanceled(true);
        if (!(world instanceof ServerLevel level) || !(event.getEntity() instanceof ServerPlayer player)) return;
        if (!AudioPackets.mayEdit(player) || !level.mayInteract(player,pos)) {
            message(player, "permission");
            return;
        }
        if (be instanceof StationBlockEntity station) {
            var point = station.getStation();
            if (point == null) { message(player, "missing"); return; }
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.putUUID(LINK, point.id));
            message(player, "copied", point.name);
            return;
        }
        var tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!tag.hasUUID(LINK)) { message(player, "select"); return; }
        var point = find(level, tag.getUUID(LINK));
        if (point == null) { message(player, "missing"); return; }
        if (!((AlarmUnit)be).bind(level, point.id)) { message(player, "busy"); return; }
        message(player, "linked", point.name);
    }
    private PlatformAlarm() {}
}
