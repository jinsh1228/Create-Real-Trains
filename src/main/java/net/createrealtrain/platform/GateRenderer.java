package net.createrealtrain.platform;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.createrealtrain.client.E235Glazing;
import net.createrealtrain.diy.PassengerDoorBlock;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid="create_real_trains",value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
public final class GateRenderer implements BlockEntityRenderer<GateBank> {
    private static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath("create_real_trains","textures/block/platform_face.png");
    private static final int CASE=0xffecece5, FRAME=0xffc4cccb, TRIM=0xff8f9b9b, BLACK=0xff354244,
        LIME=0xff94c950, PANEL=0xffb7c4c3, GLASS=0x796ea9ad, BASE=0xff788384;

    public GateRenderer(BlockEntityRendererProvider.Context ctx) {}

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(PlatformDoors.BANK.get(),GateRenderer::new);
    }

    @Override public boolean shouldRenderOffScreen(GateBank bank) { return true; }
    @Override public int getViewDistance() { return 128; }
    @Override public AABB getRenderBoundingBox(GateBank bank) {
        var pos=bank.getBlockPos();
        return new AABB(pos.relative(bank.rear(),bank.firstColumn())).minmax(new AABB(pos.relative(bank.rear(),bank.lastColumn()))).expandTowards(0,2,0);
    }

    @Override public void render(GateBank bank,float partial,PoseStack pose,MultiBufferSource buffers,int light,int overlay) {
        pose.pushPose();
        pose.translate(.5,0,.5);
        pose.mulPose(Axis.YP.rotationDegrees(switch (bank.rear()) {
            case EAST -> 90; case NORTH -> 180; case WEST -> -90; default -> 0;
        }));
        pose.scale((float)bank.sizeScale(),(float)(bank.height()/2.25),1);
        var shell=new Draw(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE)),light);
        double time = bank.getLevel().getGameTime()+partial;
        double last=bank.firstColumn()-.498;
        if (bank.hasCrewGate()) {
            double centre = bank.crewCenter(), half = bank.crewHalf();
            cabinet(shell,last,centre-half);
            crewGate(shell,centre,half,bank.crewSwing()*bank.crewPosition(time));
            last = centre+half;
        }
        for (int i=0;i<4;i++) {
            double c=bank.offset(i), half=bank.half(i);
            cabinet(shell,last,c-half);
            double open=bank.position(i,time);
            leaves(shell,c,half,open,bank.isWide(i),false);
            int warning=bank.obstructed(i) ? 0xffff5533 : 0;
            if (c-half-last>.20) indicator(shell,c-half-.12,bank.wantsOpen(i),warning);
            indicator(shell,c+half+.12,bank.wantsOpen(i),warning);
            if (bank.snow(i)>0) {
                double h=.035*bank.snow(i);
                shell.box(-.26,.002,c-half,.26,h,c+half,0xffedf4ff);
                shell.box(-.22,h,c-half+.13,.22,h+.014,c+half-.23,0xfff9fbff);
            }
            last=c+half;
        }
        cabinet(shell,last,bank.lastColumn()+.498);
        var glass=new Draw(pose,buffers.getBuffer(E235Glazing.LAYER),light);
        for (int i=0;i<4;i++) leaves(glass,bank.offset(i),bank.half(i),bank.position(i,time),bank.isWide(i),true);
        pose.popPose();
    }

    /** A single 2 m opening using the same cabinet, leaf, glazing and indicator as a gate bank. */
    public static void drawModule(PoseStack pose,MultiBufferSource buffers,int light,float opening,boolean open,boolean lit) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(90));
        pose.scale(1,(float)(PassengerDoorBlock.GATE_HEIGHT/2.25),1);
        double half = PassengerDoorBlock.GATE_APERTURE/2;
        var shell = new Draw(pose,buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE)),light);
        cabinet(shell,-2,-half);
        cabinet(shell,half,2);
        leaves(shell,0,half,opening,false,false);
        indicator(shell,-half-.12,open);
        indicator(shell,half+.12,open);
        var glass = new Draw(pose,buffers.getBuffer(E235Glazing.LAYER),light);
        leaves(glass,0,half,opening,false,true);
        if (lit) {
            var lenses = new Draw(pose,buffers.getBuffer(RenderType.eyes(WHITE)),LightTexture.FULL_BRIGHT);
            for (int side : new int[]{-1,1}) upperLens(lenses,side*(half+.12),.163,0xffffbe50);
        }
        pose.popPose();
    }

    private static void crewGate(Draw draw, double centre, double half, double swing) {
        draw.box(-.127,0,centre-half-.04,.127,2.14,centre-half+.025,FRAME);
        draw.box(-.127,0,centre+half-.025,.127,2.14,centre+half+.04,FRAME);
        draw.pose().pushPose();
        draw.pose().translate(0,0,centre-half);
        if (swing != 0) draw.pose().mulPose(Axis.YP.rotationDegrees((float)swing));
        double end=2*half-.03;
        draw.box(-.065,.08,.03,.065,.28,end,CASE);
        draw.box(-.065,.405,.03,.065,.42,end,CASE);
        draw.box(-.065,.455,.03,.065,2.08,end,CASE);
        draw.box(-.085,2.08,.03,.085,2.145,end,TRIM);
        draw.box(-.065,.28,.03,.065,.405,end,LIME);
        draw.box(-.065,.42,.03,.065,.455,end,TRIM);
        for (double y : new double[]{.30,1.69}) draw.box(-.092,y,-.05,.092,y+.22,.055,TRIM);
        for (int s : new int[]{-1,1}) {
            draw.box(s*.068,1.04,end-.23,s*.084,1.49,end-.055,TRIM);
            draw.box(s*.084,1.19,end-.17,s*.137,1.26,end-.10,BLACK);
            draw.box(s*.137,1.18,end-.42,s*.172,1.27,end-.10,FRAME);
            draw.box(s*.068,1.66,.16,s*.083,1.89,end-.16,BLACK);
            for (int k=0;k<3;k++) draw.box(s*.085,1.72,.25+k*.17,s*.094,1.83,.34+k*.17,CASE);
        }
        draw.pose().popPose();
    }

    private static void cabinet(Draw d,double from,double to) {
        if (to-from<.04) return;
        int panels=Math.max(1,(int)Math.ceil((to-from)/2.65));
        for (int i=0;i<panels;i++) {
            double z0=from+(to-from)*i/panels+.008, z1=from+(to-from)*(i+1)/panels-.008;
            d.box(-.130,0,z0,.130,.13,z1,BASE);
            // Split the painted face at the stripes. Overlay cuboids competed for depth at oblique views.
            d.box(-.122,.13,z0,.122,.28,z1,CASE);
            d.box(-.122,.28,z0,.122,.405,z1,LIME);
            d.box(-.122,.405,z0,.122,.42,z1,CASE);
            d.box(-.122,.42,z0,.122,.455,z1,TRIM);
            d.box(-.122,.455,z0,.122,2.15,z1,CASE);
            d.box(-.133,2.15,z0,.133,2.22,z1,FRAME);
            d.box(-.114,2.22,z0,.114,2.25,z1,CASE);
            if (z1-z0<.24) continue;
            for (int side:new int[]{-1,1}) {
                double x=side*.124, end=side*.132;
                d.box(x,.52,z0+.12,end,.56,z0+.22,TRIM);
                d.box(x,1.78,z0+.12,end,1.83,z0+.22,TRIM);
                double middle=(z0+z1)/2;
                if (z1-z0>1.2) {
                    d.box(x,.69,middle-.23,end,.81,middle+.23,FRAME);
                    d.box(x,1.84,middle-.11,end,1.89,middle+.11,TRIM);
                }
            }
        }
    }

    private static void indicator(Draw d,double u,boolean open) {
        indicator(d,u,open,0);
    }

    private static void indicator(Draw d,double u,boolean open,int warning) {
        upperLens(d,u,.154,warning!=0 ? warning : open ? 0xffe9b83f : 0xffa5dc67);
        for (int sign:new int[]{-1,1}) {
            d.box(sign*.132,1.56,u-.07,sign*.142,1.99,u+.07,BLACK);
            d.box(sign*.144,1.61,u-.036,sign*.149,1.69,u+.036,0xffde6551);
            d.box(sign*.128,1.10,u-.09,sign*.144,1.23,u+.09,0xffefd56c);
        }
    }

    private static void upperLens(Draw d,double u,double depth,int colour) {
        for (int side : new int[]{-1,1}) d.box(side*(depth-.005),1.77,u-.046,side*depth,1.93,u+.046,colour);
    }

    private static void leaves(Draw d,double c,double half,double open,boolean wide,boolean glass) {
        // Each leaf runs behind the stationary cabinet. Clip its concealed end to the pocket opening.
        double rim=.078, low=.43, high=2.13;
        for (int side:new int[]{-1,1}) {
            int count=wide?2:1;
            double width=half/count;
            for (int n=0;n<count;n++) {
                double lower=(n*width)+(half-n*width)*open;
                // Both telescoping stages used to draw over the same glass and contact rail.
                // Draw only the exposed length; the hidden part is inside the next stage.
                double upper=n+1==count ? half : (n+1)*width+(half-(n+1)*width)*open;
                if (upper-lower < .002) continue;
                double depth=count==2?n*.035:0;
                double edge=Math.min(rim,(upper-lower)*.5);
                if (glass) {
                    strip(d,c,side,half,lower+edge,upper-edge,low+.13,high-.15,depth,0,GLASS);
                    continue;
                }
                strip(d,c,side,half,lower,upper,.085,.21,depth,.060,CASE);
                strip(d,c,side,half,lower,upper,.21,.32,depth,.060,LIME);
                strip(d,c,side,half,lower,upper,.32,.415,depth,.060,CASE);
                strip(d,c,side,half,lower,upper,.415,low+.13,depth,.060,FRAME);
                strip(d,c,side,half,lower,upper,high-.15,high,depth,.063,FRAME);
                strip(d,c,side,half,lower,lower+edge,low+.13,high-.15,depth,.061,FRAME);
                strip(d,c,side,half,upper-edge,upper,low+.13,high-.15,depth,.061,FRAME);
                if (n==0) strip(d,c,side,half,lower,Math.min(upper,lower+.026),.08,high,depth,.070,BLACK);
                // Yellow warning panel under its cap, visible from both sides.
                strip(d,c,side,half,lower+.14,Math.min(upper,lower+.37),1.83,1.92,depth,.036,0xffd5ba44);
            }
        }
    }

    private static void strip(Draw d,double c,int side,double limit,double a,double b,double y0,double y1,double depth,double r,int color) {
        a=Math.min(a,limit); b=Math.min(b,limit);
        if (b-a<.002) return;
        if (color == GLASS) {
            // entityTranslucent already renders both sides. Only submit the pane once.
            float x=(float)depth,l=(float)(c+side*a),h=(float)(c+side*b),y=(float)y0,t=(float)y1;
            d.quad(x,y,l,x,y,h,x,t,h,x,t,l,-side,0,0,color);
        } else d.box(depth-r,y0,c+side*a,depth+r,y1,c+side*b,color);
    }

    private record Draw(PoseStack pose, VertexConsumer vertices, int light) {
        void box(double x0,double y0,double z0,double x1,double y1,double z1,int color) {
            float a=(float)Math.min(x0,x1), b=(float)Math.max(x0,x1), l=(float)Math.min(z0,z1), r=(float)Math.max(z0,z1);
            float y=(float)y0,t=(float)y1;
            quad(a,y,l,a,y,r,a,t,r,a,t,l,-1,0,0,color);
            quad(b,y,r,b,y,l,b,t,l,b,t,r,1,0,0,color);
            quad(b,y,l,a,y,l,a,t,l,b,t,l,0,0,-1,color);
            quad(a,y,r,b,y,r,b,t,r,a,t,r,0,0,1,color);
            quad(a,t,r,b,t,r,b,t,l,a,t,l,0,1,0,color);
            quad(a,y,l,b,y,l,b,y,r,a,y,r,0,-1,0,color);
        }
        void quad(float x0,float y0,float z0,float x1,float y1,float z1,float x2,float y2,float z2,
                  float x3,float y3,float z3,float nx,float ny,float nz,int color) {
            v(x0,y0,z0,0,1,nx,ny,nz,color); v(x1,y1,z1,1,1,nx,ny,nz,color);
            v(x2,y2,z2,1,0,nx,ny,nz,color); v(x3,y3,z3,0,0,nx,ny,nz,color);
        }
        void v(float x,float y,float z,float u,float v,float nx,float ny,float nz,int c) {
            if (c == GLASS) {
                u = E235Glazing.WHITE_U;
                v = E235Glazing.WHITE_V;
            }
            vertices.addVertex(pose.last(),x,y,z).setColor(c).setUv(u,v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light).setNormal(pose.last(),nx,ny,nz);
        }
    }
}


