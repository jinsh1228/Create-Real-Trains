package net.createrealtrain.client;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import java.util.WeakHashMap;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;

/** One low resolution lighting probe per car. No mirror pass, texture readback or chunk loading. */
final class N700SFinish {
    private static final WeakHashMap<CarriageContraptionEntity, N700SFinish> PROBES = new WeakHashMap<>();
    private long next;
    float groundR=.39f, groundG=.38f, groundB=.36f, roof, wet, day, phase;
    private N700SFinish() {}

    /** Outer face of the laminated cab glass. Keep the standard lightly tinted interior view. */
    static boolean glass(String group, PoseStack.Pose pose, MultiBufferSource buffers, int light,
                         Vec3 eye, CarMesh.Batch batch) {
        boolean side = group.equals("cabside");
        boolean lens = group.equals("lampglass");
        if (!lens && !side && !group.equals("windshield")) return false;
        if (eye.z > -17.9 && Math.abs(eye.x) < 2.9 && eye.y < 5.8) return false;
        var out = buffers.getBuffer(E235Glazing.LAYER);
        var verts = batch.vertices();
        var normals = batch.normals();
        var normal = new Vector3f();
        for (int i = 0; i < verts.length; i += 5) {
            float x = verts[i], y = verts[i+1], z = verts[i+2];
            int q = i/20*3;
            float nx = normals[q], ny = normals[q+1], nz = normals[q+2];
            float vx = (float)eye.x-x, vy = (float)eye.y-y, vz = (float)eye.z-z;
            float inv = (float)(1.0/Math.sqrt(.0001+vx*vx+vy*vy+vz*vz));
            float incidence = Math.min(1f,Math.abs((nx*vx+ny*vy+nz*vz)*inv));
            float grazing = (1-incidence)*(1-incidence);
            float reflection = (float)Math.exp(-Math.abs(y - 4.31 - .11*vy*inv + x*x*.061)*16);
            float sky = Math.clamp(.4f + vy*inv*.53f + reflection*.18f,0f,1f);
            int alpha = (int)((side ? 204 : 183)+46*grazing);
            int r = (int)(7+24*sky+34*grazing);
            int g = (int)((side ? 21 : 46)+54*sky+47*grazing);
            int b = (int)(56+63*sky+49*grazing);
            if (lens) {
                float glint = (float)Math.exp(-Math.abs(ny-.37f-.09f*vy*inv)*42);
                alpha = Math.round(14+21*grazing+23*glint);
                r=211; g=229; b=243;
            }
            int argb = alpha<<24 | r<<16 | g<<8 | b;
            pose.transformNormal(nx,ny,nz,normal);
            out.addVertex(pose,x,y,z).setColor(argb).setUv(E235Glazing.WHITE_U,E235Glazing.WHITE_V)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(normal.x,normal.y,normal.z);
        }
        return true;
    }

    static N700SFinish observe(CarriageContraptionEntity car, float tick, Vec3 eye) {
        var level = Minecraft.getInstance().level;
        if (level == null || level != car.level()) return null;
        var probe = PROBES.computeIfAbsent(car, key -> new N700SFinish());
        var center = car.toGlobalVector(net.createrealtrain.E235Layout.center(car.getContraption()),tick);
        Vec3 forward = car.applyRotation(new Vec3(0,0,1),tick);
        probe.phase = (float)(center.dot(forward) % 40);
        if (level.getGameTime() < probe.next) return probe;
        probe.next = level.getGameTime() + (eye.lengthSqr() < 40 * 40 ? 5 : 16);
        probe.day = 1f - E235CabinGlow.skyDarkening(level,tick)/12f;
        probe.wet = level.getRainLevel(tick);
        var side = car.applyRotation(new Vec3(eye.x >= 0 ? 1 : -1,0,0),tick);
        var top = BlockPos.containing(center.add(0,5,0));
        if (level.hasChunkAt(top)) probe.roof = level.canSeeSky(top) ? 0 : 1;
        int red = 0, green = 0, blue = 0, count = 0;
        for (int i = 0; i < 3; i++) {
            var at = BlockPos.containing(center.add(side.scale(3+i)).add(0,-.1,0));
            if (!level.hasChunkAt(at)) continue;
            for (int down = 0; down < 4; down++,at=at.below()) {
                var state = level.getBlockState(at);
                if (state.isAir()) continue;
                int c = state.getMapColor(level,at).col;
                if (c == 0) continue;
                red += (c >> 16) & 255;
                green += (c >> 8) & 255;
                blue += c & 255;
                count++;
                break;
            }
        }
        if (count > 0) {
            float blend = .28f;
            probe.groundR += (red / (255f*count) - probe.groundR) * blend;
            probe.groundG += (green / (255f*count) - probe.groundG) * blend;
            probe.groundB += (blue / (255f*count) - probe.groundB) * blend;
        }
        return probe;
    }
}
