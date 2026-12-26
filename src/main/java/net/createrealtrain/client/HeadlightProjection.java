package net.createrealtrain.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.io.IOException;
import java.util.WeakHashMap;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235Layout;
import net.createrealtrain.Seibu2071;
import net.createrealtrain.integration.CabLights;
import net.createrealtrain.integration.OnboardClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Light the already rendered surfaces without rebuilding track meshes or touching the light engine. */
public final class HeadlightProjection {
    private static final ResourceLocation ID=ResourceLocation.fromNamespaceAndPath("create_real_trains","headlight");
    private static final WeakHashMap<CarriageContraptionEntity,HeadlightProjection> CABS=new WeakHashMap<>();
    private static ShaderInstance shader;
    private static TextureTarget scene;
    private final float[] limits=new float[17*9];
    private Vec3 lastOrigin, lastDirection;
    private HeadlightProjection second;
    private long lastScan;

    public static void register(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),ID,DefaultVertexFormat.POSITION),
            next->shader=next);
    }

    static void release() {
        CABS.clear();
        if (scene!=null) scene.destroyBuffers();
        scene=null;
    }

    // One colour + depth copy shared by all visible cabs. Never sample a live attachment.
    private static void capture(Minecraft mc) {
        var frame=mc.getMainRenderTarget();
        try {
            if (scene==null || scene.width!=frame.width || scene.height!=frame.height
                    || scene.isStencilEnabled()!=frame.isStencilEnabled()) {
                if (scene!=null) scene.destroyBuffers();
                scene=new TextureTarget(frame.width,frame.height,true,Minecraft.ON_OSX);
                if (frame.isStencilEnabled()) scene.enableStencil();
            }
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,frame.frameBufferId);
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,scene.frameBufferId);
            GlStateManager._glBlitFrameBuffer(0,0,frame.width,frame.height,0,0,frame.width,frame.height,
                GL11.GL_COLOR_BUFFER_BIT|GL11.GL_DEPTH_BUFFER_BIT,GL11.GL_NEAREST);
        } finally {
            frame.bindWrite(false);
        }
        shader.setSampler("SceneDepth",scene.getDepthTextureId());
        shader.setSampler("SceneColor",scene.getColorTextureId());
    }

    // Wall distances in an angular grid, measured down the train axis. A ray hitting
    // the track bed is not an obstruction for the neighbouring, shallower ray.
    private void scan(Level level,Vec3 origin,Vec3 forward,Vec3 right,int distance) {
        long tick=level.getGameTime();
        if (lastOrigin!=null && (tick==lastScan || tick-lastScan<6 && tick>=lastScan
                && lastOrigin.distanceToSqr(origin)<.09 && lastDirection.dot(forward)>.9998)) return;
        lastScan=tick;
        lastOrigin=origin;
        lastDirection=forward;
        var up=right.cross(forward);
        for (int y=0;y<9;y++) for (int x=0;x<17;x++) {
            Vec3 ray=forward.add(right.scale((x-8)/16d)).add(up.scale((y-7)/16d));
            var hit=level.clip(new ClipContext(origin,origin.add(ray.scale(distance)),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
            limits[y*17+x]=hit.getType()==HitResult.Type.BLOCK && hit.getDirection().getAxis()!=Direction.Axis.Y
                ? (float)hit.getLocation().subtract(origin).dot(forward) : distance;
        }
    }

    static void draw(RenderLevelStageEvent event,float darkness) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || shader==null || IrisShaders.packInUse() || IrisShaders.shadowPass()) return;
        var frame=mc.getMainRenderTarget();
        if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=frame.frameBufferId) return;
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(true);
        var eye=event.getCamera().getPosition();
        var previous=RenderSystem.getShader();
        Matrix4f clip=null;
        try {
            for (var entity:mc.level.entitiesForRendering()) {
                if (!(entity instanceof CarriageContraptionEntity car) || !car.validForRender || car.firstPositionUpdate
                        || car.getContraption()==null || OnboardClient.cabLights(car)!=CabLights.HEAD
                        || OnboardClient.supply(car)==E235Auxiliary.Supply.DARK || Seibu2071.number(car.getContraption())!=0) continue;
                var body=car.getContraption();
                boolean e5 = net.createrealtrain.Shinkansen.number(body) != 0;
                boolean j = net.createrealtrain.N700S.number(body) > 0;
                var origin=car.toGlobalVector(j ? E235Layout.point(body,0,2.801,-23.858) : e5 ? E235Layout.point(body,0,5.4085,-11.816)
                        : E235Layout.point(body,0,5.826,-17.35),partial);
                if (e5) origin=origin.add(E5Renderer.displayOffset(car, partial));
                int distance=j ? 120 : e5 ? 112 : 60, width=j ? 12 : e5 ? 17 : 13;
                if (origin.distanceToSqr(eye)>128*128) continue;
                var forward=car.applyRotation(new Vec3(0,0,-1),partial).normalize();
                var right=car.applyRotation(new Vec3(1,0,0),partial).normalize();
                var area=new AABB(origin,origin.add(forward.scale(distance))).inflate(width);
                if (!event.getFrustum().isVisible(area)) continue;
                int sky=mc.level.getBrightness(LightLayer.SKY,BlockPos.containing(origin));
                float strength=.11f+.95f*Mth.clamp((15-sky+darkness)/9f,0,1);
                if (clip==null) {
                    capture(mc);
                    clip=new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
                    shader.safeGetUniform("Unproject").set(new Matrix4f(clip).invert());
                    RenderSystem.setShader(()->shader);
                    RenderSystem.depthMask(false);
                    RenderSystem.disableDepthTest();
                    RenderSystem.enableBlend();
                    RenderSystem.blendFuncSeparate(GL11.GL_ONE,GL11.GL_ONE,GL11.GL_ZERO,GL11.GL_ONE);
                }
                var lamp=CABS.computeIfAbsent(car,k->new HeadlightProjection());
                shader.safeGetUniform("JProjector").set(j ? 1f : 0f);
                if (j) {
                    // The centre of the nose is not a lamp. Trace the two housings independently.
                    if (lamp.second==null) lamp.second = new HeadlightProjection();
                    double offset = 1.948*E235Layout.horizontalScale(body);
                    for (int side : new int[]{-1,1}) {
                        var at = origin.add(right.scale(offset*side));
                        var optical = side < 0 ? lamp : lamp.second;
                        optical.scan(mc.level,at,forward,right,distance);
                        var rel = at.subtract(eye);
                        shader.safeGetUniform("Beam").set((float)distance,(float)width,49f);
                        shader.safeGetUniform("Lamp").set((float)rel.x,(float)rel.y,(float)rel.z,strength);
                        shader.safeGetUniform("Right").set((float)right.x,(float)right.y,(float)right.z,(float)(offset*side));
                        shader.safeGetUniform("Forward").set((float)forward.x,(float)forward.y,(float)forward.z);
                        shader.safeGetUniform("Limits").set(optical.limits);
                        rectangle(clip,rel,forward,right,distance,width);
                    }
                    continue;
                }
                lamp.scan(mc.level,origin,forward,right,distance);
                shader.safeGetUniform("Beam").set((float)distance,(float)width,e5 ? 44f : 16f);
                var relative=origin.subtract(eye);
                shader.safeGetUniform("Lamp").set((float)relative.x,(float)relative.y,(float)relative.z,strength);
                shader.safeGetUniform("Right").set((float)right.x,(float)right.y,(float)right.z,
                    (float)((e5 ? .353 : 1.66)*E235Layout.horizontalScale(body)));
                shader.safeGetUniform("Forward").set((float)forward.x,(float)forward.y,(float)forward.z);
                shader.safeGetUniform("Limits").set(lamp.limits);
                rectangle(clip,relative,forward,right,distance,width);
            }
        } finally {
            if (clip!=null) {
                RenderSystem.defaultBlendFunc();
                RenderSystem.disableBlend();
                RenderSystem.enableDepthTest();
                RenderSystem.depthMask(true);
                RenderSystem.setShader(()->previous);
            }
        }
    }

    // Bound fragment work by the projected near and far ends of the beam.
    private static void rectangle(Matrix4f clip,Vec3 origin,Vec3 forward,Vec3 right,int distance,int width) {
        float l=1,b=1,r=-1,t=-1;
        var up=right.cross(forward);
        var c=new Vector4f();
        for (int i=0;i<8;i++) {
            boolean far=i>=4;
            Vec3 p=origin.add(forward.scale(far?distance:0)).add(right.scale(((i&1)==0?1:-1)*(far?width:3)))
                .add(up.scale((i&2)==0?3:far?-12:-7));
            clip.transform(c.set((float)p.x,(float)p.y,(float)p.z,1));
            if (c.w<=.001f) { l=b=-1; r=t=1; break; }
            l=Math.min(l,c.x/c.w); r=Math.max(r,c.x/c.w);
            b=Math.min(b,c.y/c.w); t=Math.max(t,c.y/c.w);
        }
        l=Math.max(-1,l); b=Math.max(-1,b); r=Math.min(1,r); t=Math.min(1,t);
        if (l>=r || b>=t) return;
        var builder=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION);
        builder.addVertex(l,b,0);
        builder.addVertex(r,b,0);
        builder.addVertex(r,t,0);
        builder.addVertex(l,t,0);
        BufferUploader.drawWithShader(builder.buildOrThrow());
    }
}
