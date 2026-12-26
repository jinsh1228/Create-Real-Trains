package net.createrealtrain;

import com.simibubi.create.AllItems;
import com.simibubi.create.api.behaviour.interaction.MovingInteractionBehaviour;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsInteractionBehaviour;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.Train;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.minecraft.nbt.Tag;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

public final class E235Interaction extends MovingInteractionBehaviour {
    public static boolean paintE5(CarriageContraptionEntity car, Player player, ItemStack held) {
        boolean purple = held.is(Items.PURPLE_DYE);
        if (!purple && !held.is(Items.PINK_DYE) && !held.is(Items.WET_SPONGE)) return false;
        if (car.getContraption() == null || E5.number(car.getContraption()) == 0) return false;
        if (car.level().isClientSide) return true;
        var member = car.getCarriage();
        if (member == null || member.train == null || held.isEmpty()) return true;
        var train = member.train;
        if (player.isSpectator() || !player.mayBuild()
                || (!player.isCreative() && !player.hasPermissions(2) && !player.getUUID().equals(train.owner))) {
            player.displayClientMessage(Component.translatable("message.create_real_trains.speed_owner"), true);
            return true;
        }
        if (train.derailed || Math.abs(train.speed) > .00001) {
            player.displayClientMessage(Component.translatable("message.create_real_trains.variant_stop"), true);
            return true;
        }
        if (E5Stripe.set(member, purple)) {
            if (!player.isCreative() && !held.is(Items.WET_SPONGE)) held.shrink(1);
            player.displayClientMessage(Component.translatable(purple ? "message.create_real_trains.e5_stripe_purple"
                : "message.create_real_trains.e5_stripe_pink"), true);
        }
        return true;
    }

    private static final String LOCK_DEADLINE = "E235DepartureLockedUntil";
    private static final String OPEN_MASK = CabDoors.MASK;
    private final ControlsInteractionBehaviour controls = new ControlsInteractionBehaviour();

    @Override
    public boolean handlePlayerInteraction(Player player, InteractionHand hand, BlockPos pos, AbstractContraptionEntity target) {
        if (!(target instanceof CarriageContraptionEntity car) || player.isSpectator() || !E235Layout.isCar(car.getContraption())) return false;
        double reach = player.blockInteractionRange() + .5;
        var contraption = car.getContraption();
        int shinkansen = Shinkansen.number(contraption);
        var seated = shinkansen == 0 ? null : E5Riding.feet(car, player, 1);
        var eye = seated == null ? player.getEyePosition() : seated.add(0, player.getEyeHeight(), 0);
        var start = car.toLocalVector(eye, 1);
        var end = car.toLocalVector(eye.add(player.getLookAngle().scale(reach)), 1);
        var plan = E235Layout.plan(contraption);
        int shift = E235Layout.offset(contraption);
        var localCell = plan.cells.get(pos.offset(0,0,-shift));
        if (localCell == null || (seated == null ? !car.canInteractWithBlock(player, pos, reach + 1)
                : start.distanceToSqr(pos.getCenter()) > (reach + 1) * (reach + 1))) return false;
        if (hand==InteractionHand.MAIN_HAND && player.getItemInHand(hand).isEmpty()
                && !E235Layout.isCoach(contraption) && !E235Layout.isLegacyCab(contraption)
                && Seibu2071.number(contraption)==0 && Shinkansen.number(contraption)==0 && CabProtection.aimed(plan,shift,pos,start,end)) {
            CabProtection.operate(car,player);
            return true;
        }
        // Evaluate the point actually hit in this clipped cell so that neighbouring panels
        // sharing cells with a door or seat do not trigger that interaction.
        var state = car.getContraption().getBlocks().get(pos).state();
        var shape=state.getShape(car.getContraption().getContraptionWorld(), pos);
        var hit = shape.clip(start, end, pos);
        if (hit==null && !car.level().isClientSide && car.getCarriage()!=null && car.getCarriage().train!=null
                && !player.isPassenger() && player.getItemInHand(hand).isEmpty()) {
            hit=CabinSupport.seatHit(plan,shift,pos,shape,start,end,Math.abs(car.getCarriage().train.speed));
        }
        if (hit == null) return false;
        var point = hit.getLocation().add(0,0,-shift);
        var held = player.getItemInHand(hand);
        if (paintE5(car, player, held)) return true;
        if (car.getCarriage()!=null && E235Variant.tool(held) && Seibu2071.number(contraption)==0 && Shinkansen.number(contraption)==0) {
            if (!car.level().isClientSide) E235Variant.apply(car.getCarriage().train,player,held);
            return true;
        }
        if (plan.posterSlot(point) >= 0 && (held.is(net.minecraft.world.item.Items.PAPER)
                || held.is(net.minecraft.world.item.Items.FILLED_MAP) || (held.isEmpty() && player.isShiftKeyDown()))) {
            if (!car.level().isClientSide) net.createrealtrain.integration.PosterAds.apply(player,car,plan.posterSlot(point),held);
            return true;
        }
        if (shinkansen == 10 && held.isEmpty() && hand == InteractionHand.MAIN_HAND) {
            int panel = E5InteriorLayout.panel(plan, point);
            if (panel >= 0) {
                if (!car.level().isClientSide) E5Seats.adjust(car, panel, player);
                return true;
            }
        }
        boolean j = Shinkansen.n700(shinkansen);
        if (Shinkansen.cab(shinkansen) && point.z < plan.origin.z - (j ? 24.2 : 22.2) * plan.scaleXZ) {
            if (E5Coupling.linked(car.getCarriage())) {
                if (!car.level().isClientSide) {
                    if (AllItems.WRENCH.isIn(held)) E5Coupling.release(car, player);
                    else E235CarItem.fail(player, j ? "n700s_linked" : "e5_linked");
                }
                return true;
            }
            if (Shinkansen.last(shinkansen) && (j ? N700S.stock(held) : E5.stock(held))) {
                if (!car.level().isClientSide) E235Formation.couple(car, player, held);
                return true;
            }
            if (j && held.isEmpty() && hand == InteractionHand.MAIN_HAND) {
                if (!car.level().isClientSide && car.getCarriage() != null) {
                    var train = car.getCarriage().train;
                    if (!player.mayBuild() || !player.isCreative() && !player.getUUID().equals(train.owner))
                        E235CarItem.fail(player, "speed_owner");
                    else if (train.derailed || Math.abs(train.speed) > .00001)
                        E235CarItem.fail(player, "stop_first");
                    else setDoor(car, E5Coupling.COVER, !E235Layout.doorOpen(contraption, E5Coupling.COVER));
                }
                return true;
            }
        }
        if (held.getItem() instanceof E235CarItem) {
            if (point.z < plan.origin.z + (Shinkansen.number(contraption) != 0 ? 21 : 16.75) * plan.scaleXZ || E235Layout.isReversed(contraption)) return false;
            if (!car.level().isClientSide) E235Formation.couple(car,player,held);
            return true;
        }
        if (player.isShiftKeyDown() && AllItems.WRENCH.isIn(player.getItemInHand(hand))) {
            if (!car.level().isClientSide && !E235Recovery.pack(car, player.blockPosition(), player))
                player.displayClientMessage(Component.translatable("message.create_real_trains.recover"), true);
            return true;
        }
        if (hand == InteractionHand.MAIN_HAND && shinkansen != 0) {
            int page = plan.baggagePage(point);
            if (page >= 0) {
                if (player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                    E5Baggage.open(car, serverPlayer, page);
                }
                return true;
            }
        }
        for (int index : new int[]{localCell.door,localCell.overlayDoor}) {
            if (index < 0 || j && index == E5Coupling.COVER) continue;
            boolean open = E235Layout.doorOpen(car.getContraption(), index);
            if (plan.doorTargets(index, open).stream().anyMatch(box -> box.inflate(.025).contains(point))) {
                if (!car.level().isClientSide) {
                    if (!open && car.getCarriage() != null && Math.abs(car.getCarriage().train.speed) > .00001
                            && (interiorDoorMask(car.getCarriage()) & (1 << index)) == 0) {
                        player.displayClientMessage(Component.translatable("message.create_real_trains.stop_first"), true);
                    } else {
                        if (index < 8 && player.isShiftKeyDown()) {
                            int first = index / 4 * 4;
                            int mask = passengerMask(car);
                            setPassengerDoors(car, open ? mask & ~(15 << first) : mask | (15 << first));
                        } else if (Shinkansen.number(contraption) != 0 && E5AutomaticDoors.automatic(Shinkansen.number(contraption), index)
                                && (interiorDoorMask(car.getCarriage()) & (1 << index)) != 0) {
                            E5AutomaticDoors.request(car, index);
                        } else {
                            setDoor(car, index, !open);
                        }
                        if (index >= 8 && (Shinkansen.number(contraption) == 0 || index == E5Coupling.COVER)) {
                            var sound = index == E5Coupling.COVER ? E235Sounds.E5_COUPLE.get()
                                : (open ? SoundEvents.IRON_DOOR_CLOSE : SoundEvents.IRON_DOOR_OPEN);
                            car.level().playSound(null, BlockPos.containing(car.toGlobalVector(point.add(0,0,shift), 1)), sound, SoundSource.BLOCKS, .55f, .9f);
                        }
                    }
                }
                return true;
            }
        }
        if (!E235Layout.isCoach(contraption) && plan.desk.inflate(.03).contains(point)) {
            if (E5Coupling.linked(car.getCarriage())) {
                if (!car.level().isClientSide) E235CarItem.fail(player, j ? "n700s_linked" : "e5_linked");
                return true;
            }
            if (player.isShiftKeyDown() && hand == InteractionHand.MAIN_HAND && held.isEmpty()) {
                if (!car.level().isClientSide && car.getCarriage() != null) E235Power.toggle(car.getCarriage().train,player);
                return true;
            }
            if (shinkansen != 0) {
                // Taking the desk also takes the chair. A standing driver can otherwise
                // walk up onto the desk and end up above the sloping windscreen.
                int chair = plan.seats.size() - 1;
                if (AllItems.WRENCH.isIn(held) || car.getCarriage() == null || car.getCarriage().train.derailed
                        || car.getControllingPlayer().filter(id -> !id.equals(player.getUUID())).isPresent()
                        || !E5Riding.available(car, player, chair)) return false;
                if (!car.level().isClientSide && !E5Riding.sit(car, player, chair)) return false;
            }
            if (!car.level().isClientSide) secureDoors(car,interiorDoorMask(car.getCarriage()));
            return controls.handlePlayerInteraction(player, hand, E235Layout.controlPosition(contraption), car);
        }
        for (int i = 0; i < plan.seats.size(); i++) {
            if (!E5Riding.clickable(plan, i).inflate(.01).contains(point)) continue;
            if (!car.level().isClientSide) {
                if ((shinkansen == 10 && i < 18 || Shinkansen.n700(shinkansen)
                        && (!Shinkansen.cab(shinkansen) || i < plan.seats.size()-1)) && held.isEmpty()
                    && (player.isShiftKeyDown() || player.getVehicle() == car
                        && contraption.getSeats().get(i).equals(contraption.getSeatOf(player.getUUID())))) {
                    if (Shinkansen.n700(shinkansen)) N700SSeats.adjust(car, i, player);
                    else E5Seats.adjust(car, i, player);
                    return true;
                }
                if (shinkansen != 0) {
                    if (!E5Riding.sit(car, player, i)) return true;
                } else {
                    car.addSittingPassenger(player, i);
                }
                if (player.getVehicle() == car) {
                    var seat = plan.seats.get(i);
                    Vec3 direction = !E235Layout.isCoach(contraption) && i == plan.seats.size()-1 ? new Vec3(0,0,-1)
                        : Shinkansen.number(contraption) != 0 ? new Vec3(0,0,E235Layout.isReversed(contraption) ? 1 : -1)
                        : new Vec3(seat.cushion().x < E235Layout.CENTER.x ? 1 : -1, 0, 0);
                    Vec3 facing = car.applyRotation(direction, 1);
                    float yaw = (float)Math.toDegrees(Math.atan2(-facing.x, facing.z));
                    if (player instanceof net.minecraft.server.level.ServerPlayer sp)
                        sp.connection.teleport(player.getX(), player.getY(), player.getZ(), yaw, 0);
                    else player.setYRot(yaw);
                }
            }
            return true;
        }
        return false;
    }

    public static int passengerMask(CarriageContraptionEntity car) {
        var body = car.getContraption();
        int mask = 0;
        for (int i = 0; i < 8; i++) if (E235Layout.doorOpen(body, i)) mask |= 1 << i;
        return mask;
    }

    private static E235DoorCycle.Snapshot snapshot(CarriageContraptionEntity car, int commanded) {
        int moving = car.getCarriage() == null ? 0 : car.getCarriage().leadingBogey().bogeyData.getInt(E235DoorCycle.WAITING);
        return new E235DoorCycle.Snapshot(car.getId(), passengerMask(car), moving & 255, commanded, car.level().getGameTime());
    }

    static void startTracking(net.neoforged.neoforge.event.entity.player.PlayerEvent.StartTracking event) {
        if (event.getTarget() instanceof CarriageContraptionEntity car && E235Layout.isCar(car.getContraption())
                && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, snapshot(car, 0));
            E5Seats.track(car, player);
            N700SSeats.track(car, player);
            E5Baggage.track(car, player);
            E5Coupling.track(car, player);
        }
    }

    public static void setPassengerDoors(CarriageContraptionEntity car, int requested) {
        if (car.level().isClientSide || !E235Layout.isCar(car.getContraption())) return;
        var carriage = car.getCarriage();
        int previous = passengerMask(car);
        int open = requested & Shinkansen.mask(Shinkansen.number(car.getContraption()));
        int changed = previous ^ open;
        if (changed == 0) return;
        int moving = 0;
        long now = car.level().getGameTime();
        if (carriage != null) {
            for (int bits = changed; bits != 0; bits &= bits - 1) {
                int door = Integer.numberOfTrailingZeros(bits);
                E235DoorCycle.command(carriage, door, (open & (1 << door)) != 0, now);
            }
            var data = carriage.leadingBogey().bogeyData;
            moving = data.getInt(E235DoorCycle.WAITING) & 255;
            data.putInt(OPEN_MASK, (data.getInt(OPEN_MASK) & ~255) | open);
            if ((previous & changed) != 0) holdDepartureUntil(carriage.train, now + E235DoorCycle.lockTicks(carriage));
        }
        var state = new E235DoorCycle.Snapshot(car.getId(), open, moving, changed, now);
        applyPassengerSurfaces(car, state);
        PacketDistributor.sendToPlayersTrackingEntity(car, state);
    }

    /** The surface blocks are invisible. The custom renderer follows the door targets directly.
     * Only the change in walkable width requires repopulating Create's whole-car collision list. */
    public static void applyPassengerSurfaces(CarriageContraptionEntity car, E235DoorCycle.Snapshot state) {
        var body = car.getContraption();
        var layout = E235Layout.plan(body);
        var blocks = body.getBlocks();
        int offset = E235Layout.offset(body);
        boolean refresh = false;
        for (int i = 0; i < 8; i++) {
            boolean open = (state.open() & (1 << i)) != 0;
            boolean moving = (state.moving() & (1 << i)) != 0;
            for (var origin : layout.doorCells.get(i)) {
                var pos = origin.offset(0, 0, offset);
                var info = blocks.get(pos);
                if (info == null || !info.state().hasProperty(E235CellBlock.TRANSITING)) continue;
                var old = info.state();
                if (old.getValue(E235CellBlock.OPEN) == open && old.getValue(E235CellBlock.TRANSITING) == moving) continue;
                refresh |= (old.getValue(E235CellBlock.OPEN) != old.getValue(E235CellBlock.TRANSITING)) != (open != moving);
                var next = old.setValue(E235CellBlock.OPEN, open).setValue(E235CellBlock.TRANSITING, moving);
                blocks.put(pos, new StructureBlockInfo(pos, next, info.nbt()));
            }
        }
        if (refresh) body.invalidateColliders();
    }

    public static void setDoor(CarriageContraptionEntity car, int id, boolean open) {
        if (id < 0 || id >= E235Layout.doorCount(car.getContraption()) || car.level().isClientSide) return;
        if (id == E5Coupling.COVER && !open && E5Coupling.linked(car.getCarriage())) return;
        if (E235Layout.doorOpen(car.getContraption(), id) == open) return;
        if (id < 8) {
            int mask = passengerMask(car);
            setPassengerDoors(car, open ? mask | (1 << id) : mask & ~(1 << id));
            return;
        }
        int shift = E235Layout.offset(car.getContraption());
        var plan = E235Layout.plan(car.getContraption());
        if (plan.doorCells.get(id).isEmpty()) return;
        for (BlockPos cell : plan.doorCells.get(id)) {
            BlockPos pos = cell.offset(0,0,shift);
            var info = car.getContraption().getBlocks().get(pos);
            if (info == null || !info.state().hasProperty(E235CellBlock.OPEN)) continue;
            var description=plan.cells.get(cell);
            var state=info.state();
            if (description.door==id) state=state.setValue(E235CellBlock.OPEN,open);
            if (description.overlayDoor==id) state=state.setValue(E235CellBlock.PROFILE,open ? description.overlayPalette : description.palette);
            car.setBlock(pos, new StructureBlockInfo(pos, state, info.nbt()));
        }
        car.getContraption().invalidateColliders();
        if (car.getCarriage() != null) {
            var data=car.getCarriage().leadingBogey().bogeyData;
            int mask=data.getInt(OPEN_MASK);
            data.putInt(OPEN_MASK,open ? mask|(1<<id) : mask&~(1<<id));
            if (id == E5Coupling.COVER) E5Coupling.command(car, open);
            if (!open && (interiorDoorMask(car.getCarriage()) & (1 << id)) == 0) holdDepartureUntil(car.getCarriage().train, car.level().getGameTime() +
                E235DoorCycle.MANUAL_DOOR_TICKS);
        }
    }

    // Door 10 is either the cab partition or the first corridor end of a motor car.
    static int interiorDoorMask(Carriage carriage) {
        if (carriage == null || carriage.train == null) return 0;
        var cars=carriage.train.carriages;
        int at=cars.indexOf(carriage);
        if (at<0) return 0;
        int mask=E235Stock.cabStyle(carriage.leadingBogey().getStyle().id) ? 1<<10 : 0;
        if (Shinkansen.number(carriage) != 0) mask |= (1 << 13) | (1 << 14);
        if (E5Coupling.linked(carriage)) mask |= 1 << E5Coupling.COVER;
        for (int step=-1;step<=1;step+=2) {
            int next=at+step;
            if (next<0 || next>=cars.size()) continue;
            int door=corridorEnd(carriage,at,step);
            if (door>=0 && corridorEnd(cars.get(next),next,-step)>=0) mask |= 1<<door;
        }
        return mask;
    }

    private static int corridorEnd(Carriage carriage,int index,int towards) {
        var style=carriage.leadingBogey().getStyle().id;
        if (!E235Stock.cabStyle(style) && !E235Stock.intermediateStyle(style)) return -1;
        var entity=carriage.anyAvailableEntity();
        var body=entity==null ? null : entity.getContraption();
        if (entity!=null && !E235Layout.isCar(body)) return -1;
        boolean motor=body==null ? E235Stock.intermediateStyle(style) : E235Layout.isCoach(body);
        // The second E523 faces forward even while its chunk is unloaded.
        boolean reversed = body != null ? E235Layout.isReversed(body)
            : Shinkansen.number(carriage) != 0 ? Shinkansen.last(Shinkansen.number(carriage)) : !motor && index > 0;
        if ((reversed ? -towards : towards)>0) return 11;
        return motor ? 10 : -1;
    }

    private static void secureDoors(CarriageContraptionEntity car,int interiorDoors) {
        setPassengerDoors(car, 0);
        for (int id=8;id<E235Layout.doorCount(car.getContraption());id++)
            if ((interiorDoors & (1 << id)) == 0 && E235Layout.doorOpen(car.getContraption(),id)) setDoor(car,id,false);
    }

    /** Door and platform equipment can independently hold the same train's departure.
     * The lead bogey belongs to the train throughout a consist resize and persists in saves. */
    public static void holdDepartureUntil(Train train,long gameTime) {
        var bogey=train.carriages.getFirst().leadingBogey().bogeyData;
        if(gameTime>bogey.getLong(LOCK_DEADLINE)) bogey.putLong(LOCK_DEADLINE,gameTime);
    }

    public static boolean interlocked(Train train, long time) {
        return time < train.carriages.getFirst().leadingBogey().bogeyData.getLong(LOCK_DEADLINE);
    }

    /** Also applies to an engaged driver or a schedule which requests motion after a stop. */
    public static void guardDeparture(Train train, long time) {
        if (!E235Formation.isStock(train)) return;
        secureConsist(train,time,train.speed!=0);
        if (train.speed!=0 && interlocked(train,time)) {
            train.speed = 0;
            train.targetSpeed = 0;
        }
    }

    static void secureConsist(Train train,long time,boolean closing) {
        for (var carriage : train.carriages) {
            var bogey=carriage.leadingBogey().bogeyData;
            int waiting=bogey.getInt(E235DoorCycle.WAITING);
            if(waiting!=0 && carriage.anyAvailableEntity()!=null) {
                int remaining = waiting;
                for (int i = 0; i < 8; i++)
                    if ((waiting & (1 << i)) != 0 && E235DoorCycle.passageReady(carriage, i, time)) remaining &= ~(1 << i);
                if (remaining != waiting) {
                    bogey.putInt(E235DoorCycle.WAITING, remaining);
                    carriage.forEachPresentEntity(car -> {
                        var state = snapshot(car, 0);
                        applyPassengerSurfaces(car, state);
                        PacketDistributor.sendToPlayersTrackingEntity(car, state);
                    });
                }
            }
            if (!closing) continue;
            if (carriage.anyAvailableEntity()==null) {
                int openBefore = bogey.getInt(OPEN_MASK);
                if (closeStoredDoors(carriage)) {
                    int coverTicks = E5Coupling.closeOffline(carriage, openBefore);
                    holdDepartureUntil(train, time + Math.max(coverTicks, E235DoorCycle.lockTicks(carriage)));
                }
            } else {
                int interiorDoors=interiorDoorMask(carriage);
                carriage.forEachPresentEntity(car -> secureDoors(car,interiorDoors));
            }
        }
    }

    // A long consist can extend into unloaded chunks. Close its saved carriage surfaces
    // without loading the chunk, or dropping riders, station data or a saved advertisement.
    static boolean closeStoredDoors(Carriage carriage) {
        var bogey=carriage.leadingBogey().bogeyData;
        int interior=interiorDoorMask(carriage);
        if (bogey.contains(OPEN_MASK) && (bogey.getInt(OPEN_MASK) & ~interior)==0 && bogey.getInt(E235DoorCycle.WAITING)==0) return false;
        var saved=((E235CarriageAccess)carriage).createrealtrain$savedEntity();
        var blocks=saved.getCompound("Contraption").getCompound("Blocks");
        var palette=blocks.getList("Palette",Tag.TAG_COMPOUND);
        if (palette.isEmpty()) return false;
        var entries=blocks.getList("BlockList",Tag.TAG_COMPOUND);
        E235Layout plan=null;
        int offset=0;
        for (var raw:entries) {
            var b=(net.minecraft.nbt.CompoundTag)raw;
            if (!palette.getCompound(b.getInt("State")).getString("Name").equals("create_real_trains:e235_body")) continue;
            var marker=BlockPos.of(b.getLong("Pos"));
            var data=b.getCompound("Data");
            plan=E235Layout.layout(data);
            offset=marker.getZ()-BlockPos.containing(plan.origin).getZ();
            break;
        }
        int remaining=0;
        boolean changed=false;
        for (var raw:entries) {
            var block=(net.minecraft.nbt.CompoundTag)raw;
            var original=palette.getCompound(block.getInt("State"));
            if (!original.getString("Name").equals("create_real_trains:e235_surface")) continue;
            var properties=original.getCompound("Properties");
            if (!properties.contains("profile")) continue;
            int profile=Integer.parseInt(properties.getString("profile"));
            var base=E235Layout.closedProfiles.get(profile);
            boolean open=properties.getString("open").equals("true");
            boolean transiting=properties.getString("transiting").equals("true");
            if (!open && !transiting && base==null) continue;
            var cell=plan==null ? null : plan.cells.get(BlockPos.of(block.getLong("Pos")).offset(0,0,-offset));
            // A cab partition and an exterior crew door may share a block. Preserve their
            // profile and open flag independently, including when loading a pre-mask save.
            int primary=cell==null || cell.door<0 ? 0 : interior & (1<<cell.door);
            int overlay=cell==null || cell.overlayDoor<0 ? 0 : interior & (1<<cell.overlayDoor);
            if (open) remaining|=primary;
            if (base!=null) remaining|=overlay;
            if ((!open || primary!=0) && (!transiting) && (base==null || overlay!=0)) continue;
            var state=original.copy();
            var closed=state.getCompound("Properties");
            if (base!=null && overlay==0) closed.putString("profile",base.toString());
            if (open && primary==0) closed.putString("open","false");
            if (transiting) closed.putString("transiting","false");
            int target=palette.indexOf(state);
            if (target<0) {target=palette.size(); palette.add(state);}
            block.putInt("State",target);
            changed=true;
        }
        bogey.putInt(OPEN_MASK,remaining);
        bogey.putInt(E235DoorCycle.WAITING,0);
        if (changed) CabDoors.secureStored(bogey);
        return changed;
    }
}
