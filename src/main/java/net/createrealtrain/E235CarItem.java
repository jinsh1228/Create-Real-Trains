package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.bogey.AbstractBogeyBlockEntity;
import com.simibubi.create.content.trains.entity.AddTrainPacket;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.entity.TravellingPoint;
import com.simibubi.create.content.trains.graph.TrackGraph;
import com.simibubi.create.content.trains.graph.TrackGraphHelper;
import com.simibubi.create.content.trains.track.ITrackBlock;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.createmod.catnip.platform.CatnipServices;
import net.createrealtrain.integration.MediaLink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class E235CarItem extends Item {
    final boolean seibu;
    final boolean e5, n700s;
    E235CarItem(Properties properties) { this(properties,false); }
    E235CarItem(Properties properties, boolean seibu) { this(properties, seibu, false); }
    E235CarItem(Properties properties, boolean seibu, boolean e5) {
        this(properties, seibu, e5, false);
    }
    E235CarItem(Properties properties, boolean seibu, boolean e5, boolean n700s) {
        super(properties);
        this.seibu = seibu;
        this.e5 = e5;
        this.n700s = n700s;
    }

    static boolean isMotor(ItemStack item) { return item.is(E235Stock.MOTOR.get()) || item.is(E235Stock.SEIBU_MOTOR.get())
        || item.is(E235Stock.N700S_MOTOR.get()) || item.is(E235Stock.N700S_GREEN.get())
        || item.is(E235Stock.E5_MOTOR.get()) || item.is(E235Stock.E5_GREEN.get()); }
    static boolean isTrailer(ItemStack item) { return item.is(E235Stock.TRAILER.get()); }
    static boolean isIntermediate(ItemStack item) { return isMotor(item) || isTrailer(item); }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        InteractionResult link = MediaLink.bind(context);
        if (link.consumesAction()) return link;
        Level level = context.getLevel();
        BlockPos center = context.getClickedPos();
        if (!(level.getBlockState(center).getBlock() instanceof ITrackBlock)) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel world)) return InteractionResult.SUCCESS;
        Player owner = context.getPlayer();
        if (owner == null || !owner.mayBuild() || !world.mayInteract(owner, center)) return InteractionResult.FAIL;
        if (isIntermediate(context.getItemInHand())) return fail(owner,"cab_first");
        Direction axis = straightAxis(world, center);
        if (axis == null) return fail(owner, "straight");
        Vec3 along = Vec3.atLowerCornerOf(axis.getNormal());
        Direction front = owner.getLookAngle().dot(along) < 0 ? axis.getOpposite() : axis;
        ItemStack kit = context.getItemInHand();
        boolean creativeBaggage = owner.getAbilities().instabuild && Shinkansen.stock(kit) && kit.has(DataComponents.CONTAINER)
                && owner.getItemInHand(context.getHand()) == kit;
        var result = place(world, center, front, owner, kit, null, 0);
        // ServerPlayerGameMode restores the original stack count after creative useOn.
        // Detach the consumed kit so its contents cannot be placed a second time.
        if (creativeBaggage && result.consumesAction() && kit.isEmpty())
            owner.setItemInHand(context.getHand(), ItemStack.EMPTY);
        return result;
    }

    static InteractionResult place(ServerLevel world, BlockPos center, Direction front, Player owner, ItemStack item,
                                   Carriage previous, double drift) {
        Direction axis = front.getAxis() == Direction.Axis.Z ? Direction.SOUTH : Direction.EAST;
        if (!world.mayInteract(owner,center)) return InteractionResult.FAIL;
        // Require a continuous clear straight at dispatch. After dispatch Create handles
        // the normal curves, slopes, signals and train scheduling.
        boolean n700 = N700S.stock(item);
        boolean e5 = n700 || E5.stock(item);
        if (e5 && previous != null && (n700 ? !N700S.is(previous.train) : !E5.is(previous.train)))
            return fail(owner, "couple_stock");
        int next = e5 ? E5Coupling.nextNumber(previous) : 0;
        if (e5 && previous != null && next == 1 && !E5Coupling.ready(previous, item))
            return fail(owner, n700 ? "n700s_nose" : "e5_nose");
        int index = n700 ? Shinkansen.J + next : next;
        if (n700 && item.has(DataComponents.CONTAINER) && !N700S.rack(next))
            return fail(owner, "n700s_rack_only");
        if (n700 && !N700S.accepts(index - Shinkansen.J, item)) return fail(owner, "n700s_order");
        if (e5 && !n700 && !E5.accepts(index, item)) {
            return fail(owner, "e5_order");
        }
        int car = e5 ? index : 0;
        int spacing = e5 ? E5.BOGEY_SPACING : E235Layout.BOGEY_SPACING;
        int inspection = (e5 ? E5.PITCH : E235Layout.CAR_PITCH) / 2;
        int inspectTo = previous == null ? inspection + (n700 ? 3 : e5 ? 2 : 0) : inspection + 6;
        if (Shinkansen.last(car)) inspection += n700 ? 3 : 2;
        for (int offset = -inspection; offset <= inspectTo; offset++) {
            BlockPos pos = center.relative(front, offset);
            if (!world.hasChunkAt(pos) || straightAxis(world, pos) != axis) return fail(owner, "straight");
        }

        Vec3 shift = Vec3.atLowerCornerOf(front.getNormal()).scale(drift);
        Vec3 rail = Vec3.atBottomCenterOf(center).add(shift);
        boolean northSouth = axis.getAxis() == Direction.Axis.Z;
        double scale = E235Layout.COMPACT_SCALE;
        double width = e5 ? 3 : 2.63;
        double length = e5 ? 21.8 : 17.78;
        double dx = (northSouth ? width : length) * scale, dz = (northSouth ? length : width) * scale;
        AABB body = new AABB(rail.x-dx, rail.y+E235Layout.RAIL_HEAD+.02, rail.z-dz, rail.x+dx,
            rail.y+E235Layout.RAIL_HEAD+E235Layout.COMPACT_HEIGHT, rail.z+dz);
        if (e5 && !Shinkansen.motor(car)) {
            body = body.expandTowards(Vec3.atLowerCornerOf(front.getNormal()).scale((Shinkansen.last(car) ? -1 : 1) * (Shinkansen.tip(car) - length) * scale));
        }
        double deckTop = rail.y + 2;
        double underframeHalfWidth = (e5 ? 2.91 : 2.49) * scale;
        AABB underframe = new AABB(rail.x-(northSouth ? underframeHalfWidth : dx),body.minY,rail.z-(northSouth ? dz : underframeHalfWidth),
            rail.x+(northSouth ? underframeHalfWidth : dx),deckTop,rail.z+(northSouth ? dz : underframeHalfWidth));
        if (e5) {
            underframe = new AABB(body.minX, body.minY, body.minZ, body.maxX, deckTop, body.maxZ);
        }
        AABB upperBody = new AABB(body.minX,deckTop,body.minZ,body.maxX,body.maxY,body.maxZ);
        if (world.isOutsideBuildHeight((int)Math.floor(body.maxY-.001)) ||
            !world.getWorldBorder().isWithinBounds(body) ||
            !world.hasChunksAt(BlockPos.containing(body.minX, body.minY, body.minZ), BlockPos.containing(body.maxX, body.maxY, body.maxZ)) ||
            world.getBlockCollisions(null,underframe).iterator().hasNext() || world.getBlockCollisions(null,upperBody).iterator().hasNext() ||
            occupied(world, body, previous, rail, front, car)) return fail(owner, "clear");

        int half = spacing / 2;
        TrackGraph graph = null;
        List<TravellingPoint> wheels = new ArrayList<>(4);
        Vec3 rearDirection = Vec3.atLowerCornerOf(front.getOpposite().getNormal());
        for (int offset : new int[]{half+1, half-1, -half+1, -half-1}) {
            BlockPos wheel = center.relative(front, offset);
            var location = TrackGraphHelper.getGraphLocationAt(world, wheel, Direction.AxisDirection.POSITIVE, rearDirection);
            if (location == null || (graph != null && location.graph != graph)) return fail(owner, "graph");
            graph = location.graph;
            var start = graph.locateNode(location.edge.getFirst());
            var end = graph.locateNode(location.edge.getSecond());
            if (start == null || end == null) return fail(owner, "graph");
            var edge = graph.getConnectionsFrom(start).get(end);
            if (edge == null || edge.isTurn() || edge.getDirection(true).dot(rearDirection) > -.999) return fail(owner, "graph");
            var wheelPoint = new TravellingPoint(start, end, edge, location.position, false);
            if (wheelPoint.getPosition(graph).distanceToSqr(Vec3.atBottomCenterOf(wheel).add(0, 1, 0)) > .01) return fail(owner, "graph");
            if (drift != 0) {
                wheelPoint.travel(graph,drift,wheelPoint.random());
                if (wheelPoint.getPosition(graph).distanceToSqr(Vec3.atBottomCenterOf(wheel).add(shift).add(0,1,0)) > .0001)
                    return fail(owner,"graph");
            }
            wheels.add(wheelPoint);
        }
        boolean motor = isMotor(item);
        boolean trailer = isTrailer(item);
        int number = ((E235CarItem)item.getItem()).seibu ? Seibu2071.NUMBERS.get(previous==null ? 0 : previous.train.carriages.size()) : 0;
        var carriage = new Carriage(bogey(wheels,0,motor,trailer,number,car),bogey(wheels,2,motor,trailer,number,car),spacing);
        net.createrealtrain.integration.PosterAds.copyToBogey(item,carriage.leadingBogey().bogeyData);
        boolean loaded = Shinkansen.hasRack(car) && item.has(DataComponents.CONTAINER);
        if (loaded) E5Baggage.restore(item, carriage.leadingBogey().bogeyData, world.registryAccess());
        if (car == 1) E5Stripe.restore(item, carriage.leadingBogey().bogeyData);
        if (n700) N700SSeats.restore(item, carriage.leadingBogey().bogeyData);
        if (n700 && next == 1)
            N700S.restoreCab(item, carriage.leadingBogey().bogeyData, world.registryAccess(), previous != null);
        if (previous == null) {
            if (number==0 && !e5) E235Variant.restore(item,carriage.leadingBogey().bogeyData);
            var train = new Train(UUID.randomUUID(), owner.getUUID(), graph, List.of(carriage), List.of(), false, 5);
            train.name = item.has(DataComponents.CUSTOM_NAME) ? item.getHoverName().copy()
                : Component.literal(n700 ? "N700S のぞみ" : e5 ? "E5 はやぶさ" : number!=0 ? "西武 2071F 清瀬駅開業100周年" : "E235-12 山手線");
            carriage.setContraption(world,new E235Prefab(world,item,false,false,number,car));
            train.collectInitiallyOccupiedSignalBlocks();
            Create.RAILWAYS.addTrain(train);
            if (e5) net.createrealtrain.audio.e5.E5RestoreSignal.armStartup(train);
            Create.RAILWAYS.markTracksDirty();
            CatnipServices.NETWORK.sendToAllClients(new AddTrainPacket(train));
        } else {
            if (previous.train.graph != graph) return fail(owner,"graph");
            E235Formation.append(world,previous.train,carriage,item);
            // Assembly may have been saved after cars 1 and 2, before the first pantograph.
            if ((car == 3 || car == Shinkansen.J + 5) && previous.train.carriages.size() == Shinkansen.car(car))
                net.createrealtrain.audio.e5.E5RestoreSignal.armStartup(previous.train);
        }
        if (loaded || !owner.getAbilities().instabuild) item.shrink(1);
        return InteractionResult.CONSUME;
    }

    private static CarriageBogey bogey(List<TravellingPoint> wheels, int index, boolean motor, boolean trailer, int number, int car) {
        var tag = new CompoundTag();
        if (car != 0) {
            Shinkansen.write(tag, car);
        }
        var style = Shinkansen.n700(car) ? (motor ? E235Stock.N700S_MOTOR_BOGEY : E235Stock.N700S_BOGEY)
            : car != 0 ? (motor ? E235Stock.E5_MOTOR_BOGEY : E235Stock.E5_BOGEY)
            : number == 0 ? (trailer ? E235Stock.TRAILER_BOGEY : motor ? E235Stock.MOTOR_BOGEY : E235Stock.BOGEY)
            : (motor ? E235Stock.SEIBU_MOTOR_BOGEY : E235Stock.SEIBU_BOGEY);
        tag.putString(AbstractBogeyBlockEntity.BOGEY_STYLE_KEY,style.toString());
        if (motor) tag.putBoolean("E235MotorCoach",true);
        if (number != 0) tag.putInt(Seibu2071.CAR_NUMBER,number);
        return new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false, tag, wheels.get(index), wheels.get(index+1));
    }

    private static Direction straightAxis(Level world, BlockPos pos) {
        var state = world.getBlockState(pos);
        if (!(state.getBlock() instanceof ITrackBlock track) || track.getMaterial().trackType != TrackMaterial.TrackType.STANDARD) return null;
        var axes = track.getTrackAxes(world, pos, state);
        if (axes.size() != 1) return null;
        Vec3 vector = axes.getFirst();
        if (vector.y != 0) return null;
        if (vector.x == 0 && Math.abs(vector.z) == 1) return Direction.SOUTH;
        if (vector.z == 0 && Math.abs(vector.x) == 1) return Direction.EAST;
        return null;
    }

    private static boolean occupied(ServerLevel level, AABB body, Carriage previous, Vec3 rail, Direction heading, int car) {
        var frame=E235Clearance.Frame.at(rail.add(0,E235Layout.RAIL_HEAD,0),Vec3.atLowerCornerOf(heading.getNormal()),
            E235Layout.COMPACT_SCALE,E235Layout.COMPACT_SCALE).stock(car);
        AABB clearance = body.inflate(1.25, .5, 1.25);
        for (var existing : Create.RAILWAYS.trains.values()) {
            for (var carriage : existing.carriages) {
                if (carriage == previous) continue;
                if (E235Formation.isStock(existing)) {
                    if (E235Clearance.conflicts(frame,E235Clearance.at(carriage,level.dimension()),0)) return true;
                    continue;
                }
                var dim = carriage.getDimensionalIfPresent(level.dimension());
                if (dim == null || dim.positionAnchor == null) continue;
                Vec3 a = dim.rotationAnchors.getFirst(), b = dim.rotationAnchors.getSecond();
                if (a == null || b == null) continue;
                Vec3 extension = a.subtract(b).normalize().scale(5.3);
                Vec3 front = a.add(extension), rear = b.subtract(extension);
                if (clearance.contains(front) || clearance.contains(rear) || clearance.clip(front, rear).isPresent()) return true;
            }
        }
        return false;
    }

    static InteractionResult fail(Player player, String reason) {
        player.displayClientMessage(Component.translatable("message.create_real_trains." + reason), true);
        return InteractionResult.FAIL;
    }
}
