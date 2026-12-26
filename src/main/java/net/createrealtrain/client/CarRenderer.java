package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235DoorCycle;
import net.createrealtrain.E235DoorCycle.Stroke;
import net.createrealtrain.Seibu2071;
import net.createrealtrain.integration.CabInstruments;
import net.createrealtrain.integration.OnboardDisplay;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;

public final class CarRenderer {
    private static final Map<CarriageContraptionEntity, Doors> ANIMATIONS = new WeakHashMap<>();

    private static final class Doors {
        final Stroke[] strokes;
        Vec3 lastPosition;
        float wheelAngle;
        float handleAngle, handleTick=Float.NaN;
        float collectorHeight = 6.98f, lastCollectorTick = Float.NaN, collectorRate = .07f;
        boolean trackingWire;
        final Windshield.Motor wipers = new Windshield.Motor();
        final boolean pneumatic;
        final long epoch;
        final float[] yaw = new float[2], pitch = new float[2];

        Doors(CarriageContraptionEntity entity) {
            var car=entity.getContraption();
            epoch=entity.level().getGameTime();
            pneumatic=Seibu2071.number(car)!=0;
            strokes=new Stroke[E235Layout.doorCount(car)];
        }

        // Cars near the simulation boundary can remain tracked without ticking. Use the same
        // clock as the server door commands, relative to the first frame to preserve sub-tick precision.
        float time(CarriageContraptionEntity car, float partialTick) {
            return (car.level().getGameTime() - epoch) + partialTick;
        }

        void runningGear(CarriageContraptionEntity car, float tick) {
            var current = car.getPosition(tick);
            if (lastPosition != null && current.distanceToSqr(lastPosition) < 16) {
                double dz = car.toLocalVector(current, tick).z - car.toLocalVector(lastPosition, tick).z;
                wheelAngle = (float)((wheelAngle + Math.toDegrees(dz/(.743 * E235Layout.horizontalScale(car.getContraption())))) % 360);
            }
            lastPosition = current;
            var carriage = car.getCarriage();
            if (carriage == null || carriage.train == null || carriage.train.graph == null) return;
            for (int i=0; i<2; i++) {
                boolean leading = (i == 0) != E235Layout.isReversed(car.getContraption());
                var truck = leading ? carriage.leadingBogey() : carriage.trailingBogey();
                if (truck == null || truck.leading().edge == null || truck.trailing().edge == null ||
                        !car.level().dimension().equals(truck.getDimension())) continue;
                var a = car.toLocalVector(truck.leading().getPosition(carriage.train.graph), tick);
                var b = car.toLocalVector(truck.trailing().getPosition(carriage.train.graph), tick);
                Vec3 direction = a.z <= b.z ? a.subtract(b) : b.subtract(a);
                yaw[i] = (float)Math.toDegrees(Math.atan2(-direction.x, -direction.z));
                pitch[i] = (float)Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance()));
            }
        }

        float value(int id, float time) {
            return strokes[id].position(id, time, pneumatic);
        }

        void update(CarriageContraptionEntity entity, float time) {
            var car = entity.getContraption();
            boolean travelling = travelling(entity);
            for (int i = 0; i < strokes.length; i++) {
                var current = strokes[i];
                boolean open = E235Layout.doorOpen(car, i);
                if (i < 8) {
                    // Late tracking and corrections settle directly. Only resume a known, dated stroke at rest.
                    if (current == null && !travelling && entity.getCarriage() != null) {
                        var saved = E235DoorCycle.motion(entity.getCarriage(), i);
                        long age = entity.level().getGameTime() - saved.getLong("At");
                        if (saved.contains("At") && saved.getBoolean("Open") == open && age >= 0 && age < lockTicks())
                            current = new Stroke(open, saved.getFloat("From"), time - age);
                    }
                    strokes[i] = Stroke.passenger(current, open, travelling);
                } else if (current == null) {
                    strokes[i] = Stroke.settled(open);
                } else if (current.open() != open) {
                    // Cab and gangway doors still use ordinary Create block updates.
                    strokes[i] = new Stroke(open, value(i, time), time);
                }
            }
        }

        boolean lit(int id, float time) {
            return strokes[id].lit(time, pneumatic);
        }
        int lockTicks() { return pneumatic ? E235DoorCycle.AIR_LOCK_TICKS : E235DoorCycle.LOCK_TICKS; }
        boolean unlockedSide(int side, float time) {
            int first = side < 0 ? 0 : 4;
            for (int id = first; id < first + 4; id++)
                if (strokes[id].unlocked(time, pneumatic)) return true;
            return false;
        }
    }

    // Create interpolates the client's carriage independently of the server train speed.
    static boolean travelling(CarriageContraptionEntity car) {
        var previous = car.getPrevPositionVec();
        return previous != null && car.position().distanceToSqr(previous) > .0001;
    }

    static void passengerTransition(CarriageContraptionEntity car, int id, boolean open, int age, boolean command) {
        var doors = ANIMATIONS.computeIfAbsent(car, Doors::new);
        float time = doors.time(car, 0);
        var previous = doors.strokes[id];
        if (!command || age >= doors.lockTicks()) {
            doors.strokes[id] = Stroke.settled(open);
            return;
        }
        if (previous != null && previous.open() == open && previous.at() == time - age) return;
        float from = previous == null ? (open ? 0 : 1) : previous.position(id, time - age, doors.pneumatic);
        doors.strokes[id] = new Stroke(open, from, time - age);
    }

    private static Stroke passengerState(CarriageContraptionEntity car, Doors doors, int id) {
        return Stroke.passenger(doors == null ? null : doors.strokes[id],
            E235Layout.doorOpen(car.getContraption(), id), travelling(car));
    }

    public static boolean passengerLampLit(CarriageContraptionEntity car, int door, float partialTick) {
        var doors = ANIMATIONS.get(car);
        return doors != null && door >= 0 && door < 8 &&
            passengerState(car, doors, door).lit(doors.time(car, partialTick), doors.pneumatic);
    }

    static float passengerDoorOpening(CarriageContraptionEntity car, int door, float partialTick) {
        var doors = ANIMATIONS.get(car);
        var stroke = passengerState(car, doors, door);
        return doors == null ? stroke.from() : stroke.position(door, doors.time(car, partialTick), doors.pneumatic);
    }

    public static void draw(CarriageContraptionEntity entity, float partialTick, PoseStack pose,
                            MultiBufferSource buffers, int light) {
        Contraption car = entity.getContraption();
        if (!E235Layout.isCar(car)) return;
        Doors doors = ANIMATIONS.computeIfAbsent(entity,Doors::new);
        float time = doors.time(entity,partialTick);
        doors.update(entity, time);
        doors.runningGear(entity, partialTick);
        pose.pushPose();
        entity.applyLocalTransforms(pose, partialTick);
        Vec3 center = E235Layout.center(car);
        pose.translate(center.x, center.y, center.z);
        boolean coach = E235Layout.isCoach(car);
        boolean trailer = E235Layout.isTrailer(car);
        boolean legacy = E235Layout.isLegacyCab(car);
        int seibu = Seibu2071.number(car);
        CarMesh.Model model = CarMesh.get(seibu!=0 ? "seibu_"+seibu
            : legacy ? "e235_legacy" : trailer ? "e235_saha" : coach ? "e235_motor" : E235Layout.isReversed(car) ? "e235_rear" : "e235");
        GangwayRenderer.draw(entity, partialTick, pose, buffers, light);
        float horizontal = (float)E235Layout.horizontalScale(car);
        float vertical = (float)E235Layout.heightScale(car);
        pose.scale(horizontal, vertical, horizontal);
        Vec3 eye = entity.toLocalVector(net.minecraft.client.Minecraft.getInstance().gameRenderer
            .getMainCamera().getPosition(), partialTick).subtract(center).multiply(1/horizontal, 1/vertical, 1/horizontal);
        var supply=net.createrealtrain.integration.OnboardClient.supply(entity);
        int finish=seibu==0 ? net.createrealtrain.integration.OnboardClient.finish(entity) : 0;
        boolean shaderSaloon = supply==net.createrealtrain.E235Auxiliary.Supply.NORMAL && seibu==0 && IrisShaders.packInUse() && !IrisShaders.shadowPass();
        var member=entity.getCarriage();
        var consist=member==null || member.train==null ? null : member.train.carriages;
        int length=consist==null ? 1 : consist.size(), number=consist==null ? 1 : length-consist.indexOf(member);
        boolean installed=coach && !trailer && (seibu==0
            ? net.createrealtrain.E235Power.carriesPS33(length,number) : Seibu2071.hasPantograph(seibu));
        boolean spare=installed && seibu==0 && length==11 && number==6;
        int snow=net.createrealtrain.integration.OnboardClient.snow(entity);
        boolean snowOnHead=snow!=0 && eye.lengthSqr()<90*90;
        if (installed) {
            float target=net.createrealtrain.integration.OnboardClient.collectorHeight(entity);
            // Preserve normal stroke speed, but let the longest manual stroke finish within 38 ticks.
            boolean raised=target>net.createrealtrain.CatenaryContact.DOWN;
            if (raised && seibu==0) doors.collectorRate=Math.max(.07f,(target-net.createrealtrain.CatenaryContact.DOWN)/38);
            float step=Float.isNaN(doors.lastCollectorTick) ? Float.POSITIVE_INFINITY
                : doors.collectorRate*Math.max(0,entity.tickCount+partialTick-doors.lastCollectorTick);
            doors.lastCollectorTick=entity.tickCount+partialTick;
            if (raised && doors.trackingWire) doors.collectorHeight=target;
            else doors.collectorHeight+=Math.clamp(target-doors.collectorHeight,-step,step);
            doors.trackingWire=seibu==0 && raised && Math.abs(doors.collectorHeight-target)<1e-4;
            if (seibu==0) PantographRenderer.drawPS33(pose,buffers,light,doors.collectorHeight);
            if (snowOnHead && seibu==0)
                CollectorSnow.draw(pose.last(),buffers,light,doors.collectorHeight,snow,false,entity.getId());
            if (spare || seibu!=0) {
                pose.pushPose();
                pose.scale(1,1,-1);
                if (spare) PantographRenderer.drawPS33(pose,buffers,light,6.98);
                else PantographRenderer.draw(pose,buffers,light,doors.collectorHeight);
                if (snowOnHead) CollectorSnow.draw(pose.last(),buffers,light,spare?6.98:doors.collectorHeight,
                    snow,true,entity.getId());
                pose.popPose();
            }
        }
        if (seibu==0) {
            if (supply!=net.createrealtrain.E235Auxiliary.Supply.DARK) {
            for(int id=0;id<8;id++)
                PassengerDoorLamp.draw(pose.last(),buffers,light,id<4 ? -1 : 1,
                    E235Layout.passengerDoorZ(car,id),doors.lit(id,time));
            PassengerDoorLamp.exterior(pose.last(),buffers,light,-1,doors.unlockedSide(-1,time));
            PassengerDoorLamp.exterior(pose.last(),buffers,light,1,doors.unlockedSide(1,time));
            }
        } else {
            SeibuDoorIndicator.draw(pose.last(),buffers,car,
                id->doors.lit(id,time),side->doors.unlockedSide(side,time));
        }
        boolean displayed = false;
        if (seibu==0 && !coach && !legacy && !IrisShaders.shadowPass()) {
            float now=entity.tickCount+partialTick;
            float target=CabInstruments.angle(entity);
            float step=Float.isNaN(doors.handleTick) ? 90 : Math.max(0,now-doors.handleTick)*9;
            doors.handleAngle+=Math.clamp(target-doors.handleAngle,-step,step);
            doors.handleTick=now;
            CabInstruments.draw(entity,eye,pose,buffers);
        }
        var cabLights = net.createrealtrain.integration.OnboardClient.cabLights(entity);
        if (supply==net.createrealtrain.E235Auxiliary.Supply.DARK)
            cabLights=net.createrealtrain.integration.CabLights.OFF;
        boolean gpu = CarGpuMesh.available(buffers);
        var marks=IrisShaders.shadowPass() ? null : CarSpatter.visible(entity,model);
        var damage=coach || legacy || seibu!=0 ? null : FrontDamage.get(entity.getUUID());
        int group=-1;
        for (CarMesh.Batch batch : model.batches()) {
            group++;
            if (batch.collectorBase() && !installed) continue;
            if (!displayed && batch.layer() == 1) {
                screens(entity, partialTick, pose, buffers, model, center);
                displayed = true;
            }
            pose.pushPose();
            if (batch.door() >= 0) transformDoor(pose,batch,doors.value(batch.door(),time),coach,legacy,seibu!=0);
            if (batch.handle()) {
                pose.translate(0,3.65,-16.045);
                pose.mulPose(Axis.XP.rotationDegrees(doors.handleAngle));
                pose.translate(0,-3.65,16.045);
            }
            if (batch.bogie() >= 0) {
                int i = batch.bogie();
                double z = i == 0 ? -12.06 : 12.14;
                if (E235Layout.isUniform(car)) {
                    double pivot = (i == 0 ? -1 : 1) * E235Layout.BOGEY_SPACING / (2d * E235Layout.COMPACT_SCALE);
                    pose.translate(0,0,pivot-z);
                }
                pose.translate(0, .744, z);
                pose.mulPose(Axis.YP.rotationDegrees(doors.yaw[i]));
                pose.mulPose(Axis.XP.rotationDegrees(doors.pitch[i]));
                // Body proportions change independently of the fixed Create standard rail gauge.
                pose.scale((float)(.965625 / 1.035 / horizontal),1,1);
                pose.translate(0, -.744, -z);
                if (batch.wheel() >= 0) {
                    double halfAxle = legacy ? 1.84 : 1.4;
                    double axle = z + ((batch.wheel() & 1) == 0 ? -halfAxle : halfAxle);
                    pose.translate(0, .744, axle);
                    pose.mulPose(Axis.XP.rotationDegrees(doors.wheelAngle));
                    pose.translate(0, -.744, -axle);
                }
            }
            var shell=damage==null ? batch : damage.shell(batch);
            shell.draw(pose.last(), buffers, light, model, eye, cabLights, shaderSaloon,supply,finish,gpu);
            if (shell!=batch)
                damage.panel().draw(pose.last(),buffers,light,model,eye,cabLights,shaderSaloon,supply,finish,false);
            if (shaderSaloon) batch.drawSaloonLight(pose.last(),buffers,model);
            if (marks!=null) for (var mark:marks) mark.draw(group,pose.last(),buffers,light);
            if (spare && batch.collectorBase()) {
                pose.scale(1,1,-1);
                batch.draw(pose.last(),buffers,light,model,eye,cabLights,false,supply,finish,gpu);
            }
            pose.popPose();
        }
        if (model.windshield()!=null) {
            float phase=doors.wipers.phase(entity,partialTick,snow&63);
            model.windshield().blades(phase,pose,buffers,light,model,eye,cabLights,supply);
            if ((snow&63)!=0 && !IrisShaders.shadowPass() && eye.lengthSqr()<88*88)
                Windshield.glass(pose.last(),buffers,light,snow&63,phase,eye);
        }
        if (snow!=0) {
            double range=entity.distanceToSqr(net.minecraft.client.Minecraft.getInstance().gameRenderer
                .getMainCamera().getPosition());
            int seed=entity.getUUID().hashCode();
            SnowCover.draw(pose.last(),buffers,light,model,snow,installed,spare,range,seed);
            if (range<48*48 && !IrisShaders.shadowPass())
                SnowWake.draw(entity,pose.last(),buffers,eye,seed,time,partialTick,snow);
            if (!coach && seibu==0 && range<88*88)
                CabSnow.draw(pose.last(),buffers,light,model,snow,seed);
        }
        if (!displayed) screens(entity, partialTick, pose, buffers, model, center);
        if (damage!=null && !IrisShaders.shadowPass()) damage.glass(pose.last(),buffers,light);
        if (!coach && !legacy && seibu==0 && !IrisShaders.shadowPass())
            CabLampGlow.draw(pose.last(),buffers,eye,cabLights,snow==0 ? 0 :
                Math.min(1f,(snow&63)/12f)*entity.level().getRainLevel(partialTick));
        pose.popPose();
    }

    private static void transformDoor(PoseStack pose,CarMesh.Batch batch,float t,boolean coach,boolean legacy,boolean seibu) {
        int id = batch.door();
        if (id < 8) {
            double depth=seibu ? .069 : 0;
            double travel=seibu ? Seibu2071.DOOR_HALF : 1.125;
            pose.translate((id<4 ? 1 : -1)*depth*Math.min(1,t*7),0,(batch.firstLeaf() ? -1 : 1)*travel*t);
        } else if (id < 10) {
            int side = id == 8 ? -1 : 1;
            double x=side*(seibu ? 2.46 : 2.53);
            double z=seibu ? Seibu2071.CREW_Z+.51 : -13.59;
            pose.translate(x,0,z);
            pose.mulPose(Axis.YP.rotationDegrees(side*90*t));
            pose.translate(-x,0,-z);
        } else if (id == 10 && legacy) {
            pose.translate(1.20*t, 0, 0);
        } else if (id == 10 && !coach) {
            double x=seibu ? Seibu2071.PARTITION_HINGE : .86;
            double z=seibu ? Seibu2071.PARTITION_Z : -13.30;
            pose.translate(x,0,z);
            pose.mulPose(Axis.YP.rotationDegrees(90*t));
            pose.translate(-x,0,-z);
        } else if (id == Seibu2071.FRONT_DOOR && seibu) {
            pose.translate(Seibu2071.FRONT_HINGE,0,Seibu2071.FRONT_Z);
            pose.mulPose(Axis.YP.rotationDegrees(90*t));
            pose.translate(-Seibu2071.FRONT_HINGE,0,-Seibu2071.FRONT_Z);
        } else {
            pose.translate(1.54*t, 0, 0);
        }
    }

    private static void screens(CarriageContraptionEntity car, float tick, PoseStack pose,
                                MultiBufferSource buffers, CarMesh.Model model, Vec3 center) {
        if (net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()
                .distanceToSqr(car.position()) > 128*128) return;
        var camera = car.toLocalVector(net.minecraft.client.Minecraft.getInstance().gameRenderer
                .getMainCamera().getPosition(), tick).subtract(center);
        for (CarMesh.Screen lcd : model.screens()) {
            double scale = E235Layout.horizontalScale(car.getContraption());
            double dx = camera.x / scale - lcd.x(), dy = camera.y / E235Layout.heightScale(car.getContraption()) - lcd.y(),
                dz = camera.z / scale - lcd.z();
            var normal = lcd.normal();
            double range = lcd.kind() == 2 || lcd.kind() == 3 ? 144 : 24;
            if (dx*normal.x + dy*normal.y + dz*normal.z < 0 || dx*dx+dz*dz > range*range) continue;
            pose.pushPose();
            pose.translate(lcd.x(), lcd.y(), lcd.z());
            pose.mulPose(lcd.rotation());
            // Interior LCDs already sit on their own inclined planes in front of
            // the bezels. Extra displacement causes parallax beyond the frame.
            pose.translate(0,0,lcd.kind()<=1 ? .001 : lcd.kind()>=5 && lcd.kind()<=8 ? .004 : .014);
            OnboardDisplay.render(pose, buffers, lcd.width(), lcd.height(), tick, car, lcd.kind(), lcd.x()<0);
            pose.popPose();
        }
    }
    private CarRenderer() {}
}
