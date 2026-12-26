package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.WeakHashMap;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E5Baggage;
import net.createrealtrain.E5InteriorLayout;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One model per occupied slot. The two original shelves carry independent piles of luggage. */
final class E5BaggageRenderer {
    private static final WeakHashMap<CarriageContraptionEntity, Load> LOADS = new WeakHashMap<>();
    private static final Direction[] FACES = {null, Direction.UP, Direction.DOWN, Direction.NORTH,
            Direction.SOUTH, Direction.EAST, Direction.WEST};

    private record Parcel(int slot, float x, float y, float z, float size, Quaternionf rotation,
                          Vector3f center) {}
    private record Pile(double x, double y, double z, double phase, float give, List<Parcel> parcels) {}

    private E5BaggageRenderer() {}

    static void draw(CarriageContraptionEntity car, int number, Vec3 eye, PoseStack pose, MultiBufferSource buffers,
                     int light, E235Auxiliary.Supply supply, float tick) {
        int side = E5InteriorLayout.baggageSide(number);
        if (side == 0 || side * eye.x > 1.5 || Math.abs(eye.y - 3.2) > 4) return;
        double z = E5InteriorLayout.baggageZ(number);
        double distance = eye.distanceToSqr(1.65 * side, 3.19, z);
        if (distance > 12 * 12 || IrisShaders.shadowPass()) return;
        var stacks = E5Baggage.visible(car);
        if (stacks.size() != E5Baggage.SIZE) {
            LOADS.remove(car);
            return;
        }
        int minimum = supply == E235Auxiliary.Supply.NORMAL ? 15 :
                      supply == E235Auxiliary.Supply.RESERVE ? 8 : 0;
        int lighting = LightTexture.pack(Math.max(minimum, LightTexture.block(light)), LightTexture.sky(light));
        var load = LOADS.computeIfAbsent(car, ignored -> new Load());
        if (load.contents != stacks) load.pack(car, number, stacks);
        load.sway(car, tick);
        var renderer = Minecraft.getInstance().getItemRenderer();
        // Reduce distant piles as units. Never draw a top item without the stack supporting it.
        for (var pile : load.piles) {
            if (distance > 25 && pile.x > 1.75 || distance > 64 && Math.abs(pile.z) > .33) continue;
            pose.pushPose();
            pose.translate(side * pile.x, pile.y, z + side * pile.z);
            float roll = load.motion.tilt(pile.phase, pile.give)
                    + (float) load.motion.lean() * Math.min(1, pile.give / .03f);
            pose.mulPose(Axis.XP.rotation(roll));
            pose.mulPose(Axis.ZP.rotation(load.motion.tilt(pile.phase + 1.8, pile.give * .48f)));
            for (var p : pile.parcels) {
                var stack = stacks.get(p.slot);
                var baked = renderer.getModel(stack, car.level(), null, p.slot);
                pose.pushPose();
                pose.translate(side * p.x, p.y, side * p.z);
                pose.scale(p.size, p.size, p.size);
                pose.translate(-p.center.x, -p.center.y, -p.center.z);
                pose.mulPose(p.rotation);
                renderer.render(stack, ItemDisplayContext.FIXED, false, pose, buffers, lighting,
                        OverlayTexture.NO_OVERLAY, baked);
                pose.popPose();
            }
            pose.popPose();
        }
    }

    private static final class Load {
        private final List<Pile> piles = new ArrayList<>();
        private List<ItemStack> contents;
        private double last = -1;
        private final BaggageMotion motion = new BaggageMotion();

        void sway(CarriageContraptionEntity car, float tick) {
            double now = car.tickCount + tick;
            double dt = last < 0 ? 0 : Math.clamp((now - last) * .05, 0, .2);
            last = now;
            double measured = net.createrealtrain.integration.OnboardClient.speed(car);
            motion.step(dt, Math.max(0, measured), net.createrealtrain.integration.OnboardClient.baggageAcceleration(car));
        }

        void pack(CarriageContraptionEntity car, int number, List<ItemStack> stacks) {
            contents = stacks;
            piles.clear();
            for (int deck = 0; deck < 2; deck++) {
                List<Integer> slots = new ArrayList<>();
                for (int i = deck * E5Baggage.PAGE; i < (deck + 1) * E5Baggage.PAGE; i++)
                    if (!stacks.get(i).isEmpty()) slots.add(i);
                int count = slots.size();
                if (count == 0) continue;
                // Boxes form a stable base. Thin objects go on top or lean against the side.
                var renderer = Minecraft.getInstance().getItemRenderer();
                slots.sort(java.util.Comparator.comparingInt(i ->
                        bulky(renderer.getModel(stacks.get(i), car.level(), null, i)) ? 0 : 1));
                int across = count == 1 ? 1 : count <= 9 ? 2 : count <= 23 ? 3 : 4;
                int deep = count <= 2 ? 1 : count <= 10 ? 2 : count <= 22 ? 3 : 4;
                int bases = Math.min(count, across * deep);
                double lane = (number == 9 ? .87 : 1.056) / across;
                for (int i = 0; i < bases; i++) {
                    int rank = i / across, column = i % across;
                    double along = (column - (across - 1) * .5) * lane;
                    double inward = deck == 1 ? (rank == 0 ? 1.278 : 1.70 + (rank - .5) * (.92 / (deep - 1)))
                            : 1.065 + (rank + .5) * (Math.min(1.55, .59 * deep) / deep);
                    double room = deck == 1 ? (rank == 0 ? .412 : .91 / (deep - 1)) : Math.min(.57, 1.52 / deep);
                    double floor = deck == 1 ? 3.217 : 2.121;
                    int height = 1 + (count - i - 1) / bases;
                    double ceiling = (deck == 0 ? .88 : .94) / height;
                    var random = RandomSource.create(0x5e523L + number * 733L + slots.get(i) * 317L);
                    List<Parcel> parcels = new ArrayList<>(height);
                    boolean leaning = false;
                    double bottom = 0;
                    for (int j = i; j < count; j += bases) {
                        int slot = slots.get(j);
                        var baked = renderer.getModel(stacks.get(slot), car.level(), null, slot);
                        boolean thin = !bulky(baked);
                        boolean last = j + bases >= count;
                        leaning |= thin;
                        int sign = random.nextBoolean() ? 1 : -1;
                        float yaw = random.nextFloat() * (thin ? 56 : 38) - (thin ? 28 : 19);
                        float pitch = thin ? (last ? -14 - random.nextFloat() * 28 : -83 - random.nextFloat() * 6)
                                : (random.nextFloat() - .5f) * (last ? 7 : 2);
                        float roll = (thin ? 11 + random.nextFloat() * 23 : random.nextFloat() * (last ? 6 : 1)) * sign;
                        var rotation = new Quaternionf().rotateY((float) Math.toRadians(yaw - E5InteriorLayout.baggageSide(number) * 90))
                                .rotateX((float) Math.toRadians(pitch)).rotateZ((float) Math.toRadians(roll));
                        var bounds = bounds(baked, rotation, slot);
                        var center = bounds[0].lerp(bounds[1], .5f, new Vector3f());
                        var delta = bounds[1].sub(bounds[0]);
                        float fit = (float) Math.min(.68 / Math.max(.01, delta.y), Math.min(ceiling / Math.max(.01,delta.y),
                                Math.min(room / Math.max(.01,delta.x), lane / Math.max(.01,delta.z))));
                        float size = Math.min(1.15f, fit * (.83f + .14f * random.nextFloat()));
                        float dx = (float) ((random.nextFloat() - .5) * (room - size * delta.x) * .8);
                        float dz = (float) ((random.nextFloat() - .5) * (lane - size * delta.z) * .82);
                        if (thin && last && height == 1) dz = (float) (-sign * .47 * (lane - size * delta.z));
                        parcels.add(new Parcel(slot, dx, (float) (bottom + .5 * delta.y * size), dz, size, rotation, center));
                        bottom += delta.y * size * (thin ? .85 : .994);
                    }
                    piles.add(new Pile(inward, floor, along, random.nextDouble() * Math.PI * 2,
                            (leaning ? .030f : .012f) / Math.max(1, height * .65f), parcels));
                }
            }
        }
    }

    private static boolean bulky(BakedModel model) { return model.isGui3d() || model.isCustomRenderer(); }

    // Measure the actual item quads once on inventory changes, including FIXED display transforms.
    // A custom renderer without baked geometry uses the unit cube as a conservative envelope.
    private static Vector3f[] bounds(BakedModel model, Quaternionf rotation, int seed) {
        var pose = new PoseStack();
        pose.mulPose(rotation);
        model.getTransforms().getTransform(ItemDisplayContext.FIXED).apply(false, pose);
        pose.translate(-.5f, -.5f, -.5f);
        var matrix = pose.last().pose();
        var lo = new Vector3f(Float.POSITIVE_INFINITY);
        var hi = new Vector3f(Float.NEGATIVE_INFINITY);
        var point = new Vector3f();
        var rng = RandomSource.create(seed);
        if (!model.isCustomRenderer()) for (var face : FACES) {
            rng.setSeed(42);
            for (var quad : model.getQuads(null, face, rng)) {
                // A generated item's broad front/back quads include transparent padding.
                // Use the extruded contour to find the real edge touching the shelf.
                if (!bulky(model) && quad.getDirection().getAxis() == Direction.Axis.Z) continue;
                int[] v = quad.getVertices();
                for (int k = 0; k < 4; k++) {
                    int at = k * (v.length / 4);
                    point.set(Float.intBitsToFloat(v[at]), Float.intBitsToFloat(v[at+1]),
                            Float.intBitsToFloat(v[at+2])).mulPosition(matrix);
                    lo.min(point);
                    hi.max(point);
                }
            }
        }
        if (!lo.isFinite() || !hi.isFinite()) for (int i = 0; i < 8; i++) {
            point.set(i & 1, i >> 1 & 1, i >> 2 & 1).mulPosition(matrix);
            lo.min(point);
            hi.max(point);
        }
        return new Vector3f[]{lo,hi};
    }
}
