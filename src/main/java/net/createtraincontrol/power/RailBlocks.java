package net.createtraincontrol.power;

import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.block.IBE;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.capabilities.*;
import net.neoforged.neoforge.common.*;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.registries.*;

public final class RailBlocks {
    private static final String ID = CreateTrainControl.MOD_ID;
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<StationCableItem> STATION_CABLE = ITEMS.registerItem("station_cable", StationCableItem::new);
    public static final DeferredItem<FeederItem> FEEDER_WIRE = ITEMS.registerItem("feeder_wire", FeederItem::new);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    public static final DeferredBlock<Plant> SUBSTATION = BLOCKS.register("railway_substation", () -> new Plant(false));
    public static final DeferredBlock<SubstationPart> SUBSTATION_PART =
        BLOCKS.register("railway_substation_part", SubstationPart::new);
    public static final DeferredBlock<Plant> RELAY = BLOCKS.register("relay_substation", () -> new Plant(true));
    public static final DeferredBlock<Block> MAST = BLOCKS.registerSimpleBlock("catenary_mast", metal());
    public static final DeferredBlock<PantographBlock> PANTOGRAPH = BLOCKS.register("pantograph", PantographBlock::new);
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<PantographBlock.Base>> COLLECTOR =
        TYPES.register("pantograph", () -> BlockEntityType.Builder.of(PantographBlock.Base::new,PANTOGRAPH.get()).build(null));
    public static final DeferredBlock<Block> MOTOR = BLOCKS.registerSimpleBlock("traction_motor", metal());
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PlantEntity>> PLANT =
        TYPES.register("railway_substation", () -> BlockEntityType.Builder.of(PlantEntity::new, SUBSTATION.get(), RELAY.get()).build(null));
    private static final ModConfigSpec.Builder SETTINGS = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue AUTO = SETTINGS.define("automaticCatenary", true);
    public static final ModConfigSpec.BooleanValue DAMAGE = SETTINGS.define("breakContactWire", false);
    public static final ModConfigSpec.IntValue SPACING = SETTINGS.defineInRange("mastSpacing", 24, CatenarySettings.MIN, CatenarySettings.MAX);
    private static final ModConfigSpec CONFIG = SETTINGS.build();

    static BlockBehaviour.Properties metal() {
        return BlockBehaviour.Properties.of().strength(3).noOcclusion().sound(SoundType.METAL);
    }

    public static void register(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, CONFIG, "create_real_trains-power.toml");
        for (var block : BLOCKS.getEntries()) {
            if (block == SUBSTATION) {
                ITEMS.registerItem(block.getId().getPath(), SubstationPart.PlacementItem::new);
            } else if (block != SUBSTATION_PART) {
                ITEMS.registerSimpleBlockItem(block.getId().getPath(), block);
            }
        }
        ITEMS.registerItem("electrified_track", ElectricTrackItem::new);
        BLOCKS.register(bus);
        TYPES.register(bus);
        ITEMS.register(bus);
        bus.addListener((RegisterCapabilitiesEvent event) -> event.registerBlockEntity(
            Capabilities.EnergyStorage.BLOCK, PLANT.get(), (plant, side) -> plant.relay() ? null : plant.energy));
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) ->
            event.enqueueWork(PantographBlock::register));
        bus.addListener(WireView::register);
        ContactArc.register(bus);
        bus.addListener(ContactHazard::register);
        NeoForge.EVENT_BUS.addListener(ContactHazard::tick);
        bus.addListener(CatenarySettings::register);
        NeoForge.EVENT_BUS.addListener(RailPower::tick);
        NeoForge.EVENT_BUS.addListener(RailPower::clear);
        NeoForge.EVENT_BUS.addListener(RailPower::broken);
    }

    public static final class Plant extends KineticBlock implements IBE<PlantEntity> {
        private final boolean relay;

        Plant(boolean relay) {
            super(relay ? metal() : metal().pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK));
            this.relay = relay;
        }

        public Direction.Axis getRotationAxis(BlockState state) {
            return Direction.Axis.X;
        }

        public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction side) {
            return !relay && side.getAxis() == Direction.Axis.X;
        }

        public Class<PlantEntity> getBlockEntityClass() {
            return PlantEntity.class;
        }

        public BlockEntityType<? extends PlantEntity> getBlockEntityType() {
            return PLANT.get();
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
            // Let a wire in the off hand get its turn before opening status or cycling modes.
            if (player.isHolding(FEEDER_WIRE.get()) || player.isHolding(STATION_CABLE.get())) return InteractionResult.PASS;
            if (world instanceof ServerLevel level && level.getBlockEntity(pos) instanceof PlantEntity plant) {
                if (player.isShiftKeyDown() && player.mayBuild() && level.mayInteract(player, pos)) {
                    plant.mode = (plant.mode + 1) % 3;
                    plant.setChanged();
                    plant.publish(level);
                }
                player.displayClientMessage(Component.literal(plant.label() + "  " + RailPower.status(level, pos)), true);
            }
            return InteractionResult.sidedSuccess(world.isClientSide);
        }

        @Override
        public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moving) {
            if (!state.is(next.getBlock()) && world instanceof ServerLevel level) {
                RailPower.remove(level, pos);
                if (!relay) {
                    SubstationPart.clear(level, pos);
                }
            }
            super.onRemove(state, world, pos, next, moving);
        }
    }

    public static final class PlantEntity extends KineticBlockEntity {
        int mode;
        private double lastOutput;
        final EnergyStorage energy = new EnergyStorage(500_000, 50_000, 0) {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                int received = super.receiveEnergy(amount, simulate);
                if (!simulate && received > 0) {
                    PlantEntity.this.setChanged();
                }
                return received;
            }
        };

        PlantEntity(BlockPos pos, BlockState state) {
            super(PLANT.get(), pos, state);
        }

        boolean relay() {
            return getBlockState().is(RELAY.get());
        }

        int nominal() {
            return mode == 1 ? 20000 : mode == 2 ? 600 : 1500;
        }

        String label() {
            return mode == 1 ? "AC 20 kV" : "DC " + nominal() + " V";
        }

        @Override
        public float calculateStressApplied() {
            return relay() ? 0 : 16;
        }

        void publish(ServerLevel level) {
            RailPower.publish(level, worldPosition, nominal(), relay(), lastOutput);
        }

        @Override
        public void tick() {
            super.tick();
            if (!(level instanceof ServerLevel server)) {
                return;
            }
            if (!relay()) {
                int rotary = (int) (Math.abs(getSpeed()) * 16);
                int load = Math.max(1, (int) Math.ceil(RailPower.load(server, worldPosition)));
                int fe = Math.min(energy.getEnergyStored(), Math.max(0, load - rotary));
                lastOutput = rotary + Math.min(50000, energy.getEnergyStored());
                if (fe > 0) {
                    energy.deserializeNBT(server.registryAccess(), net.minecraft.nbt.IntTag.valueOf(energy.getEnergyStored() - fe));
                    setChanged();
                }
            }
            publish(server);
        }

        @Override
        protected void write(CompoundTag tag, HolderLookup.Provider lookup, boolean client) {
            super.write(tag, lookup, client);
            tag.putInt("Mode", mode);
            tag.put("Buffer", energy.serializeNBT(lookup));
        }

        @Override
        protected void read(CompoundTag tag, HolderLookup.Provider lookup, boolean client) {
            super.read(tag, lookup, client);
            mode = Math.clamp(tag.getInt("Mode"), 0, 2);
            if (tag.contains("Buffer", 3)) {
                energy.deserializeNBT(lookup, tag.get("Buffer"));
            }
        }
    }

    private RailBlocks() { }
}
