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
    private static final ModConfigSpec.IntValue DC600 = range("dc600Distance", FeedBalance.DEFAULT.dc600());
    private static final ModConfigSpec.IntValue DC1500 = range("dc1500Distance", FeedBalance.DEFAULT.dc1500());
    private static final ModConfigSpec.IntValue AC20 = range("ac20Distance", FeedBalance.DEFAULT.ac20());
    private static final ModConfigSpec.IntValue AC25 = range("ac25Distance", FeedBalance.DEFAULT.ac25());
    private static final ModConfigSpec.DoubleValue IDLE = SETTINGS
        .comment("Fraction of nominal voltage lost at the reference distance with no traction load.")
        .defineInRange("idleVoltageDrop", FeedBalance.DEFAULT.idle(), 0, 1);
    private static final ModConfigSpec.DoubleValue LOADED = SETTINGS
        .comment("Additional drop per 3000 kW (10500 kW for 25 kV) at the reference distance.")
        .defineInRange("loadVoltageDrop", FeedBalance.DEFAULT.loaded(), 0, 1);
    private static final ModConfigSpec.BooleanValue STRICT = SETTINGS
        .comment("Shut down incompatible feeds sharing a wire until a manual neutral section separates them.")
        .define("requireManualNeutral", false);
    private static final ModConfigSpec CONFIG = SETTINGS.build();

    private static ModConfigSpec.IntValue range(String name, int distance) {
        return SETTINGS.comment("Reference distance along the wire in blocks. A relay resets this distance.")
            .defineInRange(name, distance, 16, 1_000_000);
    }

    static void updateBalance() {
        var current = FeedBalance.active;
        if (current.dc600() != DC600.get() || current.dc1500() != DC1500.get() || current.ac20() != AC20.get()
            || current.ac25() != AC25.get() || current.idle() != IDLE.get() || current.loaded() != LOADED.get()
            || current.explicitNeutral() != STRICT.get()) {
            FeedBalance.active = new FeedBalance(DC600.get(), DC1500.get(), AC20.get(), AC25.get(),
                IDLE.get(), LOADED.get(), STRICT.get());
        }
    }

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
        SlabTrack.register(bus);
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
                    plant.cycleMode(level);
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
        // Mode 0, 1 and 2 are already stored in worlds. Append new systems after them.
        private static final int AC_25_KV_50_HZ = 3;
        private static final int AC_25_KV_60_HZ = 4;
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
            return switch (mode) {
                case 1 -> 20_000;
                case 2 -> 600;
                case AC_25_KV_50_HZ, AC_25_KV_60_HZ -> RailPower.SHINKANSEN_VOLTS;
                default -> 1_500;
            };
        }

        String label() {
            return switch (mode) {
                case 1 -> "AC 20 kV";
                case AC_25_KV_50_HZ -> "AC 25 kV 50 Hz";
                case AC_25_KV_60_HZ -> "AC 25 kV 60 Hz";
                default -> "DC " + nominal() + " V";
            };
        }

        private void cycleMode(ServerLevel level) {
            int oldImpact = shaftImpact();
            mode = (mode + 1) % (AC_25_KV_60_HZ + 1);
            if (shaftImpact() != oldImpact && hasNetwork()) {
                getOrCreateNetwork().updateStressFor(this, calculateStressApplied());
            }
            // An overloaded shaft stops immediately. Do not publish its previous capacity.
            lastOutput = relay() ? 0 : capacityKW(rotaryKW());
            notifyUpdate();
            publish(level);
        }

        // Gameplay conversion of 1 SU to 1 kW. The high-speed mode draws the extra shaft load.
        private int shaftImpact() {
            if (relay()) {
                return 0;
            }
            return mode == AC_25_KV_60_HZ ? 80 : mode == AC_25_KV_50_HZ ? 48 : 16;
        }

        int rotaryKW() {
            return (int) (Math.abs(getSpeed()) * shaftImpact());
        }

        private int capacityKW(int rotary) {
            return rotary + Math.min(50_000, energy.getEnergyStored());
        }

        @Override
        public float calculateStressApplied() {
            lastStressApplied = shaftImpact();
            return lastStressApplied;
        }

        void publish(ServerLevel level) {
            RailPower.grid(level).publish(worldPosition, nominal(), relay(), lastOutput, mode == AC_25_KV_60_HZ);
        }

        @Override
        public void tick() {
            super.tick();
            if (!(level instanceof ServerLevel server)) {
                return;
            }
            if (!relay()) {
                int rotary = rotaryKW();
                int load = Math.max(1, (int) Math.ceil(RailPower.load(server, worldPosition)));
                int fe = Math.min(energy.getEnergyStored(), Math.max(0, load - rotary));
                lastOutput = capacityKW(rotary);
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
            int saved = tag.getInt("Mode");
            mode = saved >= 0 && saved <= AC_25_KV_60_HZ ? saved : 0;
            if (tag.contains("Buffer", 3)) {
                energy.deserializeNBT(lookup, tag.get("Buffer"));
            }
        }
    }

    private RailBlocks() { }
}
