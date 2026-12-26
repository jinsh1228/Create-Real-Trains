package net.createrealtrain.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.ArrayDeque;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;
import net.createrealtrain.E235Layout;
import net.createrealtrain.ImpactBurst;
import net.createrealtrain.Shinkansen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.MagmaCube;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;

@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT)
public final class ImpactFragments {
    // Keep even a burst of 35 large mobs for the full 15 seconds. This is an
    // upper bound, not a preallocated buffer. Most pieces quickly settle off camera.
    private static final int CAPACITY=16_384;
    private static final ArrayDeque<ImpactPiece> ACTIVE=new ArrayDeque<>();
    private static final Map<LivingEntity,Long> REPLACED=new WeakHashMap<>();
    private static final ResourceLocation SOLID=ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final int[] BLOOD={0xff600e0e,0xff8a1117,0xffab2021,0xff44090d,0xffc05746};
    private static final int[] BONE={0xffb7ad96,0xffd4ccb5,0xffeee2cc};
    private static final int[] DARK={0xff27282c,0xff4b4a52,0xff141317};
    private static final int[] ENDER={0xff480e62,0xff882094,0xffbd45e9,0xff2a0c3c,0xff891739};
    private static final int[] GREEN={0xff48ab32,0xff8fc34b,0xff358d27};
    private static final int[] LAVA={0xffff7a12,0xff8c3111,0xff542515};
    private static final int[] METAL={0xffe6e6e6,0xffa8a9ad,0xff808792};
    private static ClientLevel level;

    private ImpactFragments() {}

    @EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent public static void setup(FMLClientSetupEvent event) {
            ImpactBurst.client=ImpactFragments::receive;
        }
    }

    private static int[] palette(LivingEntity mob) {
        if (mob instanceof EnderDragon) return ENDER;
        if (mob instanceof WitherBoss) return DARK;
        if (mob instanceof AbstractSkeleton) return BONE;
        if (mob instanceof IronGolem || mob instanceof SnowGolem) return METAL;
        if (mob instanceof MagmaCube) return LAVA;
        if (mob instanceof Slime) return GREEN;
        return BLOOD;
    }

    private static void enter(ClientLevel next) {
        if (next==level) return;
        level=next;
        ACTIVE.clear();
        PieceBleed.clear();
        REPLACED.clear();
        CarSpatter.clear();
        ImpactPuddle.clear();
    }

    private static void receive(ImpactBurst burst) {
        var mc=Minecraft.getInstance();
        enter(mc.level);
        var particles=mc.options.particles().get();
        if (level==null || mc.player==null || particles==ParticleStatus.MINIMAL
                || !(level.getEntity(burst.entity()) instanceof LivingEntity mob) || mob.isInvisibleTo(mc.player)
                || mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(mob.position())>96*96) return;
        Random random=new Random(mob.getUUID().getLeastSignificantBits()^Float.floatToIntBits(burst.speed()));
        float force=Math.clamp(burst.speed()/110f,.2f,1.15f);
        Vec3 forward=new Vec3(burst.direction()).normalize();
        Vec3 side=new Vec3(-forward.z,0,forward.x).normalize();
        int delay=visualDelay(burst,mob,forward);
        float litres=BloodFlow.litres(mob.getBbWidth(),mob.getBbHeight());
        Vec3 contact=mob instanceof EnderDragon dragon && dragon.head.getY()<mob.getY()?dragon.head.position():mob.position();
        ImpactPuddle.hit(level,contact,forward,force,litres,mob.getUUID().getMostSignificantBits(),delay);
        TrackStains.hit(level,contact,forward,force,delay,mob.getUUID().getLeastSignificantBits());
        if (level.getEntity(burst.vehicle()) instanceof CarriageContraptionEntity vehicle)
            CarSpatter.hit(vehicle,mob,burst,force,delay);
        int[] colors=palette(mob);
        // Unsupported renderers keep their ordinary death animation and receive only the debris burst.
        try {
            var mesh=ImpactMesh.capture(mob,force,random);
            for (var part:mesh.chunks) {
                var offset=part.offset();
                Vec3 v=launch(random,forward,side,force,burst.offset()+offset.dot(side),false);
                add(delay,new ImpactPiece(part,mesh.skin(),colors[random.nextInt(colors.length)],mob.position().add(offset),
                    v,(float)part.radius(),false,random));
            }
            if (!mesh.chunks.isEmpty()) REPLACED.put(mob,level.getGameTime()+(mob instanceof EnderDragon?210:22));
        } catch (RuntimeException unsupported) {
            com.mojang.logging.LogUtils.getLogger().debug("No fragment mesh for {}",mob.getType(),unsupported);
        }
        int count=(int)((particles==ParticleStatus.DECREASED?17:44)*force)+8;
        if (colors==ENDER) count*=2;
        var box=mob.getBoundingBox();
        // Keep each mob's own debris, with a separate red spray and heavier drops at the strike.
        float volumeScale=(float)Math.cbrt(litres*.5f);
        int spray=(int)((particles==ParticleStatus.DECREASED?24:68)*force*volumeScale)+10;
        for (int i=0;i<spray;i++) {
            Vec3 source=box.getCenter().add((random.nextDouble()-.5)*Math.min(1,box.getXsize()),
                (random.nextDouble()-.45)*Math.min(2,box.getYsize()),(random.nextDouble()-.5)*Math.min(1,box.getZsize()));
            boolean pool=i%7==0;
            Vec3 v=launch(random,forward,side,force,burst.offset(),true);
            if (pool) v=v.scale(.085).add(0,-.12,0);
            else if (i%3==0) v=v.scale(.38).add(side.scale((random.nextDouble()-.5)*force));
            float r=pool ? .046f+random.nextFloat()*.042f : .012f+random.nextFloat()*.032f;
            r*=Math.clamp(.7f+.3f*volumeScale,.65f,1.5f);
            int color=BLOOD[random.nextInt(4)];
            add(delay,new ImpactPiece(null,null,color,source,v,r,true,random));
        }
        for (int i=0;i<count;i++) {
            boolean drop=(colors==BLOOD || colors==GREEN || colors==LAVA || colors==ENDER) && i%3!=0;
            Vec3 start=box.getCenter().add((random.nextDouble()-.5)*box.getXsize(),
                (random.nextDouble()-.5)*box.getYsize(),(random.nextDouble()-.5)*box.getZsize());
            float r=drop ? .012f+random.nextFloat()*.03f : .036f+random.nextFloat()*.072f;
            int tint=colors==BLOOD && i%13==0 && !drop ? BONE[0] : colors[random.nextInt(colors.length)];
            add(delay,new ImpactPiece(null,null,tint,start,launch(random,forward,side,force,burst.offset(),true),r,drop,random));
        }
    }

    private static Vec3 launch(Random random,Vec3 forward,Vec3 side,float force,double bias,boolean spray) {
        double spread=force*(spray?1.15:.80);
        double along=.12+random.nextDouble()*(spray?1.45:.86);
        double lateral=bias*.52+random.nextDouble()*1.44-.72;
        return forward.scale(along*spread).add(side.scale(lateral*spread))
            .add(0,.025+spread*(random.nextDouble()*.78-.08),0);
    }

    // Create interpolates the visible train behind its server position. Keep the mesh assembled
    // at the impact point during that small gap, without delaying damage, death or loot.
    private static int visualDelay(ImpactBurst burst,LivingEntity mob,Vec3 forward) {
        if (!(level.getEntity(burst.vehicle()) instanceof CarriageContraptionEntity car)
                || car.getContraption()==null || !car.validForRender || car.firstPositionUpdate) return 0;
        var body=car.getContraption();
        var center=car.toGlobalVector(E235Layout.center(body),1);
        double scale=E235Layout.horizontalScale(body), reach=17.24;
        int stock=Shinkansen.number(body);
        if (stock!=0) {
            // The cab is at the negative end of every contraption, including the last car.
            boolean cab=Shinkansen.cab(stock) && car.toLocalVector(center.add(forward),1).z<E235Layout.center(body).z;
            reach=Shinkansen.reach(stock,cab,Math.abs(burst.offset())*2.46,
                Math.max(0,(mob.getY()-center.y)/E235Layout.heightScale(body)));
        }
        double gap=mob.position().subtract(center).dot(forward)-reach*scale-mob.getBbWidth()*.5;
        return (int)Math.clamp(Math.round(gap*72/Math.max(20,burst.speed())),0L,10L);
    }

    private static void add(int delay,ImpactPiece piece) {
        piece.age=-delay;
        if (ACTIVE.size()>=CAPACITY) PieceBleed.forget(ACTIVE.removeFirst());
        ACTIVE.addLast(piece);
        if (piece.chunk!=null) PieceBleed.attach(piece);
    }

    public static boolean replaced(LivingEntity entity) {
        return !REPLACED.isEmpty() && entity.isDeadOrDying() && REPLACED.containsKey(entity);
    }

    @SubscribeEvent public static void hide(RenderLivingEvent.Pre<?,?> event) {
        if (replaced(event.getEntity())) event.setCanceled(true);
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        var mc=Minecraft.getInstance();
        enter(mc.level);
        if (level==null || mc.player==null || mc.isPaused() || !level.tickRateManager().runsNormally()) return;
        if (mc.options.particles().get()==ParticleStatus.MINIMAL) {
            ACTIVE.clear();
            PieceBleed.clear();
            REPLACED.clear();
            CarSpatter.clear();
            ImpactPuddle.clear();
            return;
        }
        CarSpatter.tick();
        ImpactPuddle.tick();
        if (!ACTIVE.isEmpty()) ACTIVE.removeIf(piece->piece.tick(mc));
        PieceBleed.tick(ACTIVE,CAPACITY,mc.options.particles().get()==ParticleStatus.DECREASED);
        if (!REPLACED.isEmpty()) REPLACED.entrySet().removeIf(e->e.getKey().isRemoved() || level.getGameTime()>e.getValue());
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if ((ACTIVE.isEmpty() && TrackStains.empty() && ImpactPuddle.empty())
                || event.getStage()!=RenderLevelStageEvent.Stage.AFTER_ENTITIES || IrisShaders.shadowPass()) return;
        var mc=Minecraft.getInstance();
        if (level==null || level!=mc.level) return;
        Vec3 camera=event.getCamera().getPosition();
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(true);
        PoseStack pose=event.getPoseStack();
        var buffers=mc.renderBuffers().bufferSource();
        if (!TrackStains.empty()) TrackStains.draw(level,camera,pose,buffers.getBuffer(RenderType.entityCutoutNoCull(SOLID)));
        if (!ImpactPuddle.empty()) ImpactPuddle.draw(level,camera,pose,buffers.getBuffer(RenderType.entityCutoutNoCull(SOLID)));
        // Draw skins in one pass, then all cut surfaces and small debris with one shared material.
        for (boolean solid:new boolean[]{false,true}) {
            for (var piece:ACTIVE) {
                if ((!solid && piece.chunk==null) || (solid && piece.age<=0)) continue;
                double d2=piece.pos.distanceToSqr(camera);
                if (d2>100*100 || piece.chunk==null && piece.radius*piece.radius*4_000_000<d2) continue;
                Vec3 relative=(piece.settled?piece.pos:piece.prev.lerp(piece.pos,partial)).subtract(camera);
                pose.pushPose();
                pose.translate(relative.x,relative.y,relative.z);
                pose.mulPose(piece.rotation(partial));
                float shrink=Math.min(1,(piece.lifetime-piece.age-partial)/6f);
                pose.scale(shrink,shrink,shrink);
                int light=LevelRenderer.getLightColor(level,BlockPos.containing(piece.pos));
                VertexConsumer out=buffers.getBuffer(RenderType.entityCutoutNoCull(solid?SOLID:piece.skin));
                if (piece.chunk==null) {
                    float r=piece.radius;
                    if (piece.surface!=null) {
                        ImpactResidue.spot(pose.last(),out,piece,light);
                    } else {
                        float length=piece.droplet ? (float)(1.3+Math.min(3.7,piece.velocity.length()*3)) : .82f;
                        pose.scale(r,r*length,r*1.22f);
                        box(pose.last(),out,piece.tint,light);
                    }
                } else for (var face:piece.chunk.faces()) {
                    if (face.cut()!=solid) continue;
                    for (var v:face.corners()) vertex(pose.last(),out,v.p(),v.u(),v.v(),face.normal(),solid?piece.tint:-1,light);
                    if (solid && ImpactResidue.red(piece.tint)) ImpactResidue.cut(pose.last(),out,face,light);
                }
                pose.popPose();
            }
        }
    }

    private static void box(PoseStack.Pose pose,VertexConsumer out,int color,int light) {
        for (var side:Direction.values()) {
            Vec3 n=Vec3.atLowerCornerOf(side.getNormal());
            Vec3 u=side.getAxis()==Direction.Axis.X ? new Vec3(0,0,1) : new Vec3(1,0,0);
            Vec3 v=n.cross(u);
            vertex(pose,out,n.subtract(u).subtract(v),0,0,n,color,light);
            vertex(pose,out,n.add(u).subtract(v),1,0,n,color,light);
            vertex(pose,out,n.add(u).add(v),1,1,n,color,light);
            vertex(pose,out,n.subtract(u).add(v),0,1,n,color,light);
        }
    }

    private static void vertex(PoseStack.Pose pose,VertexConsumer out,Vec3 point,float u,float v,Vec3 normal,int color,int light) {
        out.addVertex(pose,(float)point.x,(float)point.y,(float)point.z).setColor(color)
            .setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
            .setNormal(pose,(float)normal.x,(float)normal.y,(float)normal.z);
    }
}
