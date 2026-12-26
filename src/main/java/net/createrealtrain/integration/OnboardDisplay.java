package net.createrealtrain.integration;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

public final class OnboardDisplay {
    private static final int WHITE = 0xFFF6F8F5;
    private static final int INK = 0xFF202722;
    private static final int GREEN = 0xFF549B26;
    private static final int LED_TEXT = 0xFFE5DCFF;
    private static final int LED_GOLD = 0xFFFFE688;
    private static final ResourceLocation FLOWERS = ResourceLocation.fromNamespaceAndPath("create_real_trains", "textures/car/front_flowers.png");

    private OnboardDisplay() {}

    /** Draw at the lower-left picture corner, +X right, +Y up, +Z toward the passenger. */
    public static void render(PoseStack pose, MultiBufferSource buffers, float width, float height, float partialTick,
                              @Nullable CarriageContraptionEntity carriage, int kind, boolean negative) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if ((kind == 9 || kind == 10) && carriage != null && net.createrealtrain.E5.number(carriage.getContraption()) > 0) {
            E5Instruments.render(pose, buffers, width, height, carriage, kind);
            return;
        }
        var car = OnboardClient.car(carriage);
        var state = car == null ? null : car.state;
        if (state!=null && (kind==0 || kind==1 || kind==2 || kind==3)
                && (state.info().supply()==net.createrealtrain.E235Auxiliary.Supply.DARK
                || kind==1 && state.info().supply()==net.createrealtrain.E235Auxiliary.Supply.RESERVE)) {
            pose.pushPose();
            pose.translate(0,height,0);
            pose.scale(width,-height,1);
            rect(pose,buffers,0,0,1,1,0xff111316);
            pose.popPose();
            return;
        }
        if (kind==0 && TrainVision.render(pose,buffers,carriage,state,width,height,negative,false,mc.level.getGameTime())) return;
        if (kind == 1) {
            if (state != null && !car.video.isEmpty() && !state.info().emergency()
                    && (state.info().ad() == 0 || state.info().ad() == MediaLink.VIDEO)
                    && net.createtraincontrol.displayboard.client.BoardVideos.advertisement(
                        pose, buffers, width, height, car.video, mc.level.getGameTime())) {
                return;
            }
            TrainVision.render(pose, buffers, carriage, state, width, height, negative, true, mc.level.getGameTime());
            return;
        }

        pose.pushPose();
        pose.translate(0, height, 0);
        if (flowerPanel(state,kind)) {
            drawFlowers(pose, buffers, width, height, state.flowerMonth(), flowerFrame(mc.level.getGameTime() - state.flowerSince()));
            pose.popPose();
            return;
        }
        if (kind == 2 || kind == 3) {
            float unit = height / 32;
            pose.scale(unit, -unit, 1);
            destinationPanel(pose, buffers, state, mc.level.getGameTime(), Math.round(width / unit), kind == 3);
            pose.popPose();
            return;
        }
        pose.scale(width / 192, -height / 108, 1);
        switch (kind) {
            case 0 -> routePanel(pose, buffers, state, mc.level.getGameTime());
            case 4 -> numberPanel(pose, buffers, carriage);
            case 5,6,7,8 -> seibuPanel(pose,buffers,state,kind,mc.level.getGameTime());
            default -> {
                int slot = kind-16;
                if (state != null && slot >= 0 && slot < state.posters().size())
                    posterPanel(pose,buffers,state.posters().get(slot));
            }
        }
        pose.popPose();
    }

    private static void seibuPanel(PoseStack pose,MultiBufferSource buffers,OnboardSystems.State state,int kind,long time) {
        var terminal=state==null ? new DestinationNames.Name("池袋","Ikebukuro") : state.route().terminal();
        String ja=terminal.ja().isBlank() ? "池袋" : terminal.ja();
        String en=terminal.en().isBlank() && ja.equals("池袋") ? "Ikebukuro" : terminal.en();
        boolean service=DestinationNames.isService(ja);
        String type=service ? ja : "各 停";
        String typeEn=service ? en : "LOCAL";
        rect(pose,buffers,0,0,192,108,0xFF091515);
        if (kind==8) {
            var next=state==null ? terminal : state.route().next();
            if (next.ja().isBlank()) next=terminal;
            boolean english=time%160>=112 && !next.en().isBlank();
            label(pose,buffers,english ? "NEXT" : "次は",8,39,42,2.3f,0xFFFF6740);
            label(pose,buffers,next.text(english),55,29,131,4.7f,0xFFFFA43A);
        } else if (kind==5) {
            rect(pose,buffers,2,4,9,104,0xFF217444);
            label(pose,buffers,type,16,13,161,5.3f,0xFFE6FFF4);
            label(pose,buffers,typeEn,16,76,161,2.9f,0xFFE6FFF4);
        } else if (kind==6) {
            label(pose,buffers,ja,10,8,174,6.3f,0xFFF4FCF6);
            label(pose,buffers,en.toUpperCase(java.util.Locale.ROOT),10,78,174,2.8f,0xFFF4FCF6);
        } else {
            label(pose,buffers,type,6,14,52,4.6f,0xFFDFFFE6);
            label(pose,buffers,typeEn,6,77,52,2.5f,0xFFDFFFE6);
            if (!service) {
                label(pose,buffers,ja,65,12,120,5.3f,0xFFF4FCF6);
                label(pose,buffers,en.toUpperCase(java.util.Locale.ROOT),65,77,120,2.8f,0xFFF4FCF6);
            }
        }
    }

    private static void posterPanel(PoseStack pose, MultiBufferSource buffers, PosterAds.Card card) {
        if (card.map() >= 0) {
            var mc = Minecraft.getInstance();
            var id = new net.minecraft.world.level.saveddata.maps.MapId(card.map());
            var map = mc.level.getMapData(id);
            if (map == null) return;
            rect(pose,buffers,0,0,192,108,0xFFF1EBDD);
            pose.pushPose();
            pose.translate(68,5,.009);
            pose.scale(56f/128,98f/128,1);
            mc.gameRenderer.getMapRenderer().render(pose,buffers,id,map,true,LightTexture.FULL_BRIGHT);
            pose.popPose();
        } else if (!card.text().isBlank()) {
            rect(pose,buffers,0,0,192,108,0xFFF1EBDD);
            rect(pose,buffers,10,19,182,23,0xFF44684F,.002f);
            var lines = card.text().split("\\|",2);
            label(pose,buffers,lines[0],12,lines.length == 1 ? 47 : 37,167,2.2f,INK);
            if (lines.length > 1) label(pose,buffers,lines[1],12,64,167,1.6f,INK);
        }
    }

    private static void routePanel(PoseStack pose, MultiBufferSource buffers, OnboardSystems.State state, long time) {
        if (state!=null && state.info().emergency()) {
            rect(pose,buffers,0,0,192,108,0xffffda1c);
            label(pose,buffers,"急停車します！",21,16,155,2.7f,0xffd91800);
            label(pose,buffers,"お近くの手すりや吊り革に",28,48,142,1.5f,INK);
            label(pose,buffers,"おつかまりください。",39,62,133,1.5f,INK);
            label(pose,buffers,"Emergency stop   Please hold on",24,90,152,1f,INK);
            return;
        }
        if (state!=null && state.info().information().visible((int)(time / 210 % 4))) {
            var screen=state.info().information();
            var bulletin=screen.bulletin();
            boolean english=screen.english(time/70%3==2);
            rect(pose,buffers,0,0,192,108,WHITE);
            rect(pose,buffers,0,0,192,25,INK,.002f);
            label(pose,buffers,"運行情報   Train Information",9,7,174,1.2f,WHITE);
            label(pose,buffers,bulletin.route(state.info().line(english),english),9,37,174,1.7f,INK);
            String title=bulletin.title(english);
            if (!english && bulletin.kind()==ServiceInformation.Kind.DELAY && bulletin.minutes()>0)
                title+="　約"+bulletin.minutes()+"分の遅れ";
            label(pose,buffers,title,9,66,174,2.1f,INK);
            return;
        }
        boolean en = (time / 100) % 2 != 0;
        var route = state == null ? null : state.route();
        boolean atStation = route != null && !route.current().ja().isBlank() && state.speed() < .04;
        String next = route == null ? "" : route.next().text(en);
        String name = atStation ? route.current().text(en) : next;
        rect(pose, buffers, 0, 0, 192, 108, WHITE);
        rect(pose, buffers, 0, 0, 192, 22, INK, .002f);
        int lineColor=0xff000000 | (state==null ? net.createrealtrain.E235Variant.YAMANOTE : state.info().color());
        rect(pose, buffers, 3, 2, 22, 20, lineColor, .004f);
        label(pose, buffers, "i", 10, 6, 7, 1.0f, WHITE);
        label(pose, buffers, state==null ? "" : state.info().line(en), 27, 6, 125, 1.1f, WHITE);
        label(pose, buffers, atStation ? en ? "Now at" : "ただいま" : next.isBlank()
            ? en ? "Train information" : "列車案内" : en ? "Next station" : "次は", 9, 28, 176, 1.1f, INK);
        label(pose, buffers, name.isBlank() ? state==null ? "" : state.info().line(en) : name, 9, 44, 174, 2.4f, INK);
        rect(pose, buffers, 0, 84, 192, 88, lineColor, .002f);
        int count=state==null ? 0 : state.info().stops().size();
        for (int k=0;k<count;k++) {
            int x=count==1 ? 96 : 12+168*k/(count-1);
            rect(pose, buffers, x-3, 81, x+3, 90, INK, .004f);
            rect(pose, buffers, x-1, 83, x+1, 88, WHITE, .006f);
        }
        label(pose, buffers, route==null ? "" : route.terminal().text(en), 9, 95, 164, .86f, INK);
    }

    static boolean flowerPanel(OnboardSystems.State state, int kind) {
        return kind == 2 && state != null && state.flowerMonth() >= 1 && state.flowerMonth() <= 12;
    }

    static int flowerFrame(long elapsedTicks) {
        return (int)(Math.max(0L,elapsedTicks) / 60 % 2);
    }

    private static void drawFlowers(PoseStack pose, MultiBufferSource buffers, float width, float height, int month, int frame) {
        var vertices = buffers.getBuffer(RenderType.text(FLOWERS));
        var matrix = pose.last().pose();
        float left = (frame * 192 + .5f) / 384, right = (frame * 192 + 191.5f) / 384;
        float top = ((month - 1) * 32 + .5f) / 384, bottom = (month * 32 - .5f) / 384;
        vertices.addVertex(matrix,0,-height,0).setColor(-1).setUv(left,bottom).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix,width,-height,0).setColor(-1).setUv(right,bottom).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix,width,0,0).setColor(-1).setUv(right,top).setLight(LightTexture.FULL_BRIGHT);
        vertices.addVertex(matrix,0,0,0).setColor(-1).setUv(left,top).setLight(LightTexture.FULL_BRIGHT);
    }

    static String destinationText(OnboardSystems.State state, long time, boolean side) {
        int page = (int)(time / 80 % (side ? 3 : 2));
        if (state == null || state.route().terminal().ja().isBlank())
            return state==null ? "" : state.info().line();
        if (page == 0 && !state.info().line().isBlank() && !DestinationNames.isService(state.route().terminal().ja()))
            return state.info().line();
        return state.route().terminal().text(page == 2);
    }

    private static void destinationPanel(PoseStack pose, MultiBufferSource buffers, OnboardSystems.State state,
                                         long time, int width, boolean side) {
        int pages = side ? 3 : 2;
        int page = (int)(time/80 % pages);
        String message = destinationText(state,time,side);
        rect(pose,buffers,0,0,width,32,0xFF0A0C15);
        int rgb=state==null ? net.createrealtrain.E235Variant.YAMANOTE : state.info().color();
        for (int row=0;row<3;row++) {
            int shade=net.minecraft.util.FastColor.ARGB32.multiply(rgb|0xff000000,0xff000000|(0x303030+row*0x303030));
            rect(pose,buffers,1,23+row*3,width-1,Math.min(31,26+row*3),shade,.001f);
        }
        if (state == null || state.route().terminal().ja().isBlank() || DestinationNames.isLine(state.route().terminal())
                || page == 0 && !state.info().line().isBlank() && !DestinationNames.isService(state.route().terminal().ja())) {
            if (state==null) return;
            var line=state.info().line().isBlank() ? state.route().terminal() : state.info().lineName();
            if (line.ja().isBlank()) return;
            if (!line.en().isBlank() && !line.ja().equals(line.en())) {
                int split=width*55/100;
                led(pose,buffers,line.ja(),3,1,split-5,30,3.3f,LED_TEXT);
                int space=line.en().lastIndexOf(' ');
                if (space>0) {
                    led(pose,buffers,line.en().substring(0,space),split,3,width-split-3,13,1.65f,LED_TEXT);
                    led(pose,buffers,line.en().substring(space+1),split,16,width-split-3,13,1.65f,LED_TEXT);
                } else led(pose,buffers,line.en(),split,2,width-split-3,28,1.65f,LED_TEXT);
            } else led(pose,buffers,line.ja(),3,1,width-6,30,3f,LED_TEXT);
            return;
        }

        var destination = state.route().terminal();
        boolean service = DestinationNames.isService(destination.ja());
        if (!side) {
            boolean bilingual = !destination.en().isBlank() && !destination.en().equals(destination.ja());
            int split = bilingual ? width/2 : width-2;
            led(pose,buffers,message,2,1,split-4,30,3f,LED_TEXT);
            if (bilingual) {
                int available = width-split-2;
                int top = service ? 1 : 9;
                if (!service) led(pose,buffers,"Bound for",split,0,available,9,1f,LED_GOLD);
                String en = destination.en();
                int space = en.indexOf(" & ");
                if (space < 0 && Minecraft.getInstance().font.width(en)*1.3 > available) {
                    // Keep a long multi-word station or service name together on the same face.
                    int middle = en.length()/2;
                    int before = en.lastIndexOf(' ',middle), after = en.indexOf(' ',middle);
                    space = before < 0 || after >= 0 && after-middle < middle-before ? after : before;
                }
                if (space > 0) {
                    int height = (32-top)/2;
                    led(pose,buffers,en.substring(0,space),split,top,available,height,1.6f,LED_TEXT);
                    led(pose,buffers,en.substring(space+1),split,top+height,available,height,1.6f,LED_TEXT);
                } else {
                    led(pose,buffers,en,split,top,available,31-top,1.8f,LED_TEXT);
                }
            }
            return;
        }
        boolean en = page == 2;
        var next = state.route().next();
        int topHeight = next.ja().isBlank() || service ? 30 : 16;
        boolean bound = en && !service;
        if (bound) led(pose,buffers,"Bound for",3,0,width/3,8,1f,LED_GOLD);
        int top = bound ? 8 : 1;
        int bottom = topHeight == 30 ? 31 : bound ? 19 : 17;
        led(pose,buffers,message,3,top,width-6,bottom-top,2.25f,LED_TEXT);
        if (topHeight < 30) {
            int column = Math.min(41,width/4);
            led(pose,buffers,en ? "Next" : "次は",3,bottom+1,column-5,31-bottom,1.45f,LED_GOLD);
            led(pose,buffers,next.text(en),column,bottom+1,width-column-3,31-bottom,1.6f,LED_TEXT);
        }
    }

    static void led(PoseStack pose,MultiBufferSource buffers,String text,int x,int y,int width,int height,
                            float preferred,int color) {
        var font=Minecraft.getInstance().font;
        if (text.isBlank() || width<=0) return;
        float maxSize=Math.min(preferred,height/(float)font.lineHeight);
        float scale=Math.min(maxSize,width/(float)Math.max(1,font.width(text)));
        label(pose,buffers,text,x+(width-font.width(text)*scale)/2,y+(height-font.lineHeight*scale)/2,
            width,scale,color);
    }

    private static void numberPanel(PoseStack pose, MultiBufferSource buffers, CarriageContraptionEntity carriage) {
        var member = carriage == null ? null : carriage.getCarriage();
        var consist = member == null || member.train == null ? null : member.train.carriages;
        int index = consist == null ? -1 : consist.indexOf(member);
        String number = Integer.toString(index < 0 ? 1 : consist.size() - index);
        rect(pose, buffers, 0, 0, 192, 108, 0xFF71818B);
        // The physical number sticker is square. Undo the LCD's 16:9 coordinates.
        pose.scale(192f/108,1,1);
        float scale = Math.min(10f, 96f / Minecraft.getInstance().font.width(number));
        float x = (108 - Minecraft.getInstance().font.width(number) * scale) / 2;
        label(pose, buffers, number, x, (108-8*scale)/2, 96, scale, WHITE);
    }

    private static void label(PoseStack pose, MultiBufferSource buffers, String text,
                              float x, float y, float maximumWidth, float scale, int color) {
        var font = Minecraft.getInstance().font;
        float fitted = Math.min(scale, maximumWidth / Math.max(1, font.width(text)));
        pose.pushPose();
        pose.translate(x, y, .009);
        pose.scale(fitted, fitted, 1);
        font.drawInBatch(text, 0, 0, color, false, pose.last().pose(), buffers, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }

    static void rect(PoseStack pose, MultiBufferSource buffers, int left, int top, int right, int bottom, int argb) {
        rect(pose, buffers, left, top, right, bottom, argb, 0);
    }

    private static void rect(PoseStack pose, MultiBufferSource buffers, int left, int top, int right, int bottom, int argb, float z) {
        var out = buffers.getBuffer(RenderType.textBackground());
        var matrix = pose.last().pose();
        out.addVertex(matrix, left, bottom, z).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(matrix, right, bottom, z).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(matrix, right, top, z).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
        out.addVertex(matrix, left, top, z).setColor(argb).setLight(LightTexture.FULL_BRIGHT);
    }
}
