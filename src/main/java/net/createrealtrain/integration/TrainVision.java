package net.createrealtrain.integration;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.createrealtrain.E235Layout;
import net.createrealtrain.integration.TrainVisionCycle.Content;
import net.createrealtrain.integration.TrainVisionCycle.Language;
import net.createrealtrain.integration.TrainVisionCycle.Side;
import net.createrealtrain.integration.TrainVisionCycle.Stage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/** One antialiased picture per page. All displays with the same page share a GPU texture. */
final class TrainVision {
    private static final int W=640,H=360, SCALE=2, INK=0x070707, WHITE=0xffffff;
    record Panel(ResourceLocation id,DynamicTexture texture,RenderType layer) {
        static Panel create(int index,int width,int height) {
            return create("vision_"+index,width,height);
        }
        static Panel create(String key,int width,int height) {
            var id=ResourceLocation.fromNamespaceAndPath("create_real_trains","dynamic/"+key);
            var texture=new DynamicTexture(width*SCALE,height*SCALE,false);
            com.mojang.blaze3d.platform.TextureUtil.prepareImage(texture.getId(),5,width*SCALE,height*SCALE);
            Minecraft.getInstance().getTextureManager().register(id,texture);
            // Text's default sampler is nearest-neighbour. Mipmapped linear filtering keeps
            // fine kanji strokes readable even when a 1280-pixel page spans only 300 pixels.
            var state=RenderType.CompositeState.builder()
                .setShaderState(net.minecraft.client.renderer.RenderStateShard.RENDERTYPE_TEXT_SHADER)
                .setTextureState(new net.minecraft.client.renderer.RenderStateShard.TextureStateShard(id,true,true))
                .setLightmapState(net.minecraft.client.renderer.RenderStateShard.LIGHTMAP).createCompositeState(false);
            var layer=RenderType.create("crt_lcd",com.mojang.blaze3d.vertex.DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
                com.mojang.blaze3d.vertex.VertexFormat.Mode.QUADS,256,state);
            return new Panel(id,texture,layer);
        }
    }
    private static final LinkedHashMap<Page,Panel> CACHE=new LinkedHashMap<>(24,.75f,true);
    private static final Font JAPANESE=displayFont();
    private static final int ICON_W=224, ICON_H=96;
    private static Panel icons;
    // Only the render thread writes and uploads the full-size working image.
    private static BufferedImage scratch;

    record Page(PassengerInfo info,DestinationNames.Route route,int car,int length,Language language,
                boolean stopped,Side side,boolean right,Content content,int ad,int transferPage) {
        List<StationTransfers.Entry> connections() {
            var lines=info.connections();
            int start=transferPage*4;
            return lines.subList(start,Math.min(lines.size(),start+4));
        }
        static Page guide(PassengerInfo info,DestinationNames.Route route,int car,int length,
                          boolean stopped,boolean right,long age) {
            Stage stage=stopped ? Stage.STOPPED : info.approaching() ? Stage.ARRIVING : Stage.RUNNING;
            Side side=stage==Stage.ARRIVING ? TrainVisionCycle.side(info.side(),right) : Side.UNKNOWN;
            var content=TrainVisionCycle.content(age,stage,side,info.loop(),!info.connections().isEmpty(),
                !info.stops().isEmpty(),info.information());
            var language=TrainVisionCycle.language(age,stage,!info.kana().isBlank());
            int page=TrainVisionCycle.transferPage(age,info.connections().size());
            return new Page(info,route,car,length,language,stopped,side,right,content,-1,page);
        }

        static Page special(int ad) {
            return new Page(null,null,0,0,Language.JAPANESE,false,Side.UNKNOWN,true,null,ad,0);
        }

        boolean here() { return side==Side.HERE || side==Side.BOTH; }
        boolean animated() { return content==Content.DOORS && here(); }
    }

    private static final Page EMERGENCY=Page.special(-1);

    private static Font displayFont() {
        var installed=java.util.Arrays.asList(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
        for (var name:List.of("Yu Gothic UI","Meiryo","Noto Sans CJK JP","Hiragino Sans","Droid Sans Fallback")) {
            if (!installed.contains(name)) continue;
            Font font=new Font(name,Font.PLAIN,64);
            if (font.canDisplayUpTo("次は東京駅乗換え")==-1) return font;
        }
        return bundledFont();
    }

    static Font bundledFont() {
        // NeoForge clients can have a headless JRE without any system CJK fonts.
        try (var data=TrainVision.class.getResourceAsStream("/assets/create_real_trains/font/noto-sans-jp-bold.ttf")) {
            if (data!=null) return Font.createFont(Font.TRUETYPE_FONT,data).deriveFont(64f);
        } catch (java.awt.FontFormatException | java.io.IOException e) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not load the onboard display font",e);
        }
        return new Font(Font.DIALOG,Font.PLAIN,64);
    }

    static void clear() {
        CabInstruments.clear();
        E5Instruments.clear();
        var manager=Minecraft.getInstance().getTextureManager();
        CACHE.values().forEach(panel->manager.release(panel.id));
        CACHE.clear();
        scratch=null;
        if (icons!=null) manager.release(icons.id);
        icons=null;
    }

    static boolean render(PoseStack pose,MultiBufferSource out,CarriageContraptionEntity entity,
                          OnboardSystems.State state,float w,float h,boolean negative,boolean advertising,long tick) {
        if (!advertising && (state==null || entity==null)) return false;
        var info=state==null ? null : state.info();
        long age=info==null ? 0 : Math.max(0,tick-info.displaySince());
        Page page;
        if (advertising) {
            int ad=info!=null && info.ad()>=2 && info.ad()<MediaLink.VIDEO ? info.ad()-2 : (int)(tick/300%3);
            page=Page.special(ad);
        } else if (info.emergency()) {
            page=EMERGENCY;
        } else {
            var car=entity.getCarriage();
            var train=car==null ? null : car.train;
            int length=train==null ? 1 : train.carriages.size();
            int number=car==null || train==null ? 1 : Math.max(1,length-train.carriages.indexOf(car));
            boolean at=state.speed()<.04 && !state.route().current().ja().isBlank();
            boolean lookingLeft=negative ^ info.backwards() ^ E235Layout.isReversed(entity.getContraption());
            page=Page.guide(info,state.route(),number,length,at,lookingLeft,age);
        }
        var panel=CACHE.get(page);
        if (panel==null) {
            panel=CACHE.size()>=24 ? CACHE.pollFirstEntry().getValue() : Panel.create(CACHE.size(),W,H);
            if (scratch==null) scratch=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_ARGB);
            paint(page,scratch);
            upload(scratch,panel.texture);
            CACHE.put(page,panel);
        }
        quad(pose,out,panel,0,0,w,h,0,0,1,1,0);
        // Reuse one small strip of frames. Only UVs move, never repaint or re-upload the full display per frame.
        if (page.content==Content.PLATFORM || page.content==Content.DOORS) {
            if (icons==null) {
                icons=Panel.create(24,ICON_W*4,ICON_H*5);
                upload(symbols(),icons.texture);
            }
            if (page.animated()) {
                int cell=motionCell(age);
                symbol(pose,out,w,h,0,262,ICON_W,ICON_H,cell%4*ICON_W,cell/4*ICON_H);
            }
            if (pointerOn(age)) symbol(pose,out,w,h,selected(page)-12,page.here()?211:137,24,16,
                page.here()?8:48,ICON_H*4+8);
        }
        return true;
    }

    private static void symbol(PoseStack pose,MultiBufferSource out,float w,float h,int x,int y,int width,int height,int u,int v) {
        float aw=ICON_W*4f,ah=ICON_H*5f;
        quad(pose,out,icons,x*w/W,(H-y-height)*h/H,(x+width)*w/W,(H-y)*h/H,
            u/aw,v/ah,(u+width)/aw,(v+height)/ah,.0006f);
    }

    static void quad(PoseStack pose,MultiBufferSource out,Panel panel,float x,float y,float x2,float y2,
                             float u,float v,float u2,float v2,float depth) {
        var vertices=out.getBuffer(panel.layer);
        var m=pose.last().pose();
        vertices.addVertex(m,x,y,depth).setColor(-1).setUv(u,v2).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(m,x2,y,depth).setColor(-1).setUv(u2,v2).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(m,x2,y2,depth).setColor(-1).setUv(u2,v).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(m,x,y2,depth).setColor(-1).setUv(u,v).setLight(LightTexture.FULL_BRIGHT);
    }

    static Graphics2D graphics(BufferedImage picture) {
        Graphics2D g=picture.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.scale(SCALE,SCALE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        return g;
    }

    static BufferedImage picture(Page page) {
        BufferedImage picture=new BufferedImage(W*SCALE,H*SCALE,BufferedImage.TYPE_INT_ARGB);
        paint(page,picture);
        return picture;
    }

    private static void paint(Page page,BufferedImage picture) {
        Graphics2D g=graphics(picture);
        try {
            g.setBackground(new Color(0,true));
            g.clearRect(0,0,W,H);
            if (page.ad>=0) advertisement(g,page.ad);
            else guide(g,page);
        } finally {
            g.dispose();
        }
    }

    static void upload(BufferedImage picture,DynamicTexture texture) {
        var pix=texture.getPixels();
        int[] data=((DataBufferInt)picture.getRaster().getDataBuffer()).getData();
        for (int y=0,p=0;y<picture.getHeight();y++) for (int x=0;x<picture.getWidth();x++,p++) {
            int rgb=data[p];
            pix.setPixelRGBA(x,y,(rgb&0xff00ff00)|(rgb&255)<<16|(rgb>>16&255));
        }
        texture.upload();
        texture.bind();
        org.lwjgl.opengl.GL30.glGenerateMipmap(org.lwjgl.opengl.GL11.GL_TEXTURE_2D);
        texture.setFilter(true,true);
    }

    private static void rect(Graphics2D g,int x,int y,int w,int h,int rgb) {
        g.setColor(new Color(rgb)); g.fillRect(x,y,w,h);
    }
    // Lay out by visible ink, not by typographic advances. CJK and Roman fonts have
    // different ascenders, and Linux installations may supply ideographs and digits separately.
    static void lettering(Graphics2D g,String s,double x,double y,double width,double height,
                                  int rgb,int style,int align) {
        if (s==null || s.isBlank() || width<1 || height<1) return;
        var primary=JAPANESE.deriveFont(style,64f);
        var roman=new Font("SansSerif",style,64);
        var runs=new java.text.AttributedString(s);
        for (int n=0;n<s.length();) {
            int cp=s.codePointAt(n), end=n+Character.charCount(cp);
            runs.addAttribute(java.awt.font.TextAttribute.FONT,cp>255 && primary.canDisplay(cp) ? primary : roman,n,end);
            n=end;
        }
        var words=new java.awt.font.TextLayout(runs.getIterator(),g.getFontRenderContext());
        var bounds=words.getBounds();
        if (bounds.isEmpty()) return;
        double sy=Math.min(height/bounds.getHeight(),height/45.0),sx=Math.min(width/bounds.getWidth(),sy);
        if (s.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp)==Character.UnicodeScript.LATIN))
            sy=Math.min(sy,sx*1.56);
        double left=x+(width-bounds.getWidth()*sx)*(align+1)/2;
        var saved=g.getTransform();
        g.translate(left-bounds.getX()*sx,y+(height-bounds.getHeight()*sy)/2-bounds.getY()*sy);
        g.scale(sx,sy);
        g.setColor(new Color(rgb));
        words.draw(g,0,0);
        g.setTransform(saved);
    }

    private static void type(Graphics2D g,String text,int x,int y,int w,int h,int size,int rgb) {
        int cap=Math.min(h,size);
        lettering(g,text,x,y+(h-cap)*.5,w,cap,rgb,Font.BOLD,0);
    }

    private static void spaced(Graphics2D g,String s,double x,double y,double width,double height,int rgb,int align) {
        int[] cp=s.codePoints().toArray();
        if (cp.length<2 || cp.length>3 ||
                !s.codePoints().allMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN || c=='々')) {
            lettering(g,s,x,y,width,height,rgb,Font.BOLD,align);
            return;
        }
        double pitch=Math.min((width-height)/(cp.length-1),height*(cp.length==2?2.04:1.62));
        if (pitch<height) {lettering(g,s,x,y,width,height,rgb,Font.BOLD,align);return;}
        double start=x+(width-height-pitch*(cp.length-1))*(align+1)/2;
        for (int k=0;k<cp.length;k++) lettering(g,Character.toString(cp[k]),start+k*pitch,y,height,height,rgb,Font.BOLD,0);
    }

    private static String serviceName(String name,boolean en) {
        if (!en) return name;
        return switch(name) {
            case "快速" -> "Rapid";
            case "普通","各駅停車","各停" -> "Local";
            case "通勤快速" -> "Commuter Rapid";
            case "特別快速" -> "Special Rapid";
            case "急行" -> "Express";
            case "特急" -> "Limited Express";
            default -> name;
        };
    }

    private static void number(Graphics2D g,String code,int x,int y,int size,int color) {
        if (code.isEmpty()) return;
        int digits=0;
        while (digits<code.length() && !Character.isDigit(code.charAt(digits))) digits++;
        int rim=Math.max(2,size/10);
        rect(g,x,y,size,size,color);
        rect(g,x+rim,y+rim,size-2*rim,size-2*rim,WHITE);
        lettering(g,code.substring(0,digits),x+rim+1,y+size*.15,size-2*rim-2,size*.27,INK,Font.BOLD,0);
        lettering(g,code.substring(digits),x+rim+1,y+size*.46,size-2*rim-2,size*.39,INK,Font.BOLD,0);
    }

    private static void header(Graphics2D g,Page p,boolean en) {
        var info=p.info;
        var terminal=p.route.terminal();
        boolean ringHeading=info.loop() && !DestinationNames.isService(terminal.ja())
            && (!info.loopHeading().ja().isEmpty() || terminal.ja().isEmpty()
                || terminal.equals(p.route.next()) || terminal.equals(info.lineName()));
        if (ringHeading) terminal=info.loopHeading().ja().isEmpty()
            ? new DestinationNames.Name("環状運転","Loop service") : info.loopHeading();
        var stop=p.stopped ? p.route.current() : p.route.next();
        String status=p.stopped ? (en ? "Now stopping at" : "ただいま") :
            info.approaching() ? (en ? "Arriving at" : "まもなく") : (en ? "Next" : "つぎは");
        if (!info.loop() && info.stops().size()==1 && stop.equals(terminal)) {
            status=p.stopped ? (en?"Last stop":"終点") :
                info.approaching() ? (en?"Arriving at the last stop":"まもなく 終点") : (en?"Next, last stop":"次は 終点");
        }
        String caption=p.language==Language.KANA ? info.kana() : stop.text(en);
        rect(g,0,0,W,110,0x2d2d2d);
        rect(g,153,0,27,104,info.color());
        if (!info.service().isBlank()) {
            int c=info.serviceColor();
            if (((c>>16)*3+(c>>8&255)*6+(c&255))>1950) c=new Color(c).darker().getRGB();
            rect(g,9,7,135,25,WHITE);
            spaced(g,serviceName(info.service(),en),13,10,127,19,c,0);
        } else if (!info.line(en).isBlank() && !terminal.text(en).equals(info.line(en)) && !terminal.ja().isBlank()) {
            lettering(g,info.line(en),9,9,133,16,0xe3e4e4,Font.PLAIN,-1);
        }
        boolean service=DestinationNames.isService(terminal.ja());
        String dest=terminal.text(en);
        if (ringHeading) {
            if (!info.service().isBlank()) lettering(g,info.line(en),9,36,133,17,WHITE,Font.BOLD,0);
            spaced(g,dest,9,info.service().isBlank()?44:58,134,en?23:29,WHITE,0);
        } else if (dest.isBlank() || service || dest.equals(info.line(en))) {
            lettering(g,dest.isBlank()?info.line(en):dest,8,44,137,32,WHITE,Font.BOLD,0);
        } else {
            if (en && !terminal.en().isBlank()) {
                lettering(g,info.loop()?"Bound for":"for",8,43,136,14,0xd8d8d8,Font.BOLD,-1);
                int split=dest.indexOf(" & ");
                if (split<0) lettering(g,dest,8,63,137,25,WHITE,Font.BOLD,-1);
                else {
                    lettering(g,dest.substring(0,split)+" &",8,61,136,18,WHITE,Font.BOLD,-1);
                    lettering(g,dest.substring(split+3),8,83,136,18,WHITE,Font.BOLD,-1);
                }
            } else {
                boolean direction=dest.endsWith("方面");
                String label=dest.replaceFirst("(方面|行き|行)$","");
                spaced(g,label.isEmpty()?dest:label,9,43,134,31,WHITE,info.loop()?1:0);
                lettering(g,direction ? "方面" : "ゆき",9,84,134,15,WHITE,Font.BOLD,1);
            }
        }
        if (!caption.isBlank()) lettering(g,status,188,6,274,en?21:19,WHITE,Font.BOLD,-1);
        else caption=en?"Train information":"列車案内";
        String id=info.stops().isEmpty()?"":info.stops().getFirst().code();
        if (!id.isEmpty()) number(g,id,190,43,56,info.color());
        int left=id.isEmpty()?190:263;
        spaced(g,caption,left,34,593-left,67,WHITE,0);
        String clock=String.format(Locale.ROOT,"%d:%02d",info.minutes()/60,info.minutes()%60);
        lettering(g,clock,470,6,77,20,WHITE,Font.PLAIN,1);
        lettering(g,""+p.car,601,5,33,23,WHITE,Font.ITALIC,0);
        if (en) lettering(g,"Car No.",560,7,38,10,0xe8e8e8,Font.PLAIN,1);
        else lettering(g,"号 車",601,32,33,10,0xe8e8e8,Font.BOLD,0);
    }

    private static void emergency(Graphics2D g) {
        // The emergency slide replaces even the clock, heading and car number.
        g.setPaint(new GradientPaint(0,0,new Color(0xfff045),0,H,new Color(0xf6a817)));
        g.fillRect(0,0,W,H);
        for(int i=0;i<11;i++) {
            g.setColor(new Color(0xd78909));
            g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.14f));
            g.fillRoundRect(15+i,15+i,610-2*i,330-2*i,35,35);
        }
        g.setComposite(java.awt.AlphaComposite.SrcOver);
        g.setPaint(new GradientPaint(0,21,new Color(0xffed38),0,339,new Color(0xffbe21)));
        g.fillRoundRect(23,23,594,314,29,29);
        var tf=g.getTransform();
        g.rotate(.264,320,180);
        var mark=new Path2D.Double();
        mark.moveTo(277,89); mark.curveTo(263,14,377,14,363,89);
        mark.lineTo(333,239);mark.curveTo(330,256,310,256,307,239);mark.closePath();
        g.setColor(new Color(232,95,0,98)); g.fill(mark); g.fillOval(293,271,54,54);
        g.setTransform(tf);
        lettering(g,"急停車します！",68,44,517,75,0xe32309,Font.BOLD,0);
        lettering(g,"お近くの手すりや吊り革に",63,153,514,38,INK,Font.BOLD,0);
        lettering(g,"おつかまりください。",86,194,468,38,INK,Font.BOLD,0);
        lettering(g,"走行中安全確保のためやむを得ず急停車",107,280,426,19,INK,Font.BOLD,0);
        lettering(g,"することがありますのでご注意下さい。",107,301,426,19,INK,Font.BOLD,0);
    }

    private static void guide(Graphics2D g,Page p) {
        if (p==EMERGENCY) {emergency(g);return;}
        boolean en=p.language==Language.ENGLISH;
        rect(g,0,0,W,H,WHITE);
        header(g,p,en);
        g.clipRect(0,110,W,H-110);
        switch (p.content) {
            case INFORMATION -> information(g,p,p.info.information().english(en));
            case PLATFORM, DOORS -> platform(g,p,en);
            case TRANSFER -> transfers(g,p);
            case NOTICE -> notice(g,en);
            case LINEAR -> linear(g,p,en);
            case WIDE -> wide(g,p,en);
            case CLOSE -> close(g,p,en);
        }
    }

    private static void shape(Graphics2D g,int color,int... coords) {
        var path=new Path2D.Double();
        path.moveTo(coords[0],coords[1]);
        for(int i=2;i<coords.length;i+=2) path.lineTo(coords[i],coords[i+1]);
        path.closePath();
        g.setColor(new Color(color));
        g.fill(path);
    }

    private static void dot(Graphics2D g,int x,int y,int radius,int color) {
        g.setColor(new Color(color));
        g.fillOval(x-radius,y-radius,2*radius,2*radius);
    }

    private static void stationMark(Graphics2D g,PassengerInfo.Stop stop,int x,int y,int radius,boolean next) {
        boolean timed=stop.eta()>0 && stop.eta()<=99;
        if (!timed && !next) radius=Math.max(4,radius/2);
        dot(g,x,y,radius,WHITE);
        if (next) dot(g,x,y,radius-2,0xffeb00);
        if (timed) lettering(g,""+stop.eta(),x-radius+2,y-radius*.7,2*radius-4,radius*1.4,INK,Font.BOLD,0);
    }

    private static void footnote(Graphics2D g,Page p,boolean en,boolean right) {
        if (p.info.stops().stream().noneMatch(s->s.eta()>0 && s.eta()<=99)) return;
        lettering(g,en?"Estimated time in minutes. Transfer and waiting times are not included.":
            "数字は所要時間の目安（分）です。のりかえ、待ち時間は含みません。",right?281:9,348,350,8,INK,Font.PLAIN,right?1:-1);
    }

    /** Straight commuter diagram. Only scheduled calls and submitted travel times
     * earn a dot or minute label. No inferred station numbers or stops in between. */
    private static void linear(Graphics2D g,Page p,boolean en) {
        var calls=p.info.stops();
        int n=Math.min(8,calls.size()), y=249, color=p.info.color();
        boolean more=n<calls.size();
        int dx=p.right?1:-1;
        if (n==1) {
            g.setColor(new Color(color));
            g.setStroke(new BasicStroke(6));
            g.drawLine(20,146,620,146);
            String text=calls.getFirst().name().text(en);
            boolean terminal=p.route.terminal().equals(calls.getFirst().name());
            lettering(g,terminal?(en?"Last stop":"終 点"):(en?"Station":"停車駅"),34,167,572,24,INK,Font.BOLD,0);
            spaced(g,text,32,207,576,57,INK,0);
            String sub=calls.getFirst().name().text(!en);
            if (!sub.equals(text)) lettering(g,sub,27,282,586,25,0x303e5b,Font.PLAIN,0);
            footnote(g,p,en,true);
            return;
        }
        int pitch=Math.min(180,498/(n-1));
        int first=327-(n-1)*pitch/2;
        int last=first+(n-1)*pitch;
        var tf=g.getTransform();
        if (!p.right) {g.translate(W,0);g.scale(-1,1);}
        rect(g,first-74,y-20,49,40,0x666568);
        dot(g,first-55,y,6,0xbebec2);
        rect(g,first-25,y-20,last-first+66,40,color);
        if (more) {
            shape(g,WHITE,last+24,y-15,last+36,y,last+24,y+15,last+18,y+15,last+30,y,last+18,y-15);
        }
        if (p.stopped) {
            shape(g,WHITE,first-20,y-20,first+11,y-20,first+24,y,first+11,y+20,first-20,y+20);
            shape(g,0xce0025,first-18,y-20,first+8,y-20,first+21,y,first+8,y+20,first-18,y+20);
            dot(g,first,y,6,WHITE);
        } else {
            shape(g,WHITE,first-46,y-20,first-26,y-20,first-15,y,first-26,y+20,first-46,y+20,first-35,y);
            shape(g,0xc60021,first-42,y-20,first-30,y-20,first-19,y,first-30,y+20,first-42,y+20,first-31,y);
        }
        g.setTransform(tf);
        boolean timed=false;
        for (int i=0;i<n;i++) {
            int x=first+pitch*i;
            if (!p.right) x=W-x;
            var stop=calls.get(i);
            if (!p.stopped || i>0) stationMark(g,stop,x,y,16,i==0);
            timed|=stop.eta()>0 && stop.eta()<=99;
            String name=stop.name().text(en);
            if (name.isBlank()) continue;
            if (!name.codePoints().anyMatch(c->Character.UnicodeScript.of(c)==Character.UnicodeScript.LATIN)) {
                int[] cp=name.codePoints().toArray();
                double step=Math.min(32,105./cp.length);
                for (int k=0;k<cp.length;k++) {
                    double top=cp.length<2 ? 157 : 117+k*(105-step)/(cp.length-1);
                    lettering(g,Character.toString(cp[k]),x-23,top,46,step*.93,INK,Font.BOLD,0);
                }
            } else {
                g.translate(x-5,220);
                g.rotate(-1.034);
                double width=Math.min(113,(W-x-6)*1.88);
                lettering(g,name,0,-10,width,18,INK,Font.BOLD,-1);
                g.setTransform(tf);
            }
            number(g,stop.code(),x-14,273,28,color);
        }
        if (!more && timed) {
            int x=p.right?last:W-last;
            lettering(g,en?"min":"分",x+(dx>0?18:-39),y-8,21,16,WHITE,Font.BOLD,0);
        }
        if (!p.connections().isEmpty()) {
            int x=p.right?19:621;
            lettering(g,en?"Transfer":"のりかえ",x-(p.right?0:81),311,81,14,INK,Font.BOLD,-dx);
            rect(g,p.right?111:525,310,4,17,color);
            lettering(g,transferNames(p,en),p.right?123:19,311,498,15,INK,Font.BOLD,-dx);
        }
        footnote(g,p,en,true);
    }

    private static void wide(Graphics2D g,Page p,boolean en) {
        var stops=p.info.stops();
        int n=stops.size(), row=(n+1)/2;
        int y1=204, y2=266;
        g.setColor(new Color(p.info.color()));
        g.setStroke(new BasicStroke(24,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        g.drawRoundRect(22,y1,596,62,48,48);
        for (int x:new int[]{22,618}) {
            boolean up=(x<320)==p.right;
            int delta=up ? -6 : 6;
            shape(g,WHITE,x-13,233,x,233+delta,x+13,233,x+13,236,x,236+delta,x-13,236);
        }
        for (int k=0;k<n;k++) {
            boolean upper=k<row;
            int count=upper?row:n-row, idx=upper?k:n-k-1;
            int span=498;
            int d=Math.min(176,span/Math.max(1,count-1));
            int x=320+(2*idx-count+1)*d/2;
            if (!p.right) x=W-x;
            int y=upper?y1:y2;
            var stop=stops.get(k);
            int r=10;
            if (k==0) {
                var t=g.getTransform();
                g.translate(x,y);
                if (!p.right) g.scale(-1,1);
                if (p.stopped) {
                    shape(g,WHITE,-17,-r-5,12,-r-5,19,0,12,r+5,-17,r+5);
                    shape(g,0xe03441,-15,-r-3,11,-r-3,17,0,11,r+3,-15,r+3);
                    dot(g,0,0,5,WHITE);
                } else {
                    shape(g,WHITE,-31,-r-5,-18,-r-5,-12,0,-18,r+5,-31,r+5,-25,0);
                    shape(g,0xe03441,-28,-r-3,-19,-r-3,-14,0,-19,r+3,-28,r+3,-23,0);
                }
                g.setTransform(t);
            }
            if (k>0 || !p.stopped) stationMark(g,stop,x,y,r,k==0);
            String name=stop.name().text(en);
            int cap=70;
            int size=16;
            if (count<=6) {
                int width=Math.min(d-8,2*Math.min(x,W-x)-8);
                spaced(g,name,x-width/2.,upper?y-59:y+31,width,19,INK,0);
            } else if (!en && name.codePoints().allMatch(c->c>=0x3000) && name.codePointCount(0,name.length())<=7) {
                var letters=name.codePoints().toArray();
                double step=Math.min(size,cap/(double)Math.max(1,letters.length));
                for(int l=0;l<letters.length;l++) {
                    double yy=upper?y-r-7-step*(letters.length-l):y+r+7+l*step;
                    lettering(g,Character.toString(letters[l]),x-step/2,yy,step,step-.9,INK,Font.BOLD,0);
                }
            } else {
                var t=g.getTransform();
                g.translate(x,upper?y-r-7:y+r+7);
                g.rotate(-1.08);
                lettering(g,name,upper?0:-cap,-size/2.,cap,size*.85,INK,Font.BOLD,upper?-1:1);
                g.setTransform(t);
            }
        }
        footnote(g,p,en,false);
    }

    private static void close(Graphics2D g,Page p,boolean en) {
        var list=p.info.stops();
        if (list.isEmpty()) {notice(g,en);return;}
        var tf=g.getTransform();
        if (!p.right) {g.translate(W,0);g.scale(-1,1);}
        var arc=new Path2D.Double();
        arc.moveTo(164,360); arc.curveTo(213,240,337,149,493,110);
        arc.lineTo(640,110); arc.curveTo(464,132,317,214,265,360);
        arc.closePath();
        g.setColor(new Color(0x565656)); g.translate(3.5,0); g.fill(arc); g.translate(-3.5,0);
        g.setColor(new Color(p.info.color())); g.fill(arc);
        if (p.stopped) {
            shape(g,0x535353,202,323,229,286,256,286,275,305,256,345);
            shape(g,WHITE,202,319,228,282,257,282,275,300,256,341);
            shape(g,0xd00000,207,317,230,285,256,285,271,300,254,337);
            dot(g,238,306,6,WHITE);
        } else {
            shape(g,WHITE,192,341,200,325,225,327,243,347,235,363,217,343);
            shape(g,0xd00000,195,340,202,328,224,330,240,348,235,358,218,340);
        }
        g.setTransform(tf);
        int[] xs={239,280,330,386,442},ys={305,251,206,169,143},rs={23,18,16,14,12};
        int[] heights={38,33,29,25,22};
        for(int k=0;k<Math.min(list.size(),xs.length);k++) {
            int x=p.right?xs[k]:W-xs[k], y=ys[k], r=rs[k], h=heights[k];
            var stop=list.get(k);
            if (k>0 || !p.stopped) stationMark(g,stop,x,y,r,k==0);
            // Keep the whole label on the white side, including its lowest glyph.
            int edge=switch (k) {case 0->177;case 1->217;case 2->265;case 3->321;default->381;};
            int width=Math.min(edge-10,200);
            spaced(g,stop.name().text(en),p.right?edge-width:W-edge,y-h/2.-8,width,h,INK,p.right?1:-1);
        }
        if (!p.connections().isEmpty()) {
            int x=p.right?403:10;
            var stop=list.getFirst().name().text(en);
            lettering(g,en?"Transfer at":stop+"駅",x,186,227,14,INK,Font.BOLD,p.right?1:-1);
            lettering(g,en?stop:"乗換えのご案内",x,205,227,14,INK,Font.PLAIN,p.right?1:-1);
            int i=0;
            for (var connection:p.connections()) {
                int y=230+23*i++;
                int w=204;
                transferMark(g,connection,x,y+7,15);
                lettering(g,connection.name().text(en),x+19,y,w,15,INK,Font.BOLD,-1);
            }
        }
        footnote(g,p,en,p.right);
    }

    static boolean pointerOn(long age) { return age%20<13; }
    static int motionCell(long age) {
        return TrainVisionCycle.doorFrame(age)+(pointerOn(age)?8:0);
    }

    static BufferedImage symbols() {
        var picture=new BufferedImage(ICON_W*4*SCALE,ICON_H*5*SCALE,BufferedImage.TYPE_INT_ARGB);
        var g=graphics(picture);
        var origin=g.getTransform();
        for (int i=0;i<16;i++) {
            g.setTransform(origin);
            g.translate(i%4*ICON_W,i/4*ICON_H);
            doorPictogram(g,i%8,i>=8);
        }
        g.setTransform(origin);
        g.translate(8,ICON_H*4+8);
        shape(g,0xe52625,1,15,23,15,12,1);
        g.translate(40,0);
        shape(g,0xe52625,1,1,23,1,12,15);
        g.dispose();
        return picture;
    }

    private static void doorPictogram(Graphics2D g,int frame,boolean pointer) {
        boolean closed=frame<0;
        int gap=Math.max(0,frame)*4;
        shape(g,0x163352,51,94,62,80,162,80,173,94);
        shape(g,0xffdd00,55,91,63,81,161,81,169,91);
        for (int side:new int[]{-1,1}) {
            int x=112+side*gap+(side>0?0:-40);
            rect(g,x,5,40,75,0x173460);
            g.setPaint(new GradientPaint(0,6,Color.WHITE,0,79,new Color(0xbfcbd8)));
            g.fillRect(x+1,6,38,73);
            rect(g,side>0?x+1:x+37,6,2,73,0x677180);
            g.setColor(new Color(0x394e63)); g.fillRoundRect(x+5,11,30,42,6,6);
            g.setPaint(new GradientPaint(x+4,11,new Color(0x376cbd),x+22,53,new Color(0xbbdcf8)));
            g.fillRoundRect(x+6,12,28,40,5,5);
            int ax=112+side*81;
            if (!closed) shape(g,WHITE,ax+side*11,43,ax,33,ax,38,ax-side*9,38,ax-side*9,48,ax,48,ax,53);
        }
        if (closed) {
            g.setColor(Color.WHITE); g.fillOval(92,23,40,40);
            g.setColor(new Color(0xd5271c)); g.fillOval(94,25,36,36);
            rect(g,99,39,26,8,WHITE);
        } else if (pointer && gap>10) {
            int half=Math.min(17,gap-1);
            shape(g,0xee2425,112-half,79,112+half,79,112,65);
        }
    }

    private static double pitch(Page p) { return Math.min(68.,588./Math.max(1,p.length)); }

    private static int carX(Page p,double car) {
        double offset=(car-(p.length+1)*.5)*pitch(p);
        return (int)Math.round(W*.5+(p.right==p.info.backwards()?-offset:offset));
    }

    static int selected(Page p) { return carX(p,p.car); }

    private static void exitIcon(Graphics2D g,int kind,int x,int y,boolean reverse) {
        var saved=g.getTransform();
        g.translate(x,y);
        if (reverse) g.scale(-1,1);
        int navy=0x253552;
        if (kind==0 || kind==3) {
            rect(g,-13,-11,26,22,0x4f5c77);
            for (int i=0;i<5;i++) rect(g,-12+i*5,6-i*4,5,5+i*4,WHITE);
        } else if (kind==1) {
            rect(g,-11,-19,22,36,navy);
            rect(g,-10,-18,20,34,WHITE);
            rect(g,-7,-2,14,16,navy);
            for (int dx:new int[]{-3,3}) {
                if (dx<0) shape(g,navy,dx-3,-9,dx,-14,dx+3,-9);
                else shape(g,navy,dx-3,-8,dx,-3,dx+3,-8);
                rect(g,dx-1,dx<0?-10:-13,2,6,navy);
                g.setColor(Color.WHITE);
                g.fillOval(dx-2,0,4,4);
                rect(g,dx-2,5,4,7,WHITE);
            }
        } else {
            var stroke=g.getStroke();
            for (int k:new int[]{10,4}) {
                g.setStroke(new BasicStroke(k,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.setColor(k==10 ? Color.WHITE : new Color(navy));
                g.drawPolyline(new int[]{-13,-7,6,12},new int[]{9,9,-5,-5},4);
            }
            g.setStroke(stroke);
            g.setColor(new Color(navy)); g.fillOval(-9,-11,6,6);
            rect(g,-8,-5,4,8,navy);
        }
        g.setTransform(saved);
    }

    private static void platformSigns(Graphics2D g,Page p,int deck,boolean en) {
        String id=p.info.stops().isEmpty()?"":p.info.stops().getFirst().code();
        var plan=PlatformGuide.find(p.route.next().ja(),id,p.length);
        if (plan==null) {
            // An unmapped station has a name board but no invented stairs or exits.
            String name=p.route.next().text(en);
            int width=Math.min(555,Math.max(176,name.length()*19+36));
            rect(g,320-width/2,deck+36,width,42,0x526078);
            rect(g,321-width/2,deck+37,width-2,40,0xfff28f);
            spaced(g,name,333-width/2.,deck+45,width-26,24,INK,0);
            return;
        }
        int sign=p.here()?deck:deck+90, y=deck+(p.here()?67:46);
        rect(g,0,sign,W,26,0xe9ecf8);
        for (var exit:plan.exits()) {
            var positions=exit.positions();
            int low=W,high=0;
            for (int kind=0;kind<positions.length;kind++) {
                if (positions[kind]==0) continue;
                int x=Math.clamp(carX(p,positions[kind]),19,W-19);
                low=Math.min(low,x);
                high=Math.max(high,x);
                rect(g,x,Math.min(y,sign+13),1,Math.abs(y-sign-13),WHITE);
                exitIcon(g,kind,x,y,p.right);
            }
            int width=Math.min(264,Math.max(142,Math.max(high-low+36,exit.en().length()*5)));
            int x=Math.clamp((low+high-width)/2,3,W-width-3);
            rect(g,x,sign,width,26,0xd0b834);
            rect(g,x+1,sign+1,width-2,24,0xfff38a);
            lettering(g,exit.ja(),x+4,sign+(exit.en().isEmpty()?7:2),width-8,12,INK,Font.BOLD,0);
            lettering(g,exit.en(),x+3,sign+16,width-6,8,INK,Font.PLAIN,0);
        }
    }

    private static void platform(Graphics2D g,Page p,boolean en) {
        int n=Math.max(1,p.length), top=p.here()?227:110;
        double pitch=pitch(p), start=(W-pitch*n)/2;
        rect(g,0,110,W,250,0xf6f7ff);
        int deck=p.here()?110:138;
        g.setPaint(new GradientPaint(0,deck,new Color(0xd4daed),0,deck+116,new Color(0xa0aac4)));
        g.fillRect(0,deck,W,116);
        int edge=p.here()?222:138;
        rect(g,0,edge,W,4,0x5d647d);
        for (int x=0;x<W;x+=8) rect(g,x,edge+(p.here()?-5:7),6,2,0xffeb51);

        for (int k=0;k<n;k++) {
            int no=TrainVisionCycle.carNumber(k,n,p.right,p.info.backwards());
            int a=(int)Math.round(start+pitch*k),b=(int)Math.round(start+pitch*(k+1))-1;
            boolean current=no==p.car;
            int round=k==0 || k==n-1 ? 14 : 2;
            g.setColor(new Color(current?0x981f2b:0x344360));
            g.fillRoundRect(a,top+2,b-a,24,round,round);
            g.setColor(new Color(current?0xd82427:0xe1e7f6));
            g.fillRoundRect(a+1,top+3,b-a-2,22,round,round);
            lettering(g,""+no,a+2,top+5,b-a-4,17,current?WHITE:INK,Font.ITALIC|Font.BOLD,0);
            for (int door=0;door<4;door++) {
                int x=(int)(start+(k+(door+.5)/4)*pitch), w=Math.max(2,(int)(pitch*.063));
                rect(g,x-w/2,edge,w,4,WHITE);
            }
        }
        int tip=(int)start-5;
        if (p.right) shape(g,INK,W-tip,top+3,W-tip+13,top+14,W-tip,top+25);
        else shape(g,INK,tip,top+3,tip-13,top+14,tip,top+25);

        platformSigns(g,p,deck,en);
        if (p.content==Content.PLATFORM) {
            transferList(g,p,257,101);
            return;
        }

        int color=p.here()?0x397ac5:0x172349;
        g.setPaint(new GradientPaint(0,255,new Color(color).brighter(),0,H,new Color(color)));
        g.fillRect(0,255,W,105);
        if (!p.here()) {
            g.translate(0,262);
            doorPictogram(g,-1,false);
            g.translate(0,-262);
        }
        String ja=p.side==Side.BOTH ? "両側" : p.here() ? "こちら側" : "反対側";
        String english=p.side==Side.BOTH ? "both sides" : p.here() ? "this side" : "the opposite side";
        lettering(g,ja+"のドアが開きます",221,275,399,31,WHITE,Font.BOLD,0);
        lettering(g,"Doors on "+english+" will open.",217,313,407,18,WHITE,Font.BOLD,0);
    }

    private static void bar(Graphics2D g,String caption) {
        g.setPaint(new GradientPaint(0,110,new Color(0xf4f5fa),0,140,new Color(0xc7ccd7)));
        g.fillRect(0,110,W,30);
        lettering(g,caption,16,116,608,17,INK,Font.BOLD,0);
    }

    /** Match the bilingual service information card using only events known to this train. */
    private static void information(Graphics2D g,Page p,boolean en) {
        bar(g,"運行情報   Train Information");
        var bulletin=p.info.information().bulletin();
        String cause=switch (bulletin.kind()) {
            case SIGNAL -> en?"Waiting for a signal":"信号待ち";
            case INTERRUPTED -> en?"Train out of service":"運転見合わせ";
            case POWER -> en?"Loss of overhead power":"停電";
            case DELAY -> en?bulletin.cause().en:bulletin.cause().ja;
            default -> "";
        };
        var line=bulletin.route(p.info.line(en),en);
        var direction=bulletin.line().isBlank() ? p.route.terminal().text(en) : "";
        String status=bulletin.title(en);
        if (en) {
            String[] headings={"Line","Direction","Status","Cause"};
            String[] content={line,direction,status,cause};
            int height=140/(2+(direction.isBlank()?0:1)+(cause.isBlank()?0:1));
            int y=169;
            for (int k=0;k<4;k++) {
                if (content[k].isBlank()) continue;
                rect(g,20,y,143,height,0xc1c7db);
                rect(g,164,y,456,height,0xf4f5fa);
                rect(g,20,y,600,1,0x838ca1);
                int fontSize=height>40?25:21;
                lettering(g,headings[k],26,y+(height-20)/2,130,20,INK,Font.PLAIN,-1);
                lettering(g,content[k],175,y+(height-fontSize)/2,433,fontSize,INK,Font.BOLD,-1);
                y+=height;
            }
            rect(g,20,y,600,1,0x838ca1);
        } else {
            lettering(g,"【"+line+"　"+status+"】",12,173,613,25,INK,Font.BOLD,-1);
            String detail=switch (bulletin.kind()) {
                case SIGNAL -> "この電車は、信号待ちのため一時停車しています。";
                case INTERRUPTED -> "この電車は、運転を見合わせています。";
                case POWER -> "現在、停電のため非常用電源を使用しています。";
                case DELAY -> bulletin.delayText(line);
                case SUSPEND -> line+"は、運転を見合わせています。";
                case RESUME -> line+"は、運転を再開しました。";
                default -> "";
            };
            if (detail.codePointCount(0,detail.length())>26) {
                int cut=detail.lastIndexOf('、',detail.offsetByCodePoints(0,25))+1;
                if (cut<6) cut=detail.offsetByCodePoints(0,24);
                lettering(g,detail.substring(0,cut),25,217,592,22,INK,Font.PLAIN,-1);
                lettering(g,detail.substring(cut),25,251,592,22,INK,Font.PLAIN,-1);
            } else lettering(g,detail,25,217,592,22,INK,Font.PLAIN,-1);
            if (detail.codePointCount(0,detail.length())<=26 && bulletin.kind()!=ServiceInformation.Kind.DELAY
                    && bulletin.kind()!=ServiceInformation.Kind.RESUME) {
                String note=bulletin.line().isBlank() ? "次のご案内までしばらくお待ちください。"
                    : "お乗り換えのお客さまはご注意ください。";
                lettering(g,note,25,251,592,21,INK,Font.PLAIN,-1);
            }
        }
        lettering(g,en?"2/2":"1/2",552,330,69,18,INK,Font.PLAIN,1);
    }

    private static String transferNames(Page p,boolean en) {
        return p.connections().stream().map(n->n.name().text(en)).collect(java.util.stream.Collectors.joining("   "));
    }

    private static void transfers(Graphics2D g,Page p) {
        bar(g,"のりかえ案内   Transfer");
        transferList(g,p,140,220);
    }

    private static void transferMark(Graphics2D g,StationTransfers.Entry connection,int x,int y,int size) {
        String code=!connection.mark().isEmpty() ? connection.mark() : switch (connection.name().ja()) {
            case "京浜東北線","京浜東北・根岸線" -> "JK";
            case "中央線","中央線快速","中央線快速電車" -> "JC";
            case "山手線" -> "JY";
            case "千代田線","東京メトロ千代田線" -> "C";
            case "銀座線","東京メトロ銀座線" -> "G";
            case "日暮里・舎人ライナー" -> "NT";
            default -> "";
        };
        int color=connection.color()>=0 ? connection.color() : switch(code) {
            case "JK" -> 0x00a8dc;
            case "JC" -> 0xee631f;
            case "JY" -> 0x83ba26;
            case "C" -> 0x009b71;
            case "G" -> 0xf39800;
            case "NT" -> 0xd44871;
            default -> 0x212e47;
        };
        int r=size/2, mid=x+r;
        if (code.isEmpty()) {
            rect(g,x,y-r,size,size,color);
            shape(g,WHITE,mid-7,y-2,mid+1,y-2,mid-2,y-5,mid+2,y-5,mid+7,y,
                mid+2,y+5,mid-2,y+5,mid+1,y+2,mid-7,y+2);
        } else {
            int border=Math.max(3,size/7);
            if (code.startsWith("J")) {
                rect(g,x,y-r,size,size,color);
                rect(g,x+border,y-r+border,size-2*border,size-2*border,WHITE);
            } else {
                dot(g,mid,y,r,color);
                dot(g,mid,y,r-border,WHITE);
            }
            lettering(g,code,x+border+1,y-size*.21,size-2*border-2,size*.42,INK,Font.BOLD,0);
        }
    }

    private static void transferList(Graphics2D g,Page p,int top,int height) {
        var lines=p.connections();
        boolean compact=height<120;
        int count=Math.min(lines.size(),4),columns=count==1 ? 1 : 2;
        int rows=count<=2 ? 1 : 2, cell=height/rows;
        int width=compact?284:304, size=compact?24:34;
        int ja=compact?18:27, en=compact?12:17;
        for (int k=0;k<count;k++) {
            var entry=lines.get(k);
            var line=entry.name();
            int x=(W-width*columns)/2+k%columns*width, y=top+cell*(k/columns)+cell/2;
            transferMark(g,entry,x,y,size);
            int left=x+size+8;
            int w=width-size-20;
            boolean bilingual=!line.en().isBlank() && !line.ja().equals(line.en());
            lettering(g,line.ja(),left,y-(bilingual?(ja+en+5)/2:ja/2),w,ja,INK,Font.BOLD,-1);
            if (bilingual) lettering(g,line.en(),left,y+(ja-en+5)/2,w,en,0x293141,Font.PLAIN,-1);
        }
    }

    private static void notice(Graphics2D g,boolean en) {
        rect(g,0,110,640,250,0x795483); rect(g,8,118,624,234,WHITE);
        type(g,en?"Priority seats":"優 先 席",45,151,550,81,48,0x644469);
        type(g,en?"Please offer your seat to those in need.":"必要な方に席をおゆずりください",39,236,562,60,29,INK);
    }

    private static void advertisement(Graphics2D g,int ad) {
        var rng=new Random(235);
        if (ad==0) {
            g.setPaint(new GradientPaint(0,0,new Color(0xf3c9cf),300,H,new Color(0xfff7e8)));
            g.fillRect(0,0,W,H);
            g.setColor(new Color(0x795151)); g.setStroke(new BasicStroke(7));
            g.drawArc(255,-300,710,520,174,123);
            for (int k=0;k<150;k++) {
                int x=260+rng.nextInt(415),y=54+(int)(150*Math.sin((x-180)*.004))+rng.nextInt(138)-69;
                g.setColor(new Color(new int[]{0xf2819e,0xfbb2c1,0xffe6eb,0xfff8fd}[k%4]));
                for(int a=0;a<5;a++) g.fillOval(x+(int)(12*Math.cos(a*1.257)),y+(int)(12*Math.sin(a*1.257)),15,15);
            }
            type(g,"春のよりみち",22,28,380,76,51,0x713d53);
            type(g,"桜を見に、電車で。",25,248,355,66,30,0x713d53);
        } else if (ad==1) {
            g.setPaint(new GradientPaint(0,0,new Color(0x32a6db),0,215,new Color(0xf5efe0)));
            g.fillRect(0,0,W,H); g.setColor(new Color(0xfff2b3)); g.fillOval(441,67,113,113);
            rect(g,0,190,W,170,0x147ea2);
            for (int k=0;k<225;k++) rect(g,rng.nextInt(W),192+rng.nextInt(168),rng.nextInt(83)+2,2,k%3==0 ? 0xaeebe6:0x3daabb);
            type(g,"海の見える駅へ",27,23,382,83,48,WHITE);
            type(g,"COASTAL  WEEKEND",29,110,323,38,26,0x164c64);
        } else {
            g.setPaint(new GradientPaint(0,0,new Color(0x122041),0,310,new Color(0xc35671)));
            g.fillRect(0,0,W,H);
            for(int k=0;k<90;k++) rect(g,rng.nextInt(W),rng.nextInt(175),2,2,WHITE);
            for(int x=0;x<W;x+=37) {
                int top=149+rng.nextInt(132);
                rect(g,x,top,36,H-top,0x132341);
                for(int y=top+8;y<H;y+=10) for(int b=0;b<3;b++)
                    if (rng.nextBoolean()) rect(g,x+5+b*10,y,6,4,0xffdb97);
            }
            type(g,"夜景を、車窓から。",47,36,546,88,50,WHITE);
        }
    }
}
