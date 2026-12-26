package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createrealtrain.integration.CabLights;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;

/** Wind-packed snow on the E235 cab. All distances are in the original, unscaled car mesh. */
final class CabSnow {
    private static final RenderType SNOW = RenderType.entitySolid(
        ResourceLocation.withDefaultNamespace("textures/block/snow.png"));
    private static final Map<CarMesh.Model, Integer> ENDS = new WeakHashMap<>();
    // One current mesh per visible end. Amount changes at most twice a second.
    private static final LinkedHashMap<Integer, Drift> DRIFTS = new LinkedHashMap<>(24, .75f, true);
    private static final int RING = 8;
    private static final int STRIDE = 6;

    private CabSnow() {}

    static void draw(PoseStack.Pose pose, MultiBufferSource buffers, int light,
                     CarMesh.Model model, int packed, int seed) {
        if (packed == 0) return;
        int end = ENDS.computeIfAbsent(model, CabSnow::end);
        if (end == 0) return;
        int level = (packed >>> (end < 0 ? 0 : 24)) & 63;
        if (level < 12) return; // the existing ledge dusting is enough
        Drift drift = DRIFTS.get(seed);
        if (drift == null || drift.level != level || drift.end != end) {
            drift = new Drift(level, end, seed);
            DRIFTS.put(seed, drift);
            if (DRIFTS.size() > 24) DRIFTS.pollFirstEntry();
        }
        VertexConsumer out = buffers.getBuffer(SNOW);
        if (drift.spray != null) drift.spray.draw(pose, out, light);
        for (Bank bank : drift.banks) if (bank != null) bank.draw(pose, out, light);
    }

    // Both current leading and trailing E235 models have their cab at local -Z.
    // The carriage transform turns the rear model. A reversed mesh would use the other sample.
    private static int end(CarMesh.Model model) {
        for (var batch : model.batches()) {
            if (batch.cabLamp() != CabLights.HEAD) continue;
            float[] v = batch.vertices();
            for (int i = 0; i < v.length; i += 5)
                if (v[i+1] > 5.6f && Math.abs(v[i+2]) > 17.20f)
                    return v[i+2] < 0 ? -1 : 1;
        }
        return 0;
    }

    private enum Patch {
        // First visible depth, sections, centre, half-span, height, half-height, projection.
        SILL(.18f, 24, 0, 2.08f, 2.028f, .103f, .141f),
        CHEVRON(.30f, 25, 0, 1.38f, 2.64f, .34f, .122f),
        RIDGE(.37f, 17, -.09f, 1.09f, 3.108f, .122f, .089f),
        WIPERS(.23f, 20, -.14f, 1.61f, 3.604f, .064f, .116f),
        SKIRT(.21f, 26, 0, 1.49f, .55f, .158f, .183f),
        COUPLING(.19f, 9, 0, .258f, 1.194f, .107f, .32f),
        CLUMP(.34f, 7, -.143f, .105f, 1.145f, .134f, .105f);

        final float onset, x, width, y, height, depth;
        final int sections;

        Patch(float onset, int sections, float x, float width, float y, float height, float depth) {
            this.onset = onset;
            this.sections = sections;
            this.x = x;
            this.width = width;
            this.y = y;
            this.height = height;
            this.depth = depth;
        }
    }

    private static final class Drift {
        final int level, end;
        final Bank[] banks;
        final Spray spray;

        Drift(int level, int end, int seed) {
            this.level = level;
            this.end = end;
            spray = level >= 16 ? new Spray(level / 63f, end, seed) : null;
            var patches = Patch.values();
            banks = new Bank[patches.length];
            for (Patch patch : patches) {
                float amount = (level / 63f - patch.onset) / (1 - patch.onset);
                if (amount > 0) banks[patch.ordinal()] = new Bank(patch, amount, end, seed);
            }
        }
    }

    /**
     * A shallow relief between the deeper drifts. Its edge dips into the printed nose panel,
     * so bare paint emerges in irregular holes rather than showing a rectangular translucent decal.
     */
    private static final class Spray {
        private static final int W = 49, H = 21;
        private final float[] vertices = new float[W*H*3];
        private final int[] colour = new int[W*H];
        private final short[] faces = new short[(W-1)*(H-1)];
        private int size;

        Spray(float level, int end, int seed) {
            float phase = (seed & 255) * .0246f;
            float lean = .11f * (float)Math.sin(phase);
            float limit = 1.08f - level;
            for (int j = 0; j < H; j++) {
                for (int i = 0; i < W; i++) {
                    int p = j*W + i;
                    float x = (i - W/2)*.078f;
                    float y = 2.036f + j*.075f;
                    int hash = seed ^ i*0x539bd03d ^ j*0x4f1bbcdc;
                    hash ^= hash >>> 16;
                    hash *= 0x21f0aaad;
                    hash ^= hash >>> 15;
                    float speck = (hash & 255)/255f;
                    float gust = (float)(.14*Math.sin(phase+x*9+y*13) + .085*Math.cos(x*23-y*31)
                        + .065*Math.sin(x*41+phase*5+y*18));
                    float dx = x - lean*(3.42f-y);
                    float a = Math.abs(dx);
                    // A broad foot, a neck and the upturned shoulders below the wipers.
                    float foot = .98f - .44f*a - (y-2.04f)*1.93f;
                    float bow = 1 - .51f*dx*dx - 3.5f*square(y-2.635f-.16f*dx*dx);
                    float neck = .90f - 1.55f*dx*dx - 2.21f*square(y-2.45f);
                    float flecks = .24f - .135f*a - .14f*Math.abs(y-2.9f);
                    float density = Math.max(Math.max(foot, bow), Math.max(neck, flecks))
                        + gust + .32f*(speck-.5f) + .19f*square(speck*speck) - limit;
                    float relief = Math.clamp(density*.067f, -.012f, .063f);
                    if (i == 0 || i == W-1 || j == 0 || j == H-1) relief = -.012f;
                    if (i != 0 && i != W-1) x += .028f*(speck-.5f);
                    if (j != 0 && j != H-1) y += .025f*(((hash >>> 8) & 255)/255f-.5f);
                    int v = p*3;
                    vertices[v] = -end*x;
                    vertices[v+1] = y;
                    vertices[v+2] = end*((y < 2.16f ? 17.238f : 17.245f) + relief);
                    if (relief > 0) {
                        int value = (int)Math.clamp(200 + 380*relief + 21*speck, 200, 237);
                        colour[p] = 0xff000000 | value<<16 | (value+9)<<8 | Math.min(255,value+19);
                    }
                }
            }
            for (int j = 0; j < H-1; j++) for (int i = 0; i < W-1; i++) {
                int p = j*W + i;
                if ((colour[p] | colour[p+1] | colour[p+W] | colour[p+W+1]) != 0)
                    faces[size++] = (short)p;
            }
        }

        private static float square(float value) {
            return value*value;
        }

        void draw(PoseStack.Pose pose, VertexConsumer out, int light) {
            for (int i = 0; i < size; i++) {
                int p = faces[i];
                emit(pose,out,light,p);
                emit(pose,out,light,p+W);
                emit(pose,out,light,p+W+1);
                emit(pose,out,light,p+1);
            }
        }

        private void emit(PoseStack.Pose pose, VertexConsumer out, int light, int p) {
            int v = p*3;
            float x = vertices[v], y = vertices[v+1], z = vertices[v+2];
            out.addVertex(pose,x,y,z).setColor(colour[p] == 0 ? 0xffb8cad5 : colour[p])
                .setUv(.5f+x*.23f, y*.24f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose,0,.18f,z < 0 ? -.984f : .984f);
        }
    }

    /** Closed, tapered elliptical sections. The back of each drift intersects the supporting metal. */
    private static final class Bank {
        final float[] points;
        final int[] tint;
        final int count;

        Bank(Patch patch, float amount, int end, int seed) {
            count = (patch.sections + 1) * RING;
            points = new float[count * STRIDE];
            tint = new int[count];
            float scale = (float)Math.sqrt(amount);
            float spread = patch == Patch.SKIRT ? .70f + .30f * scale : .47f + .53f * scale;
            float phase = ((seed * 0x45d9f3b) >>> 16) * .000096f + patch.ordinal() * 1.613f;
            for (int i = 0; i <= patch.sections; i++) {
                float u = i * (2f / patch.sections) - 1f;
                float x = patch.x + u * patch.width * spread;
                if (patch == Patch.CHEVRON || patch == Patch.RIDGE)
                    x += .095f * wave(phase) + .052f * wave(phase + u*3);
                float a = Math.abs(x);
                float noise = .55f * wave(phase + x * 10) + .3f * wave(phase * 2 + x * 24)
                    + .15f * wave(phase * 3 + x * 43);
                float y = patch.y;
                float back = 17.245f;
                float height = patch.height * scale;
                float projection = patch.depth * scale;
                switch (patch) {
                    case CHEVRON -> {
                        y += .195f*x*x + .056f*x*wave(phase);
                        height *= 1 - .22f * u*u;
                    }
                    case RIDGE -> y += .17f*x*x - .065f*x*wave(phase);
                    case SILL -> {
                        // Top of the projecting green lip rolls upward at each corner.
                        y += Math.max(0, a-1.75f) * .30f;
                        back = 17.264f;
                    }
                    case WIPERS -> {
                        back = 17.259f;
                        height *= .80f + .16f * wave(x*8);
                    }
                    case SKIRT -> {
                        // The central bar ends at y=.56. Follow the splayed cheeks out to each side.
                        float turn = Math.max(0, a-.66f + .041f*x*wave(phase));
                        y += turn*turn*.93f;
                        height *= 1 + .55f*Math.min(1, turn*2.4f);
                        back = a < .26f ? 17.216f : 17.239f - Math.max(0, a-.26f)*.036f;
                    }
                    case COUPLING -> {
                        // The coupler extends beyond the skirt. Cap its horizontal face and the shaft.
                        back = 17.68f - .21f*scale;
                        projection += .015f;
                        y += .057f * (1 - Math.abs(u)) * scale;
                    }
                    case CLUMP -> {
                        back = 17.699f;
                        y -= .04f * scale * wave(u*3);
                    }
                }
                y += height * .24f * noise;
                float taper = (float)Math.sqrt(Math.max(0, 1 - u*u*u*u)) * (1 + .19f * noise);
                // A zero-radius end closes the last quad to a triangle.
                if (i == 0 || i == patch.sections) taper = 0;
                for (int j = 0; j < RING; j++) {
                    float angle = j * (float)(2 * Math.PI / RING);
                    float r = taper * (1 + .095f * wave(phase + j*2 + x*29));
                    float py = y + height * r * (float)Math.cos(angle);
                    if (patch == Patch.WIPERS) py = Math.min(py, 3.682f); // glass starts at 3.69
                    float pz = back - .009f + .5f*projection*r*(1 + wave(angle));
                    int index = i * RING + j;
                    int v = index * STRIDE;
                    points[v] = -end*x;
                    points[v+1] = py;
                    points[v+2] = end*pz;
                    int shade = (int)Math.clamp(233 + 14 * Math.cos(angle) + 8 * noise, 206, 248);
                    tint[index] = 0xff000000 | shade << 16 | (shade+5) << 8 | Math.min(shade+17, 255);
                }
            }
            for (int p = 0; p < count; p++) normal(p);
        }

        private static float wave(float angle) {
            return (float)Math.sin(angle);
        }

        private void normal(int vertex) {
            int row = vertex / RING;
            int side = vertex % RING;
            int center = Math.clamp(row, 1, count / RING - 2) * RING;
            int a = (center - RING + side) * STRIDE;
            int b = (center + RING + side) * STRIDE;
            int c = (center + (side + RING - 1) % RING) * STRIDE;
            int d = (center + (side + 1) % RING) * STRIDE;
            float ux = points[b] - points[a], uy = points[b+1] - points[a+1], uz = points[b+2] - points[a+2];
            float vy = points[d+1] - points[c+1], vz = points[d+2] - points[c+2];
            float nx = uy*vz - uz*vy, ny = -ux*vz, nz = ux*vy;
            float length = Math.max(1e-7f, (float)Math.sqrt(nx*nx + ny*ny + nz*nz));
            int n = vertex * STRIDE + 3;
            points[n] = nx / length;
            points[n+1] = ny / length;
            points[n+2] = nz / length;
        }

        void draw(PoseStack.Pose pose, VertexConsumer out, int light) {
            for (int i = 0; i < count-RING; i++) {
                int next = i % RING == RING-1 ? i - RING + 1 : i + 1;
                emit(pose,out,light,i);
                emit(pose,out,light,i+RING);
                emit(pose,out,light,next+RING);
                emit(pose,out,light,next);
            }
        }

        private void emit(PoseStack.Pose pose, VertexConsumer out, int light, int index) {
            int v = index * STRIDE;
            float x = points[v], y = points[v+1], z = points[v+2];
            out.addVertex(pose,x,y,z).setColor(tint[index]).setUv(.5f+x*.21f,.06f+y*.235f)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose,points[v+3],points[v+4],points[v+5]);
        }
    }
}
