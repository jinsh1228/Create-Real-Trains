package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.track.ITrackBlock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Supplier;
import net.createrealtrain.E235Layout;
import net.createrealtrain.Shinkansen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** A single kit covers one door. Sneak-use fits all passenger openings on one side of a stopped car. */
public final class ShinkansenGates {
    private static final String MOD = "create_real_trains";
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, MOD);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, MOD);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, MOD);
    public static final Supplier<ShinkansenGateBlock> N700S = BLOCKS.register("n700s_platform_gate", ShinkansenGates::gate);
    public static final Supplier<ShinkansenGateBlock> E5 = BLOCKS.register("e5_platform_gate", ShinkansenGates::gate);
    public static final Supplier<BlockItem> N700S_ITEM = ITEMS.register("n700s_platform_gate", () -> new Kit(N700S.get()));
    public static final Supplier<BlockItem> E5_ITEM = ITEMS.register("e5_platform_gate", () -> new Kit(E5.get()));
    public static final Supplier<BlockEntityType<ShinkansenGate>> TYPE = ENTITIES.register("shinkansen_platform_gate",
        () -> BlockEntityType.Builder.of(ShinkansenGate::new, N700S.get(), E5.get()).build(null));

    private ShinkansenGates() {}

    private static ShinkansenGateBlock gate() {
        return new ShinkansenGateBlock(BlockBehaviour.Properties.of().strength(2.5f, 6).sound(SoundType.METAL)
            .noOcclusion().dynamicShape().noLootTable().pushReaction(PushReaction.BLOCK));
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
                event.accept(N700S_ITEM.get());
                event.accept(E5_ITEM.get());
            }
        });
    }

    private static final class Kit extends BlockItem {
        Kit(ShinkansenGateBlock block) { super(block, new Item.Properties()); }

        @Override public InteractionResult useOn(UseOnContext context) {
            var player = context.getPlayer();
            if (context.getClickedFace() != Direction.UP || player == null || !player.mayBuild())
                return InteractionResult.PASS;
            if (!(context.getLevel() instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            var deck = context.getClickedPos().above();
            var item = context.getItemInHand();
            if (player.isShiftKeyDown()) return fit(server, player, item, deck);
            return placeOpening(server, player, item, deck, towardTrack(server, deck, player.getDirection()));
        }
    }

    static Direction towardTrack(ServerLevel level, BlockPos deck, Direction look) {
        for (int turn = 0; turn < 4; turn++) {
            Direction direction = Direction.from2DDataValue((look.get2DDataValue() + turn) & 3);
            var pos = deck.relative(direction, 3).below(2);
            if (!level.hasChunkAt(pos)) continue;
            var state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ITrackBlock track)) continue;
            var axes = track.getTrackAxes(level, pos, state);
            if (axes.size() != 1) continue;
            var along = Vec3.atLowerCornerOf(direction.getClockWise().getNormal());
            if (Math.abs(axes.getFirst().normalize().dot(along)) > .998) return direction;
        }
        return look;
    }

    private static InteractionResult fit(ServerLevel level, Player player, ItemStack item, BlockPos deck) {
        var here = Vec3.atBottomCenterOf(deck);
        boolean j = item.is(N700S_ITEM.get());
        // A single bounded local query on placement only. Use actual vehicle doors,
        // including the opposite orientation of the last car and one-door Green cars.
        var cars = level.getEntitiesOfClass(CarriageContraptionEntity.class, new AABB(deck).inflate(20, 5, 20),
            car -> car.isAlive() && car.getCarriage() != null && car.getCarriage().train != null
                && !car.getCarriage().train.derailed && Math.abs(car.getCarriage().train.speed) <= .001
                && Shinkansen.number(car.getContraption()) != 0 && Shinkansen.n700(Shinkansen.number(car.getContraption())) == j);
        cars.sort(Comparator.comparingDouble(car -> PlatformDoors.carPoint(car, 0, 2, 0).distanceToSqr(here)));
        for (var car : cars) {
            var mid = PlatformDoors.carPoint(car, 0, 2, 0);
            var right = PlatformDoors.carPoint(car, 1, 2, 0).subtract(mid).normalize();
            var delta = mid.subtract(here);
            double across = delta.dot(right);
            if (Math.abs(delta.y) > .58 || Math.abs(Math.abs(across) - 3) > .34) continue;
            Direction facing = Direction.getNearest(across * right.x, 0, across * right.z);
            var axis = Vec3.atLowerCornerOf(facing.getClockWise().getNormal());
            if (Math.abs(right.dot(axis)) > .05 || Math.abs(delta.dot(axis)) > 16) continue;
            int key = Shinkansen.number(car.getContraption());
            var anchors = new ArrayList<BlockPos>();
            for (int i = 0; i < Shinkansen.doorPairs(key); i++) {
                double z = E235Layout.passengerDoorZ(car.getContraption(), i);
                double offset = PlatformDoors.carPoint(car, 0, 2, z).subtract(here).dot(axis);
                anchors.add(deck.relative(facing.getClockWise(), (int) Math.round(offset)));
            }
            return place(level, player, item, anchors, facing, Shinkansen.car(key));
        }
        return fail(player, "align");
    }

    private static InteractionResult fail(Player player, String reason) {
        player.displayClientMessage(Component.translatable("message.create_real_trains.shinkansen_gate_" + reason), true);
        return InteractionResult.FAIL;
    }

    public static InteractionResult placeOpening(ServerLevel level, Player player, ItemStack item, BlockPos anchor, Direction facing) {
        return place(level, player, item, List.of(anchor), facing, 0);
    }

    private static InteractionResult place(ServerLevel level, Player player, ItemStack item, List<BlockPos> anchors,
                                            Direction facing, int carNumber) {
        if (!player.mayBuild() || !facing.getAxis().isHorizontal()
                || !(item.is(N700S_ITEM.get()) || item.is(E5_ITEM.get()))) return InteractionResult.FAIL;
        if (!player.getAbilities().instabuild && item.getCount() < anchors.size()) return fail(player, "kit");
        var block = item.is(N700S_ITEM.get()) ? N700S.get() : E5.get();
        var along = facing.getClockWise();
        var checked = new java.util.HashSet<BlockPos>();
        // Preflight both openings first, so a wall at the second one leaves the first untouched.
        for (var anchor : anchors) for (int col = -1; col <= 2; col++) {
            var base = anchor.relative(along, col);
            if (!level.hasChunkAt(base)) return fail(player, "clear");
            var floor = level.getBlockState(base.below());
            if (!floor.isFaceSturdy(level, base.below(), Direction.UP) && !floor.is(PlatformDoors.EDGE.get()))
                return fail(player, "clear");
            for (int row = 0; row < 2; row++) {
                var pos = base.above(row);
                if (!checked.add(pos) || level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
                        || !level.mayInteract(player, pos) || !player.mayUseItemAt(pos, Direction.UP, item)
                        || !level.isEmptyBlock(pos)) return fail(player, "clear");
            }
        }
        var state = block.defaultBlockState().setValue(ShinkansenGateBlock.FACING, facing);
        for (var anchor : anchors) {
            for (int col = -1; col <= 2; col++) for (int row = 0; row < 2; row++) {
                var section = state.setValue(ShinkansenGateBlock.SECTION, col + 1).setValue(ShinkansenGateBlock.ROW, row);
                if (!level.setBlock(anchor.relative(along, col).above(row), section, PlatformDoors.FLAGS)) {
                    anchors.forEach(pos -> block.remove(level, pos, facing));
                    return fail(player, "clear");
                }
            }
            if (!(level.getBlockEntity(anchor) instanceof ShinkansenGate controller)) {
                anchors.forEach(pos -> block.remove(level, pos, facing));
                return fail(player, "clear");
            }
            controller.configure(carNumber);
        }
        if (!player.getAbilities().instabuild) item.shrink(anchors.size());
        level.playSound(null, anchors.getFirst(), net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,
            net.minecraft.sounds.SoundSource.BLOCKS, .6f, .9f);
        return InteractionResult.CONSUME;
    }
}
