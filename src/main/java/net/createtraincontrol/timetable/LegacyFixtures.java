package net.createtraincontrol.timetable;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import net.createtraincontrol.CreateTrainControl;
import com.simibubi.create.content.trains.track.TrackTargetingBlockItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Read compatibility for placed equipment. These blocks are deliberately absent from the creative catalogue. */
public final class LegacyFixtures {
    static final List<String> DISPLAYS = List.of("advanced_display", "advanced_display_block", "advanced_display_panel",
        "advanced_display_slab", "advanced_display_small", "advanced_display_half_panel", "advanced_display_sloped");
    private static final String SOURCE = LegacyTimetable.HANDSET.getNamespace();
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CreateTrainControl.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CreateTrainControl.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, CreateTrainControl.MOD_ID);
    static final Supplier<LegacyAnchor> ANCHOR = BLOCKS.register("legacy_penalty_anchor", LegacyAnchor::new);
    static final Supplier<BlockEntityType<LegacyAnchor.Entity>> ANCHOR_TYPE = TYPES.register("legacy_penalty_anchor",
        () -> BlockEntityType.Builder.of(LegacyAnchor.Entity::new, ANCHOR.get()).build(null));
    static final Supplier<BlockEntityType<FixtureData>> TYPE = TYPES.register("legacy_station_fixture",
        () -> BlockEntityType.Builder.of(FixtureData::new, BLOCKS.getEntries().stream().map(h -> h.get())
            .filter(Fixture.class::isInstance).toArray(Block[]::new)).build(null));

    private LegacyFixtures() {}

    public static boolean isRecoveryItem(Item item) {
        return item instanceof BlockItem block && (block.getBlock() instanceof Fixture || block.getBlock() instanceof LegacyAnchor);
    }

    public static void register(IEventBus bus) {
        for (String name : DISPLAYS) {
            add(name, Display::new);
        }
        add("train_station_clock", Clock::new);
        add("navigator_lectern", Desk::new);
        ITEMS.registerItem("legacy_penalty_anchor", props -> new TrackTargetingBlockItem(ANCHOR.get(), props, LegacyPenalty.TYPE));
        if (!ModList.get().isLoaded(SOURCE)) {
            var marker = CreateTrainControl.location("legacy_penalty_anchor");
            BLOCKS.addAlias(ResourceLocation.fromNamespaceAndPath(SOURCE, "penalty_anchor"), marker);
            ITEMS.addAlias(ResourceLocation.fromNamespaceAndPath(SOURCE, "penalty_anchor"), marker);
            TYPES.addAlias(ResourceLocation.fromNamespaceAndPath(SOURCE, "penalty_anchor_block_entity"), marker);
            for (var name : List.of("advanced_display", "train_station_clock", "navigator_lectern")) {
                TYPES.addAlias(ResourceLocation.fromNamespaceAndPath(SOURCE, name + "_block_entity"),
                    CreateTrainControl.location("legacy_station_fixture"));
            }
        }
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
    }

    private static void add(String name, Supplier<Fixture> factory) {
        var block = BLOCKS.register("legacy_" + name, factory);
        ITEMS.registerSimpleBlockItem(block);
        if (!ModList.get().isLoaded(SOURCE)) {
            var old = ResourceLocation.fromNamespaceAndPath(SOURCE, name);
            BLOCKS.addAlias(old, block.getId());
            if (!name.equals("navigator_lectern")) {
                ITEMS.addAlias(old, block.getId());
            }
        }
    }

    enum Side implements StringRepresentable {
        FRONT, BOTH;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    enum Alignment implements StringRepresentable {
        CENTER, NEGATIVE, POSITIVE;
        public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);
    static final EnumProperty<Alignment> Y = EnumProperty.create("y_alignment", Alignment.class);
    static final EnumProperty<Alignment> Z = EnumProperty.create("z_alignment", Alignment.class);
    static final BooleanProperty DOUBLE = BooleanProperty.create("double");

    static class Fixture extends Block implements EntityBlock {
        Fixture() {
            super(Properties.ofFullCopy(Blocks.IRON_BLOCK).noOcclusion().strength(2));
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new FixtureData(pos, state);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            var state = defaultBlockState();
            return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite()) : state;
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer owner) {
                if (this instanceof Clock) {
                    owner.sendSystemMessage(Component.literal(Timetable.clock(Timetable.now())));
                } else {
                    if (this instanceof Display) {
                        owner.sendSystemMessage(Component.translatable("create_real_trains.route.bind"));
                    }
                    PassengerRoutes.open(owner);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
            var stack = new ItemStack(this);
            if (builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof FixtureData data) {
                data.saveToItem(stack, builder.getLevel().registryAccess());
            }
            return List.of(stack);
        }
    }

    static final class Display extends Fixture {
        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.UP, BlockStateProperties.DOWN, SIDE, Y, Z);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getStepX() != 0
                ? box(6, 2, 0, 10, 14, 16) : box(0, 2, 6, 16, 14, 10);
        }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                  Player player, InteractionHand hand, BlockHitResult hit) {
            var label = stack.get(DataComponents.CUSTOM_NAME);
            if (!stack.is(Items.PAPER) || label == null || !player.mayBuild() || !level.mayInteract(player, pos)) {
                return super.useItemOn(stack, state, level, pos, player, hand, hit);
            }
            if (player instanceof ServerPlayer owner && level.getBlockEntity(pos) instanceof FixtureData data) {
                String name = label.getString();
                if (valid(name) && Timetable.knownStations().contains(name) && !Timetable.station(name).hidden()) {
                    data.filter = name;
                    data.setChanged();
                    level.sendBlockUpdated(pos, state, state, UPDATE_CLIENTS);
                    owner.sendSystemMessage(Component.translatable("create_real_trains.route.bound", name));
                } else {
                    owner.sendSystemMessage(Component.translatable("create_real_trains.route.unknown", name));
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    static final class Clock extends Fixture {
        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING, DOUBLE);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).getStepX() != 0
                ? box(6, 2, 1, 10, 14, 15) : box(1, 2, 6, 15, 14, 10);
        }
    }

    static final class Desk extends Fixture {
        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(BlockStateProperties.HORIZONTAL_FACING, BlockStateProperties.POWERED, BlockStateProperties.HAS_BOOK);
        }
    }

    private static boolean valid(String text) {
        return !text.isBlank() && text.length() <= 256 && text.codePoints().noneMatch(Character::isISOControl);
    }

    public static final class FixtureData extends BlockEntity {
        private CompoundTag saved = new CompoundTag();
        private String filter = "";

        FixtureData(BlockPos pos, BlockState state) {
            super(TYPE.get(), pos, state);
        }

        String filter() { return filter; }

        @Override
        protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.loadAdditional(tag, lookup);
            if (tag.contains("CrtNavigatorData", Tag.TAG_COMPOUND)) {
                saved = tag.getCompound("CrtNavigatorData").copy();
                filter = tag.getString("CrtStation");
            } else {
                saved = tag.copy();
                for (String metadata : List.of("id", "x", "y", "z", "keepPacked")) saved.remove(metadata);
                filter = tag.getString("Filter");
            }
            if (!valid(filter)) filter = "";
        }

        @Override
        protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.saveAdditional(tag, lookup);
            tag.put("CrtNavigatorData", saved.copy());
            tag.putString("CrtStation", filter);
        }

        @Override
        public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
            var tag = new CompoundTag();
            // Never send archived settings, owner data or arbitrary display payloads to watching clients.
            if (getBlockState().getBlock() instanceof Display && Timetable.knownStations().contains(filter)
                    && !Timetable.station(filter).hidden()) {
                tag.putString("Filter", filter);
            }
            return tag;
        }

        @Override
        public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }
}
