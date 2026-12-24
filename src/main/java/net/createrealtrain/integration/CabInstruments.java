package net.createrealtrain.integration;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.awt.*;
import java.awt.font.FontRenderContext;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Locale;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.E235Variant;
import net.createtraincontrol.train.MasconNotch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import static net.createrealtrain.integration.CabReading.*;

/** Draw in the sloped plane of the KuHa's instrument recesses. Never touches GUI coordinates. */
public final class CabInstruments {
    private static final int DARK=0xff0d131d, INK=0xff111e2b, LCD=0xff132538, FACE=0xffc2d7c7,
        WHITE=0xffedf3ec, MUTED=0xff9caeb7, BLUE=0xff64b8fd, GREEN=0xff8de66f, AMBER=0xffffce45,
        RED=0xffd92c24, NEEDLE=0xffdf2044, PANEL=0xff222c31, GAUGE=0xff10191a;
    private static final int W=1456,H=256;
    private static final LinkedHashMap<Integer,CabInstruments> SCREENS=new LinkedHashMap<>(4,.75f,true);
    private static BufferedImage scratch;
    private final TrainVision.Panel page;
    private OnboardSystems.State last;
    private Graphics2D g;

    private CabInstruments(int id) { page=TrainVision.Panel.create("cab_"+id,W,H); }

    static void clear() {
        var manager=Minecraft.getInstance().getTextureManager();
        SCREENS.values().forEach(cab->manager.release(cab.page.id()));
        SCREENS.clear();
        GLYPHS.clear();
        scratch=null;
    }

    public static float angle(CarriageContraptionEntity entity) {
        var view=OnboardClient.car(entity);
        var c=view==null || view.state==null ? null : view.state.cab();
        if (c==null) return 0;
        // Pull towards the seat for power. Push away through B8 to the EB detent.
        return c.notch()>0 ? c.notch()*5.6f : c.notch()==MasconNotch.EMERGENCY ? -43 : c.notch()*4.35f;
    }

    public static void draw(CarriageContraptionEntity entity,Vec3 eye,PoseStack pose,MultiBufferSource buffers) {
        // Cull all moving pixels when seen from the front or from another car.
        if (eye.z< -16.70 || eye.distanceToSqr(-.75,3.9,-16.5)>144) return;
        var view=OnboardClient.car(entity);
        if (view==null || view.state==null || view.state.cab()==null || entity.getCarriage()==null || entity.getCarriage().train==null
                || view.state.info().supply()==E235Auxiliary.Supply.DARK) return;
        // Draw the anti-aliased artwork once per telemetry update and re-use it
        // for every frame. Only the three physical glass planes move in 3D.
        int id=entity.getId();
        var panel=SCREENS.get(id);
        if (panel==null) {
            panel=SCREENS.size()<3 ? new CabInstruments(SCREENS.size()) : SCREENS.pollFirstEntry().getValue();
            panel.last=null;
            SCREENS.put(id,panel);
        }
        if (panel.last!=view.state) {
            int seconds=(int)(Math.floorMod(entity.level().getDayTime()+6000,24000)*3.6);
            var train=entity.getCarriage().train;
            panel.repaint(view.state,seconds,train.carriages.size(),train.name.getString());
        }
        pose.pushPose();
        pose.translate(-2.23,4.187,-16.731);
        pose.mulPose(Axis.XP.rotationDegrees(-38.65981f));
        pose.scale(.003f,-.003f,.003f);
        panel.wing(pose,buffers,187.5f,6,2.4f,-5,10,365);
        panel.section(pose,buffers,378,8,1122,245);
        panel.wing(pose,buffers,1289.5f,-11,-2.1f,2,1139,1440);
        pose.popPose();
    }

    private void repaint(OnboardSystems.State s,int seconds,int cars,String trainName) {
        if (scratch==null) scratch=new BufferedImage(W*2,H*2,BufferedImage.TYPE_INT_ARGB);
        g=TrainVision.graphics(scratch);
        try {
            box(0,0,W,H,0xff101416);
            meters(s);
            clock(seconds,s.cab().has(LOCKED));
            if (s.cab().has(net.createrealtrain.CabProtection.SENDING)) {
                disk(422,216,29,0xffffa335);
                disk(422,216,23,0xff930e18);
                label("緊 急",422,216,40,1.55f,WHITE);
            }
            interos(s,seconds,cars,trainName);
            radio(s);
            equipment(s);
            glaze(10,11,355,230);
            glaze(482,13,344,227);
            glaze(1139,13,301,226);
        } finally {
            g.dispose();
            g=null;
        }
        TrainVision.upload(scratch,page.texture());
        last=s;
    }

    private void glaze(int x,int y,int width,int height) {
        g.setPaint(new GradientPaint(x,y,new Color(8,14,22,130),x,y+23,new Color(5,10,15,0)));
        g.fillRect(x,y,width,23);
        g.setPaint(new GradientPaint(x,y,new Color(200,225,248,25),x+width*.46f,y+height*.19f,new Color(162,180,195,0)));
        g.fillRect(x,y,width,height);
        g.setPaint(new GradientPaint(x,y+height-14,new Color(4,9,14,0),x,y+height,new Color(4,9,14,62)));
        g.fillRect(x,y+height-14,width,14);
    }

    private void section(PoseStack pose,MultiBufferSource out,float l,float t,float r,float b) {
        TrainVision.quad(pose,out,page,l,b,r,t,l/W,t/H,r/W,b/H,0);
    }

    // Same pivot, recess and compound angle as generate_car.cab_bezel.
    private void wing(PoseStack pose,MultiBufferSource out,float center,float yaw,float roll,float lift,float l,float r) {
        pose.pushPose();
        pose.translate(center,126,lift);
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.scale(.875f,.875f,1);
        pose.translate(-center,-126,0);
        section(pose,out,l,11,r,241);
        pose.popPose();
    }

    private void meters(OnboardSystems.State state) {
        var c=state.cab();
        boolean rapid=(state.info().finish()&E235Variant.RAPID)!=0;
        float speed=state.speed()*3.6f;
        box(10,11,365,241,PANEL);
        // The game models the auxiliary bus as a supply state, not a voltmeter.
        dial(53,48,31,0,150,state.info().supply()==E235Auxiliary.Supply.NORMAL?100:90,"V",3,0);
        dial(132,48,31,0,2,c.voltage()*.001f,"kV",4,0);
        annunciators(c,rapid);
        box(15,92,46,108,c.notch()==-9?RED:0xff312729);
        label("非常",30,100,29,1.15f,c.notch()==-9?WHITE:MUTED);
        int steps=Math.clamp(-c.notch(),0,8);
        for (int i=1;i<=8;i++) {
            int y=226-(i-1)*14;
            box(18,y-5,39,y+4,i<=steps?0xffffda25:0xff111d1d);
            if (i==steps) {
                disk(29,y,8,0xffffda25);
                label(Integer.toString(i),29,y,15,1.42f,INK);
            }
        }
        dial(114,171,61,0,1000,c.mr(),"kPa",10,2);
        pointer(114,171,61,c.bc()/1000f,GAUGE);
        label("BC",104,220,20,1.18f,INK);
        label("MR",126,220,20,1.18f,NEEDLE);
        dial(273,161,71,0,140,speed,"km/h",7,1);
        // ATC's triangle is independent from both the speed needle and the ATO setpoint.
        if (!rapid && c.pattern()>=0 && c.pattern()<=140 && c.has(GUARD)) {
            double limit=radians(c.pattern()/140f);
            float dx=(float)Math.cos(limit),dy=(float)Math.sin(limit);
            float x=273+dx*81,y=161+dy*81;
            quad(x-5*dy,y+5*dx,x+5*dy,y-5*dx,x-dx*9,y-dy*9,x-dx*9,y-dy*9,0xffb9ff6e);
        }
        label(Integer.toString(Math.round(speed)),269,207,48,2.73f,0xff0c1214);
        box(207,226,233,239,0xff172120);
        label("入換",220,232,21,.88f,MUTED);
        label("×",261,231,17,1.87f,0xff101b1b);
    }

    private void annunciators(CabReading c,boolean rapid) {
        final int lit=0xffb8e972,amber=0xffffc476,off=0xff20282d;
        box(173,14,363,79,0xff30393f);
        for (int i=0;i<12;i++) {
            float x=175+i*15.6f;
            String title=switch(i) {
                case 0 -> "三相"; case 1 -> "非常短絡"; case 2 -> "抑速ブレーキ"; case 3 -> "直通予備";
                case 4 -> "定速"; case 5 -> "駐車ブレーキ"; case 6 -> "インチング制御中";
                case 7 -> rapid?"ＡＴＳＰ":"デジタルＡＴＣ"; case 8 -> "ＡＴＣ"; case 9 -> "切";
                case 10 -> "パタン低減"; default -> "非常運転";
            };
            boolean on=i==7 && c.has(GUARD) || i==9 && c.has(CUT);
            if (i==5) box(x-1,15,x+15,50,MUTED);
            box(x,16,x+14,49,on?amber:off);
            vertical(title,x+7,17,31,.86f,on?INK:MUTED);
        }
        for (int i=0;i<10;i++) {
            String text=switch(i) {
                case 0 -> "有効"; case 1 -> "パターン"; case 2 -> "ブレーキ"; case 3 -> "切"; case 4 -> "故障";
                case 5 -> "定位置"; case 6 -> "全閉"; case 7 -> "全閉"; case 8 -> "連携"; default -> "分離";
            };
            boolean on=switch(i) {
                case 0 -> c.has(TASC); case 3 -> !c.has(TASC); case 5 -> c.has(BERTH);
                case 6 -> c.open()==0; case 7 -> c.has(GATES_CLOSED); case 8 -> c.has(LINK);
                default -> false;
            };
            float x=175+25*(i%5),y=i<5?51:65;
            box(x,y,x+24,y+13,on?(i==3?amber:lit):off);
            String top=i<5?"TASC":i==5?"":i==6?"車両ドア":"ホームドア";
            label(top,x+12,y+3.7f,23,.65f,on?INK:MUTED);
            label(text,x+12,y+(i==5?6.5f:10),23,.68f,on?INK:MUTED);
        }
        for (int i=0;i<5;i++) {
            float x=301+i*12.3f;
            boolean on=switch(i) {
                case 0 -> c.has(BRAKING); case 1 -> c.notch()==MasconNotch.EMERGENCY;
                case 3 -> c.has(GUARD); case 4 -> c.has(CUT); default -> false;
            };
            box(x,51,x+11,78,on?(i==1?RED:amber):off);
            String type=rapid?"ＡＴＳ":"ＡＴＣ";
            vertical(switch(i) {
                case 0 -> type+"常用"; case 1 -> type+"非常"; case 2 -> "後退防止";
                case 3 -> type+"電源"; default -> type+"開放";
            },x+5.5f,52,25,.73f,on?INK:MUTED);
        }
    }

    private void vertical(String text,float x,float y,float height,float size,int color) {
        int n=Math.min(8,text.codePointCount(0,text.length()));
        if (n==0) return;
        float step=Math.min(height/n,10*size);
        for (int i=0,at=0;i<n;i++) {
            int cp=text.codePointAt(at);
            label(Character.toString(cp),x,y+(i+.5f)*step,step,step*.107f,color);
            at+=Character.charCount(cp);
        }
    }

    private void dial(float x,float y,float r,float min,float max,float value,String unit,int divisions,int mode) {
        Shape clip=g.getClip();
        if (mode==1) {
            g.setColor(new Color(0xff14201e,true));
            g.setStroke(new BasicStroke(5));
            g.draw(new Arc2D.Float(x-r-4,y-r-4,2*r+8,2*r+8,-40,260,Arc2D.OPEN));
            g.clip(new Rectangle2D.Float(x-r-2,y-r-2,2*r+4,r*1.852f));
        }
        disk(x,y,r+2,0xff141f21);
        disk(x,y,r,FACE);
        if (mode==1) {
            g.setColor(new Color(0x1c607f6c,true));
            g.setStroke(new BasicStroke(1.4f));
            g.draw(new Arc2D.Float(x-31,y-31,62,62,-40,260,Arc2D.OPEN));
            for (int i=0;i<=7;i++) radial(x,y,radians(i/7f),31,44,1.35f,0x1c607f6c);
        }
        boolean small=mode==0;
        int ticks=mode==1?20:5;
        for (int i=0;i<=divisions*ticks;i++) {
            float fraction=i/(float)(ticks*divisions);
            double a=radians(fraction);
            boolean major=i%ticks==0;
            boolean high=mode==2 && fraction>=.78f && fraction<=.88f;
            boolean mid=mode==1 && i%5==0;
            if (high) radial(x,y,a,r*.92f,r,6,RED);
            radial(x,y,a,r*(major?.86f:mid?.9f:.949f),r*.995f,major?1.42f:mid?.88f:.57f,INK);
            if (major && (mode!=2 || i%(2*ticks)==0) && (!small || divisions!=4 || i%(2*ticks)==0)) {
                int mark=Math.round(min+(max-min)*fraction);
                float radius=small?.63f:.706f;
                label(Integer.toString(mark),x+(float)Math.cos(a)*r*radius,
                    y+(float)Math.sin(a)*r*radius,small?15:30,small?.84f:1.30f,INK);
            }
        }
        label(unit,x+(mode==1?35:0),y+r*(small?.74f:mode==1?.665f:.32f),r*.39f,small?1.02f:1.16f,INK);
        pointer(x,y,r,(value-min)/(max-min),mode==2?NEEDLE:GAUGE);
        g.setClip(clip);
    }
    private static double radians(float fraction) {
        return Math.toRadians(139+262*Math.clamp(fraction,0,1));
    }
    private void pointer(float x,float y,float r,float value,int color) {
        double a=radians(value);
        float dx=(float)Math.cos(a),dy=(float)Math.sin(a),w=r<40?1:2.15f;
        radial(x,y,a,-r*.13f,r*.81f,2*w,color);
        float px=x+dx*r*.8f,py=y+dy*r*.8f;
        quad(px-w*dy,py+w*dx,px+w*dy,py-w*dx,x+dx*r*.941f,y+dy*r*.941f,
            x+dx*r*.941f,y+dy*r*.941f,color);
        disk(x,y,r*.075f,color);
        disk(x,y,r*.022f,MUTED);
    }

    private void clock(int seconds,boolean locked) {
        g.setPaint(new GradientPaint(380,80,new Color(0x2c2726),468,80,new Color(0x494546)));
        g.fillRect(378,8,92,240);
        disk(422,35,28,locked?0xfffb9220:0xff171818);
        disk(422,43,26,0xff101014);
        if (locked) {
            g.setPaint(new RadialGradientPaint(422,48,25,new float[]{0,.6f,1},
                new Color[]{Color.WHITE,new Color(0xffffaa18,true),new Color(0x00ff8500,true)}));
            g.fillOval(397,23,50,50);
        }
        disk(422,48,15,locked?AMBER:0xff252424);
        disk(422,48,12,locked?0xffffffec:0xff403d39);
        if (!locked) {
            disk(418,45,4,0xff514e48);
            disk(417,44,1.5f,0xffbdbdb3);
        }
        box(388,91,393,180,0xff151619);
        radial(390,92,-.56,0,31,5,0xff151619);
        box(407,77,437,95,0xff948444);
        disk(422,88,9,0xffe4c16a);
        disk(422,127,39,0xff816a26);
        g.setPaint(new GradientPaint(397,99,new Color(0x96702c),448,152,new Color(0xffef99),true));
        g.fillOval(385,90,74,74);
        disk(422,127,32,0xffddd9c7);
        for (int i=0;i<12;i++) {
            double angle=i*Math.PI/6;
            radial(422,127,angle,28,31,i%3==0?2:1,INK);
            label(Integer.toString((i+2)%12+1),422+23*(float)Math.cos(angle),127+23*(float)Math.sin(angle),12,.88f,INK);
        }
        radial(422,127,seconds*Math.PI/21600-Math.PI/2,-3,16,3,INK);
        radial(422,127,seconds*Math.PI/1800-Math.PI/2,-4,25,2,INK);
        radial(422,127,seconds*Math.PI/30-Math.PI/2,-7,30,1,NEEDLE);
        box(386,185,458,246,0xff101215);
        disk(422,216,28,0xff5e0b0d);
        g.setPaint(new RadialGradientPaint(413,204,35,new float[]{0,1},
            new Color[]{new Color(0xcb2431),new Color(0x7e0611)}));
        g.fillOval(397,189,50,50);
        label("緊 急",422,215,41,1.64f,WHITE);
    }

    private void interos(OnboardSystems.State s,int seconds,int cars,String trainName) {
        var c=s.cab();
        var info=s.info();
        final int grey=0xff39464f,mid=0xff46525c,well=0xff101419,menu=0xff354c60;
        box(482,13,826,240,well);
        box(483,43,825,153,grey);
        box(484,66,824,136,mid);
        box(483,184,825,208,grey);
        label(c.has(ACTIVE)?"運転台":"後部",514,27,57,1.20f,GREEN);
        label(two(seconds/3600)+"時"+two(seconds/60%60)+"分"+two(seconds%60)+"秒",594,22,98,1.19f,WHITE);
        label(Math.round(s.speed()*3.6f)+" km/h",594,35,72,1.18f,WHITE);
        label(c.remaining()<0?"―":c.remaining()+" m",687,28,80,1.39f,WHITE);
        label(c.has(ATO)?"ATO":c.has(ACTIVE)?"手動":"待機",789,28,56,1.43f,c.has(ATO)?GREEN:MUTED);
        label("運転伝達情報",533,54,89,1.32f,GREEN);
        label(trainName,648,54,126,1.42f,GREEN);
        label(info.line(),768,54,102,1.37f,0xff7fd6de);

        // The scale follows the remaining distance. Never substitute a stock route
        // or a fictitious time for a station without a navigation prediction.
        box(484,66,538,136,well);
        for (int i=0;i<10;i++) {
            int y=127-i*6;
            box(508,y-5,519,y,c.remaining()>=100*(i+1)?0xff5346db:0xff23223c);
        }
        label("1000",495,72,20,.88f,AMBER);
        label("500",495,100,20,.88f,AMBER);
        label("0",495,130,20,.88f,AMBER);
        if (c.remaining()>=0) {
            float y=127-Math.min(1000,c.remaining())*.058f;
            box(506,y-1,521,y+1,WHITE);
        }
        String name=s.route().next().ja();
        if (name.isBlank()) name=s.route().current().ja();
        var stops=info.stops();
        int n=Math.min(stops.size(),6);
        if (n==0) label(name.isBlank()?"―":name,652,88,188,1.9f,WHITE);
        for (int i=0;i<n;i++) {
            var stop=stops.get(i);
            float x=581+i*39;
            vertical(stop.name().ja(),x,71,31,1.2f,WHITE);
            if (stop.eta()>=0) label(stop.eta()+"分",x,126,37,1.15f,WHITE);
        }
        box(550,111,805,112,MUTED);
        float x=551+Math.clamp(1000-c.remaining(),0,1000)*.075f;
        if (c.remaining()>=0) {
            box(x,108,x+5,115,GREEN);
            quad(x+5,115,x+10,111.5f,x+5,108,x+5,108,GREEN);
        }
        label(name,610,145,129,1.27f,WHITE);
        label(s.route().terminal().ja(),751,145,128,1.27f,WHITE);

        label("ドア",515,161,46,1.29f,WHITE);
        int count=Math.clamp(cars,1,32);
        float pitch=252f/count;
        for (int i=0;i<count;i++) {
            // The right end of the diagram is the operating cab.
            int index=info.backwards()?i:count-i-1;
            int number=count-index;
            float l=550+i*pitch,r=l+pitch-1,center=(l+r)*.5f;
            boolean open=(c.open()&(1<<index))!=0;
            int drive=c.driveAt(index);
            int fill=drive>0?0xff7dd5ff:drive<0?0xfff5ea47:well;
            box(l,155,r,166,open?RED:0xff515b61);
            if (!open) box(l+1,156,r-1,165,well);
            label(open?"開":"閉",center,161,pitch-2,1.1f,open?WHITE:MUTED);
            box(l,170,r,180,0xff747d85);
            box(l+.6f,170.6f,r-.6f,179.4f,fill);
            label(Integer.toString(number),center,175,pitch-2,1.13f,drive==0?WHITE:INK);
            disk(l+pitch*.24f,181.2f,1.1f,WHITE);
            disk(l+pitch*.74f,181.2f,1.1f,WHITE);
        }
        quad(806,179,815,175,806,171,806,171,WHITE);
        label(MasconNotch.label(c.notch()),510,196,44,1.72f,c.notch()<0?AMBER:GREEN);
        label(c.has(LOCKED)?"戸閉":c.open()!=0?"戸開":c.has(LINK)&&!c.has(GATES_CLOSED)?"ホームドア待":"施錠待ち",
            580,196,78,1.42f,c.has(LOCKED)?GREEN:AMBER);
        String msg=c.has(DERAILED)?"脱線":c.has(net.createrealtrain.CabProtection.SENDING)?"防護発報":
            c.has(net.createrealtrain.CabProtection.RECEIVING)?"防護受信":c.notch()==-9?"非常":c.has(BRAKING)?
            ((info.finish()&E235Variant.RAPID)==0?"ATC制動":"ATS制動"):
            c.has(STOP)?"停止信号":info.supply()==E235Auxiliary.Supply.RESERVE?"予備電源":"正常";
        label(msg,663,196,82,1.34f,msg.equals("正常")?WHITE:AMBER);
        box(712,186,779,206,menu);
        box(781,186,823,206,menu);
        label("列車識別",745,196,64,1.16f,WHITE);
        label("設定",802,196,41,1.16f,WHITE);
        for (int i=0;i<4;i++) {
            int left=484+i*47;
            box(left,210,left+45,238,0xff708799);
            box(left+1,211,left+44,237,menu);
            label(switch(i) { case 0 -> "運転士"; case 1 -> "運転情報"; case 2 -> "応急"; default -> "異常扱い"; },
                left+22,219,43,1.1f,WHITE);
            label(switch(i) { case 0 -> "メニュー"; case 1 -> "画面"; case 2 -> "マニュアル"; default -> ""; },
                left+22,230,43,1.1f,WHITE);
        }
        for (int y=211;y<235;y+=9) box(674,y,777,y+7,PANEL);
        box(780,210,799,238,menu);
        box(802,210,822,238,menu);
        label("◀",789,224,16,1.18f,WHITE);
        label("☀",812,224,16,1.18f,WHITE);
    }
    private static String two(int n) { return n<10?"0"+n:Integer.toString(n); }

    private void radio(OnboardSystems.State s) {
        box(951,12,1119,242,0xff191e22);
        box(970,19,1099,234,0xff0e1013);
        box(992,136,1077,156,0xffd7dad8);
        label("TC-1",1034,146,67,1.35f,INK);
        disk(1034,204,15,0xff42474a);
        disk(1034,204,12,0xff181b1d);
        radial(1034,204,-1.29,4,11,2,WHITE);
        box(852,19,934,91,0xff812e2b);
        disk(893,55,31,INK);
        disk(893,55,19,0xff353d43);
        radial(893,55,-.95,3,19,3,WHITE);
        disk(864,109,6,s.cab().has(LOCKED)?GREEN:AMBER);
        label("戸閉",905,109,39,1.3f,WHITE);
        for (int r=0;r<5;r++) for (int i=0;i<5;i++)
            disk(866+13*i,144+r*14,3,INK);
    }

    private void equipment(OnboardSystems.State s) {
        box(1139,13,1440,239,DARK);
        box(1143,17,1436,47,LCD);
        label("INTEROS",1210,32,118,1.9f,BLUE);
        label("車両状態",1366,32,103,1.75f,WHITE);
        var c=s.cab();
        column(1180,"MR",c.mr(),1000,"kPa");
        column(1252,"BC",c.bc(),500,"kPa");
        column(1324,"架線",c.voltage(),2000,"V");
        column(1396,"電流",c.amps(),4000,"A");
    }
    private void column(float x,String title,int value,int max,String unit) {
        label(title,x,68,62,1.55f,WHITE);
        box(x-11,87,x+11,185,LCD);
        float height=Math.min(98,98f*Math.abs(value)/max);
        if (height>0) box(x-10,185-height,x+10,185,value<0?GREEN:AMBER);
        label(value+unit,x,210,67,1.48f,WHITE);
    }

    // Match CTCS MasconHud's system-font order. Layout at a fixed em size
    // and scale the cached contours, including for customised station names.
    private static final Font LATIN=face("Segoe UI","Helvetica Neue","Noto Sans","DejaVu Sans");
    private static final Font JAPANESE=face("Yu Gothic UI","Hiragino Sans","Noto Sans CJK JP","Meiryo");
    private static final Font FALLBACK=new Font(Font.SANS_SERIF,Font.BOLD,64);
    private static final FontRenderContext LAYOUT=new FontRenderContext(null,true,true);
    private static final LinkedHashMap<String,Shape> GLYPHS=new LinkedHashMap<>(256,.75f,true);

    private static Font face(String... names) {
        for (String name:names) {
            var font=new Font(name,Font.BOLD,64);
            if (font.getFamily(Locale.ROOT).equalsIgnoreCase(name)) return font;
        }
        return new Font(Font.SANS_SERIF,Font.BOLD,64);
    }

    private static Shape glyph(String value) {
        var font=LATIN.canDisplayUpTo(value)<0 ? LATIN : JAPANESE.canDisplayUpTo(value)<0 ? JAPANESE : FALLBACK;
        return font.createGlyphVector(LAYOUT,value).getOutline();
    }

    private void label(String str,float x,float y,float width,float size,int colour) {
        if (str.isBlank()) return;
        if (GLYPHS.size()>1024) GLYPHS.pollFirstEntry();
        Shape path=GLYPHS.computeIfAbsent(str,CabInstruments::glyph);
        var bounds=path.getBounds2D();
        double scale=Math.min(size*.165,width/Math.max(1,bounds.getWidth()));
        var old=g.getTransform();
        g.translate(x,y);
        g.scale(scale,scale);
        if (size>=2.6f) g.shear(-.13,0);
        g.translate(-bounds.getCenterX(),-bounds.getCenterY());
        g.setColor(new Color(colour,true));
        g.fill(path);
        g.setTransform(old);
    }
    private void box(float a,float b,float c,float d,int argb) {
        g.setColor(new Color(argb,true));
        g.fill(new Rectangle2D.Float(a,b,c-a,d-b));
    }
    private void disk(float x,float y,float r,int colour) {
        g.setColor(new Color(colour,true));
        g.fill(new Ellipse2D.Float(x-r,y-r,2*r,2*r));
    }
    private void radial(float x,float y,double angle,float start,float end,float width,int color) {
        double dx=Math.cos(angle),dy=Math.sin(angle);
        g.setColor(new Color(color,true));
        g.setStroke(new BasicStroke(width,BasicStroke.CAP_BUTT,BasicStroke.JOIN_MITER));
        g.draw(new Line2D.Double(x+dx*start,y+dy*start,x+dx*end,y+dy*end));
    }
    private void quad(float a,float b,float c,float d,float e,float f,float h,float i,int color) {
        var path=new Path2D.Float();
        path.moveTo(a,b); path.lineTo(c,d); path.lineTo(e,f); path.lineTo(h,i); path.closePath();
        g.setColor(new Color(color,true));
        g.fill(path);
    }
}
