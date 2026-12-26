package net.createtraincontrol.platformsign;

import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.*;

/** A double-sided, suspended platform marker. The centre mounting block owns both faces. */
public final class PlatformSigns {
    private static final String ID = CreateTrainControl.MOD_ID;
    private static final String NAME = "platform_sign";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    public static final DeferredBlock<Panel> SIGN = BLOCKS.register(NAME, Panel::new);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<Display>> TYPE =
        TYPES.register(NAME, () -> BlockEntityType.Builder.of(Display::new, SIGN.get()).build(null));
    public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;

    public static final EnumProperty<Design> DESIGN = EnumProperty.create("design", Design.class);

    /** The housing belongs to the block state so the chunk mesh follows edits on both logical sides. */
    public enum Design implements StringRepresentable {
        CLASSIC("classic", false), NIPPORI("nippori", false), TOKYO("tokyo", true),
        TOKAI("tokai", true), OKAYAMA("okayama", true), HARUDA("haruda", false);

        final String key;
        final boolean slim;

        Design(String key, boolean slim) {
            this.key = key;
            this.slim = slim;
        }

        @Override public String getSerializedName() { return key; }
        Component nameLabel() { return label("design." + key); }
    }

    public static void register(IEventBus bus) {
        ITEMS.registerSimpleBlockItem(NAME, SIGN);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TYPES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey().location().equals(CreateTrainControl.location("main"))) e.accept(SIGN.get().asItem());
        });
        bus.addListener((RegisterPayloadHandlersEvent e) -> e.registrar("18").playToServer(
            Edit.TYPE, Edit.CODEC, (edit, ctx) -> ctx.enqueueWork(() -> {
                if (!edit.apply(ctx.player())) ctx.player().displayClientMessage(label("conflict"), true);
            })));
    }

    static Component label(String key) {
        return Component.translatable("platform_sign.create_real_trains." + key);
    }

    public static final class Panel extends Block implements EntityBlock {
        private static final VoxelShape NS = box(0, 0, 6, 16, 14, 10);
        private static final VoxelShape EW = box(6, 0, 0, 10, 14, 16);

        private static final VoxelShape SLIM_NS = box(0, 3, 6.5, 16, 13, 9.5);
        private static final VoxelShape SLIM_EW = box(6.5, 3, 0, 9.5, 13, 16);

        Panel() {
            super(Properties.of().strength(2).sound(SoundType.METAL).noOcclusion());
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(DESIGN, Design.CLASSIC));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(FACING, DESIGN);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override protected BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override protected BlockState mirror(BlockState state, Mirror mirror) {
            return state.rotate(mirror.getRotation(state.getValue(FACING)));
        }

        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Display(pos, state);
        }

        @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            boolean ns = state.getValue(FACING).getAxis() == Direction.Axis.Z;
            if (state.getValue(DESIGN).slim) return ns ? SLIM_NS : SLIM_EW;
            return ns ? NS : EW;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!player.mayBuild() || player.isSpectator()) return InteractionResult.PASS;
            if (level.isClientSide && level.getBlockEntity(pos) instanceof Display display) PlatformEditor.open(display);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    record Face(String platform, int color, String routeJa, String routeEn, String directionJa, String directionEn) {
        static final Face DEFAULT = new Face("1", 0x80c241, "山手線", "Yamanote Line",
            "池袋・新宿・渋谷方面", "for Ikebukuro, Shinjuku & Shibuya");

        private static boolean clean(String s, int limit) {
            return s.length() <= limit && s.codePoints().noneMatch(ch -> ch == 167 || Character.isISOControl(ch)
                || Character.getType(ch) == Character.FORMAT || Character.getType(ch) == Character.SURROGATE);
        }

        boolean valid() {
            return clean(platform, 5) && !platform.isBlank() && (color & 0xff000000) == 0
                && clean(routeJa, 48) && clean(routeEn, 48) && clean(directionJa, 80) && clean(directionEn, 80)
                && (!routeJa.isBlank() || !routeEn.isBlank());
        }
    }

    public static final class Display extends BlockEntity {
        Face face = Face.DEFAULT;
        long revision;

        Display(BlockPos pos, BlockState state) {
            super(TYPE.get(), pos, state);
        }

        @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.saveAdditional(tag, lookup);
            tag.putString("Platform", face.platform());
            tag.putInt("Color", face.color());
            tag.putString("RouteJa", face.routeJa());
            tag.putString("RouteEn", face.routeEn());
            tag.putString("DirectionJa", face.directionJa());
            tag.putString("DirectionEn", face.directionEn());
            tag.putLong("Revision", revision);
        }

        @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider lookup) {
            super.loadAdditional(tag, lookup);
            Face value = new Face(tag.getString("Platform"), tag.getInt("Color"), tag.getString("RouteJa"),
                tag.getString("RouteEn"), tag.getString("DirectionJa"), tag.getString("DirectionEn"));
            face = value.valid() ? value : Face.DEFAULT;
            revision = tag.getLong("Revision");
        }

        @Override public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
            return saveWithoutMetadata(lookup);
        }

        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
    }

    record Edit(BlockPos pos, long revision, Design design, Face face) implements CustomPacketPayload {
        static final Type<Edit> TYPE = new Type<>(CreateTrainControl.location("edit_platform_sign"));
        static final StreamCodec<RegistryFriendlyByteBuf, Edit> CODEC = StreamCodec.of((b, p) -> {
            b.writeBlockPos(p.pos);
            b.writeLong(p.revision);
            b.writeEnum(p.design);
            b.writeUtf(p.face.platform, 5);
            b.writeInt(p.face.color);
            b.writeUtf(p.face.routeJa, 48);
            b.writeUtf(p.face.routeEn, 48);
            b.writeUtf(p.face.directionJa, 80);
            b.writeUtf(p.face.directionEn, 80);
        }, b -> new Edit(b.readBlockPos(), b.readLong(), b.readEnum(Design.class), new Face(b.readUtf(5), b.readInt(), b.readUtf(48),
            b.readUtf(48), b.readUtf(80), b.readUtf(80))));

        @Override public Type<Edit> type() { return TYPE; }

        boolean apply(Player player) {
            var level = player.level();
            if (!player.isAlive() || !player.mayBuild() || player.isSpectator() || !face.valid()
                || !pos.closerToCenterThan(player.position(), 8) || !level.hasChunkAt(pos)
                || !level.mayInteract(player, pos) || !(level.getBlockEntity(pos) instanceof Display sign)
                || sign.revision != revision) return false;
            var previous = sign.getBlockState();
            var next = previous.setValue(DESIGN, design);
            if (previous != next && !level.setBlock(pos, next, Block.UPDATE_CLIENTS)) return false;
            sign.face = face;
            sign.revision++;
            sign.setChanged();
            level.sendBlockUpdated(pos, previous, next, Block.UPDATE_CLIENTS);
            return true;
        }
    }

    private PlatformSigns() {}
}
