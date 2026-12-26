package net.createrealtrain.platform;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.track.ITrackBlock;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Sounds;
import net.createrealtrain.diy.PassengerDoorBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import java.util.Comparator;
import java.util.function.Supplier;

/** Platform coordinates use the kit centre, with longitudinal distances increasing toward the rear of the reference car. */
public final class PlatformDoors {
    static final double SCALE = 34.6 / 19.57;
    static final double HEIGHT = 1.30 * SCALE;
    static final double COMPACT_GATE_HEIGHT = 1.10 * SCALE * E235Layout.COMPACT_SCALE;
    static final int ROWS = 3;
    static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, "create_real_trains");
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, "create_real_trains");
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, "create_real_trains");
    static final Supplier<GateBlock> GATE = BLOCKS.register("platform_door_section", () -> new GateBlock(
        BlockBehaviour.Properties.of().strength(2.5f, 6).noOcclusion().dynamicShape().noLootTable()
            .pushReaction(net.minecraft.world.level.material.PushReaction.BLOCK)));
    public static final Supplier<PlatformEdge> EDGE = BLOCKS.register("platform_edge", () -> new PlatformEdge(
        BlockBehaviour.Properties.of().strength(2).noOcclusion()));
    public static final Supplier<PlatformEdge> TACTILE = BLOCKS.register("platform_tactile", () -> PlatformEdge.tactile(
        BlockBehaviour.Properties.of().strength(.7f).noOcclusion()));
    static final Supplier<BlockEntityType<GateBank>> BANK = ENTITIES.register("platform_door_controller",
        () -> BlockEntityType.Builder.of(GateBank::new, GATE.get()).build(null));
    public static final Supplier<PassengerDoorBlock> DIY_GATE = BLOCKS.register("yamanote_platform_gate",
        () -> new PassengerDoorBlock(BlockBehaviour.Properties.of().strength(2.5f,6).noOcclusion()
            .sound(net.minecraft.world.level.block.SoundType.METAL),true));
    public static final Supplier<Item> DIY_GATE_ITEM = ITEMS.register("yamanote_platform_gate",
        () -> new net.minecraft.world.item.BlockItem(DIY_GATE.get(),new Item.Properties()));
    public static final Supplier<Item> KIT = ITEMS.register("yamanote_platform_doors", () -> new Kit(new Item.Properties().stacksTo(16)));
    public static final Supplier<Item> EDGE_ITEM = ITEMS.register("platform_edge", () -> new net.minecraft.world.item.BlockItem(EDGE.get(),new Item.Properties()));
    public static final Supplier<Item> TACTILE_ITEM = ITEMS.register("platform_tactile", () -> new net.minecraft.world.item.BlockItem(TACTILE.get(),new Item.Properties()));

    private PlatformDoors() {}

    public static int travelTicks(boolean wide,boolean open,float from) {
        // Full-stroke times for 2.0 m and 2.9 m openings (JR EAST Technical Review 33, pp. 36–37).
        int full = wide ? (open ? 78 : 110) : (open ? 50 : 68);
        return (int)Math.ceil(full * (open ? 1.0 - from : from));
    }

    public static double position(boolean wide,boolean open,float from,double elapsed) {
        int duration = travelTicks(wide,open,from);
        if (duration == 0) return open ? 1 : 0;
        double t = Math.clamp(elapsed/duration,0,1);
        return net.minecraft.util.Mth.lerp(t*t*(3-2*t),from,open ? 1 : 0);
    }

    // The positive-world end owns the inter-car post. Opposing cabs tile with a coach at exactly 36-block pitch.
    static int first(Direction rear) { return rear.getAxisDirection()==Direction.AxisDirection.POSITIVE ? -17 : -18; }
    static int last(Direction rear) { return first(rear)+35; }
    static int first(Direction rear, boolean compact) { return first(rear) + (compact ? 5 : 0); }
    static int last(Direction rear, boolean compact) { return last(rear) - (compact ? 5 : 0); }
    static int rows(boolean compact) { return compact ? 2 : ROWS; }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus); ITEMS.register(bus); ENTITIES.register(bus);
        E235Sounds.register(bus);
        ShinkansenGates.register(bus);
        PlatformChimes.register();
        bus.addListener((net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent event) ->
            event.enqueueWork(() -> PassengerDoorBlock.registerBehaviours(DIY_GATE.get())));
        bus.addListener((BuildCreativeModeTabContentsEvent event) -> {
            if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
                event.accept(KIT.get());
                event.accept(DIY_GATE_ITEM.get());
                event.accept(EDGE_ITEM.get());
                event.accept(TACTILE_ITEM.get());
            }
        });
    }

    static Vec3 carPoint(CarriageContraptionEntity car, double x, double y, double z) {
        return car.toGlobalVector(E235Layout.point(car.getContraption(), x, y, z), 1);
    }

    static Direction rear(CarriageContraptionEntity car) {
        Vec3 d = carPoint(car, 0, 0, 1).subtract(carPoint(car, 0, 0, 0));
        return Math.abs(d.x) > Math.abs(d.z) ? d.x > 0 ? Direction.EAST : Direction.WEST : d.z > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    /** Base cell occupying the space just above the deck at the correctly aligned car midpoint. */
    public static BlockPos platformAnchor(CarriageContraptionEntity car, int side) {
        var center = carPoint(car, side < 0 ? -3 : 3, 2, 0);
        // The platform uses full blocks, so choose the walk surface nearest the car floor.
        return BlockPos.containing(center.add(0,.5,0));
    }

    public static boolean isOpen(Level level, BlockPos anchor, int passage) {
        return passage >= 0 && passage < 4 && level.getBlockEntity(anchor) instanceof GateBank bank && bank.wantsOpen(passage);
    }

    // Each docked bank reports every other server tick. A closed bank must never
    // overwrite an open or obstructed neighbour, including the opposite platform.
    public enum Link { NONE, OPEN, CLOSED }
    private static final class BankReport {
        long seen, unsafe=Long.MIN_VALUE;
    }
    private static final java.util.WeakHashMap<Train,BankReport> REPORTS=new java.util.WeakHashMap<>();
    static void report(Train train,long tick,boolean closed) {
        var r=REPORTS.computeIfAbsent(train,key->new BankReport());
        r.seen=tick;
        if (!closed) r.unsafe=tick;
    }
    public static Link link(Train train,long tick) {
        var r=REPORTS.get(train);
        if (r==null || tick<r.seen || tick-r.seen>3) return Link.NONE;
        return r.unsafe>=tick-2 ? Link.OPEN : Link.CLOSED;
    }

    public static Vec3 openingCenter(Level level, BlockPos anchor, int passage) {
        if (passage < 0 || passage >= 4 || !(level.getBlockEntity(anchor) instanceof GateBank bank))
            throw new IllegalArgumentException("Missing platform door bank or invalid opening");
        return bank.center(passage);
    }

    public static Vec3 crewCenter(Level level, BlockPos anchor) {
        if (!(level.getBlockEntity(anchor) instanceof GateBank bank) || !bank.hasCrewGate()) return null;
        return Vec3.atBottomCenterOf(anchor).add(Vec3.atLowerCornerOf(bank.rear().getNormal()).scale(bank.crewCenter()));
    }

    static int nearest(double[] stops, double u) {
        int best = 0;
        for (int i = 1; i < 4; i++) if (Math.abs(stops[i]-u) < Math.abs(stops[best]-u)) best = i;
        return best;
    }

    static double coordinate(Vec3 world, BlockPos anchor, Direction rear) {
        return world.subtract(Vec3.atBottomCenterOf(anchor)).dot(Vec3.atLowerCornerOf(rear.getNormal()));
    }

    private static final class Kit extends Item {
        Kit(Properties properties) { super(properties); }

        @Override public InteractionResult useOn(UseOnContext context) {
            var p = context.getPlayer();
            var level = context.getLevel();
            if (context.getClickedFace() != Direction.UP || p == null || !p.mayBuild()) return InteractionResult.PASS;
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            var deck = context.getClickedPos().above();
            var candidates = server.getEntitiesOfClass(CarriageContraptionEntity.class, new AABB(deck).inflate(22, 7, 22),
                car -> car.getContraption() != null && E235Layout.isCar(car.getContraption())
                    && net.createrealtrain.Shinkansen.number(car.getContraption()) == 0
                    && car.getCarriage() != null && Math.abs(car.getCarriage().train.speed) < .001);
            candidates.sort(Comparator.comparingDouble(car -> carPoint(car,0,2,0).distanceToSqr(Vec3.atBottomCenterOf(deck))));
            for (var car : candidates) {
                boolean compact = E235Layout.isUniform(car.getContraption());
                for (int side : new int[]{-1,1}) {
                    var anchor = platformAnchor(car, side);
                    var dir = rear(car);
                    Vec3 offset = Vec3.atLowerCornerOf(deck.subtract(anchor));
                    double along = offset.dot(Vec3.atLowerCornerOf(dir.getNormal()));
                    if (deck.getY()!=anchor.getY() || along < first(dir,compact) || along > last(dir,compact) || offset.lengthSqr()-along*along > .01) continue;
                    var centers = new double[4];
                    for (int i = 0; i < 4; i++)
                        centers[i] = coordinate(carPoint(car, side*3, 2, E235Layout.passengerDoorZ(car.getContraption(), i)), anchor, dir);
                    double trackSide = carPoint(car,0,2,0).subtract(Vec3.atBottomCenterOf(anchor))
                        .dot(Vec3.atLowerCornerOf(dir.getClockWise().getNormal()));
                    return place(server, p, context.getItemInHand(), anchor, deck, dir, centers, !E235Layout.isCoach(car.getContraption()), trackSide > 0 ? 1 : -1, compact);
                }
            }
            // For a station prepared before its first train: stand at the car midpoint and face the cab.
            var dir = p.getDirection().getOpposite();
            var cross = dir.getClockWise();
            for (int side : new int[]{-1, 1}) {
                var track = deck.relative(cross, side*2).below(2);
                if (!(server.getBlockState(track).getBlock() instanceof ITrackBlock trackBlock)) continue;
                var axes = trackBlock.getTrackAxes(server, track, server.getBlockState(track));
                if (axes.size() != 1 || Math.abs(axes.getFirst().normalize().dot(Vec3.atLowerCornerOf(dir.getNormal()))) < .999) continue;
                var centers = java.util.Arrays.stream(E235Layout.PASSENGER_DOORS).map(z -> z * E235Layout.COMPACT_SCALE).toArray();
                return place(server, p, context.getItemInHand(), deck, deck, dir, centers, true, side, true);
            }
            p.displayClientMessage(Component.translatable("message.create_real_trains.platform_alignment"), true);
            return InteractionResult.FAIL;
        }
    }

    private static InteractionResult place(ServerLevel level, Player p, ItemStack stack, BlockPos anchor, BlockPos clickedDeck, Direction rear,
                                           double[] centers, boolean wide, int trackSide, boolean compact) {
        var support = level.getBlockState(anchor.below());
        if (!support.is(EDGE.get())) {
            if (compact && (!(isFramedBlock(support) || isFramedBlock(level.getBlockState(clickedDeck.below())))
                    || !supportsGate(level, anchor.below(), rear, trackSide))) {
                p.displayClientMessage(Component.translatable("message.create_real_trains.platform_coping"),true);
                return InteractionResult.FAIL;
            }
            if (!compact && !support.isFaceSturdy(level, anchor.below(), Direction.UP)) return InteractionResult.FAIL;
        }
        for (int u = first(rear,compact); u <= last(rear,compact); u++) for (int h = 0; h < rows(compact); h++) {
            var at = anchor.relative(rear,u).above(h);
            if (!level.isLoaded(at) || level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at)
                || !level.mayInteract(p,at) || !p.mayUseItemAt(at,Direction.UP,stack) || !level.getBlockState(at).isAir()) {
                p.displayClientMessage(Component.translatable("message.create_real_trains.platform_clear"), true);
                return InteractionResult.FAIL;
            }
        }
        var base = GATE.get().defaultBlockState().setValue(GateBlock.REAR, rear);
        for (int u = first(rear,compact); u <= last(rear,compact); u++) for (int h = 0; h < rows(compact); h++) {
            var at = anchor.relative(rear,u).above(h);
            if (!level.setBlock(at, base.setValue(GateBlock.SLICE, u - first(rear)).setValue(GateBlock.ROW, h), FLAGS)) {
                GateBlock.removeBank(level,anchor,rear);
                return InteractionResult.FAIL;
            }
        }
        var bank = (GateBank) level.getBlockEntity(anchor);
        bank.configure(centers,wide,trackSide,compact);
        if (!p.getAbilities().instabuild) stack.shrink(1);
        level.playSound(null,anchor,net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,net.minecraft.sounds.SoundSource.BLOCKS,.65f,.8f);
        return InteractionResult.CONSUME;
    }

    private static boolean isFramedBlock(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("framedblocks");
    }

    private static boolean supportsGate(ServerLevel level, BlockPos floor, Direction rear, int trackSide) {
        var towardTrack = trackSide > 0 ? rear.getClockWise() : rear.getCounterClockWise();
        // The half away from the track supports the door and leaves room for a recessed edge.
        var footing = switch (towardTrack) {
            case NORTH -> Block.box(0, 0, 8, 16, 16, 16);
            case SOUTH -> Block.box(0, 0, 0, 16, 16, 8);
            case WEST -> Block.box(8, 0, 0, 16, 16, 16);
            case EAST -> Block.box(0, 0, 0, 8, 16, 16);
            default -> throw new IllegalArgumentException("Platform track side must be horizontal");
        };
        var top = Shapes.getFaceShape(level.getBlockState(floor).getCollisionShape(level, floor), Direction.UP);
        return !Shapes.joinIsNotEmpty(footing, top, BooleanOp.ONLY_FIRST);
    }
}





