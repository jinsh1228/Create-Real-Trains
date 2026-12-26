package net.createrealtrain.integration;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.createrealtrain.E5;
import net.createrealtrain.E5InteriorLayout;
import net.createrealtrain.E5Coupling;
import net.createrealtrain.E5Seats;
import net.createrealtrain.E235Auxiliary;
import net.createtraincontrol.train.MasconNotch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;

import static net.createrealtrain.integration.OnboardDisplay.led;
import static net.createrealtrain.integration.OnboardDisplay.rect;

/** World-space E523/E514 cab and full-colour indicators, fed by CRT's onboard snapshots. */
public final class E5Instruments {
    private static final int WHITE = 0xfff2f4ef, AMBER = 0xffffca46, RED = 0xffff5b43;
    private static final int GREEN = 0xff9df492, BLUE = 0xff81c8ff, SILVER = 0xffb4c0c3;
    private static final int INK = 0xff101718, OFF = 0xff283636, JADE = 0xff007959;
    private static final int WIDTH = 320, HEIGHT = 196;
    private static final LinkedHashMap<Integer, E5Instruments> CABS = new LinkedHashMap<>(4, .75f, true);
    private static BufferedImage scratch;

    private final TrainVision.Panel glass;
    private OnboardSystems.State previous;

    private E5Instruments(int id) {
        glass = TrainVision.Panel.create("e5_cab_" + id, WIDTH * 3, HEIGHT);
    }

    static void clear() {
        var textures = Minecraft.getInstance().getTextureManager();
        CABS.values().forEach(cab -> textures.release(cab.glass.id()));
        CABS.clear();
        scratch = null;
    }

    /** The tray and privacy shell never rotate. The seat slides within the fixed shell. */
    public static void seat(CarriageContraptionEntity entity, PoseStack pose, String name, float partialTick) {
        int index = Integer.parseInt(name, name.lastIndexOf('_') + 1, name.length(), 10);
        float motion = E5Seats.recline(entity, index, partialTick);
        if (motion <= 0) {
            return;
        }
        double z = E5InteriorLayout.first(10) + E5InteriorLayout.pitch(10) * (index / 3);
        pose.translate(0, 0, motion * .253);
        if (name.startsWith("gran_pad_")) {
            return;
        }
        boolean back = name.startsWith("gran_back_");
        double axisZ = z + (back ? -.22 : .31);
        double axisY = back ? 2.77 : 2.69;
        pose.translate(0, axisY, axisZ);
        pose.mulPose(Axis.XP.rotationDegrees((back ? -36.3f : -63f) * motion));
        pose.translate(0, -axisY, -axisZ);
    }

    public static void draw(CarriageContraptionEntity entity, Vec3 eye, PoseStack pose, MultiBufferSource buffers) {
        if (eye.z < -8.93 || eye.distanceToSqr(0, 3.747, -8.845) > 100) {
            return;
        }
        var view = OnboardClient.car(entity);
        var state = view == null ? null : view.state;
        var member = entity.getCarriage();
        if (state == null || state.cab() == null || state.info().supply() == E235Auxiliary.Supply.DARK
                || member == null || member.train == null || E5Coupling.linked(member)) {
            return;
        }
        int id = entity.getId();
        E5Instruments deck = CABS.get(id);
        if (deck == null) {
            deck = CABS.size() < 3 ? new E5Instruments(CABS.size()) : CABS.pollFirstEntry().getValue();
            deck.previous = null;
            CABS.put(id, deck);
        }
        if (deck.previous != state) {
            deck.repaint(state, member.train.carriages.size(), E5.number(entity.getContraption()) == 10);
        }
        // Match the three sloping glass faces in e5_interior.desk.
        for (int i = -1; i <= 1; i++) {
            pose.pushPose();
            pose.translate(i * 1.156, 3.747, -8.845 + Math.abs(i) * .122);
            pose.mulPose(Axis.YP.rotationDegrees(-i * 12f));
            pose.mulPose(Axis.XP.rotationDegrees(-30f));
            TrainVision.quad(pose, buffers, deck.glass, -.485f, -.297f, .485f, .297f,
                (i + 1) / 3f, 0, (i + 2) / 3f, 1, .021f);
            pose.popPose();
        }
    }

    private void repaint(OnboardSystems.State state, int count, boolean reversed) {
        if (scratch == null) {
            scratch = new BufferedImage(6 * WIDTH, 2 * HEIGHT, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D g = TrainVision.graphics(scratch);
        try {
            fill(g, 0, 0, WIDTH * 3, HEIGHT, INK);
            motion(g, state);
            g.translate(WIDTH, 0);
            equipment(g, state.cab());
            g.translate(WIDTH, 0);
            consist(g, state, count, reversed);
        } finally {
            g.dispose();
        }
        TrainVision.upload(scratch, glass.texture());
        previous = state;
    }

    private static void fill(Graphics2D g, int x, int y, int w, int h, int color) {
        g.setColor(new Color(color));
        g.fillRect(x, y, w, h);
    }

    private static void title(Graphics2D g, String text, int x, int y, int width, int height, int color) {
        TrainVision.lettering(g, text, x, y, width, height, color, Font.BOLD, 0);
    }

    private static void lamp(Graphics2D g, String name, int x, int y, int width, boolean lit, int color) {
        fill(g, x, y, width, 24, lit ? color : OFF);
        title(g, name, x + 2, y + 5, width - 4, 14, lit ? INK : SILVER);
    }

    private static void dial(Graphics2D g, int x, int y, int radius, int max, int value, int color, int count) {
        g.setStroke(new BasicStroke(1.5f));
        for (int i = 0; i <= count; i++) {
            double angle = Math.toRadians(135 + 270d * i / count);
            double dx = Math.cos(angle);
            double dy = Math.sin(angle);
            g.setColor(new Color(SILVER));
            g.drawLine(x + (int)(radius * dx), y + (int)(radius * dy),
                x + (int)((radius - 6) * dx), y + (int)((radius - 6) * dy));
            if ((i & 1) == 0) {
                title(g, Integer.toString(max * i / count),
                    x + (int)((radius - 15) * dx) - 12, y + (int)((radius - 15) * dy) - 5, 24, 10, WHITE);
            }
        }
        double angle = Math.toRadians(135 + 270 * Math.clamp((double)value / max, 0, 1));
        g.setColor(new Color(color));
        g.setStroke(new BasicStroke(3f));
        g.drawLine(x, y, x + (int)((radius - 5) * Math.cos(angle)), y + (int)((radius - 5) * Math.sin(angle)));
        g.fillOval(x - 4, y - 4, 8, 8);
    }

    private static void equipment(Graphics2D g, CabReading c) {
        title(g, "架線電圧", 4, 6, 99, 14, SILVER);
        title(g, String.format(Locale.ROOT, "%.1f kV", c.voltage() / 1000d), 4, 28, 99, 20, GREEN);
        title(g, "主回路電流", 4, 62, 99, 14, SILVER);
        title(g, c.amps() + " A", 4, 85, 99, 20, c.amps() < 0 ? BLUE : WHITE);
        title(g, "MR", 109, 7, 96, 14, WHITE);
        title(g, "BC", 214, 7, 96, 14, AMBER);
        dial(g, 157, 68, 46, 1000, c.mr(), WHITE, 10);
        dial(g, 262, 68, 46, 600, c.bc(), AMBER, 6);
        title(g, c.mr() + " kPa", 109, 102, 96, 15, WHITE);
        title(g, c.bc() + " kPa", 214, 102, 96, 15, AMBER);
        lamp(g, "戸閉", 6, 126, 73, c.has(CabReading.LOCKED), GREEN);
        lamp(g, "停車", 84, 126, 73, c.has(CabReading.BERTH), GREEN);
        lamp(g, "自動", 162, 126, 73, c.has(CabReading.ATO), GREEN);
        lamp(g, "定位置", 240, 126, 73, c.has(CabReading.TASC), BLUE);
        lamp(g, "保安", 6, 159, 73, c.has(CabReading.GUARD), GREEN);
        lamp(g, "開放", 84, 159, 73, c.has(CabReading.CUT), AMBER);
        lamp(g, "制動", 162, 159, 73, c.has(CabReading.BRAKING), AMBER);
        lamp(g, "非常", 240, 159, 73, c.notch() == MasconNotch.EMERGENCY, RED);
    }

    // The E5 simulator shows two horizontal tapes. The lower tape magnifies
    // a 30 km/h window. Both are driven by the same signed-distance telemetry.
    private static void tape(Graphics2D g, int y, int from, int to, int[] marks, int step,
                             int speed, int permitted) {
        int left = from == 0 && to == 330 ? 14 : 76;
        int width = WIDTH - 2 * left;
        int actual = Math.clamp(speed - from, 0, to - from) * width / (to - from);
        int target = Math.clamp(permitted - from, 0, to - from) * width / (to - from);
        fill(g, left, y, width, 35, WHITE);
        fill(g, left + 1, y + 1, width - 2, 33, INK);
        if (target > 1) fill(g, left + 1, y + 1, target - 1, 16, BLUE);
        if (actual > 1) fill(g, left + 1, y + 18, actual - 1, 16,
            permitted >= 0 && speed > permitted ? RED : GREEN);
        for (int kmh = from; kmh < to; kmh += step) {
            fill(g, left + (kmh - from) * width / (to - from), y + 20, 1, 15, SILVER);
        }
        for (int kmh : marks) {
            int x = left + (kmh - from) * width / (to - from);
            fill(g, x - 1, y, 2, 35, WHITE);
            int labelWidth = to == 330 ? 21 : 25;
            title(g, Integer.toString(kmh), x - labelWidth / 2, y - 16, labelWidth, 12, WHITE);
        }
    }

    private static void motion(Graphics2D g, OnboardSystems.State s) {
        CabReading c = s.cab();
        int speed = Math.round(Math.abs(s.speed()) * 3.6f);
        boolean guarded = c.has(CabReading.GUARD) && c.pattern() >= 0;
        int permitted = guarded ? Math.min(E5.MAX_KMH, c.pattern()) : -1;
        int color = guarded && speed > permitted ? RED : WHITE;
        tape(g, 26, 0, 330, new int[] {0, 75, 110, 160, 210, 240, 320}, 5, speed, permitted);
        title(g, "km/h", 262, 64, 45, 12, SILVER);
        int lo = Math.clamp((speed / 10 - 1) * 10, 0, 300);
        tape(g, 94, lo, lo + 30, new int[] {lo, lo + 10, lo + 20, lo + 30}, 1, speed, permitted);
        title(g, Integer.toString(speed), 4, 91, 66, 30, color);
        title(g, guarded ? Integer.toString(permitted) : "—", 248, 88, 64, 23, GREEN);
        title(g, "ATC", 248, 114, 64, 15, GREEN);
        lamp(g, "本線 ATC", 8, 148, 74, guarded, GREEN);
        lamp(g, "信号待ち", 88, 148, 78, c.has(CabReading.STOP), RED);
        lamp(g, c.has(CabReading.ACTIVE) ? "運転" : "後部", 172, 148, 63, c.has(CabReading.ACTIVE), GREEN);
        title(g, MasconNotch.label(c.notch()), 240, 147, 71, 25, c.notch() < 0 ? AMBER : BLUE);
    }

    private static void consist(Graphics2D g, OnboardSystems.State s, int count, boolean reversed) {
        CabReading c = s.cab();
        fill(g, 4, 5, 312, 25, 0xff27435e);
        title(g, "E5   車両モニタ", 8, 10, 168, 15, WHITE);
        int minute = s.info().minutes();
        title(g, String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60), 206, 10, 102, 15, WHITE);
        for (int i = 0; i < count; i++) {
            int vehicle = reversed ? count - i - 1 : i;
            int span = count > 10 ? 300 : 308;
            int x = 6 + span * i / count;
            if (count > 10 && i >= (reversed ? count - 10 : 10)) x += 8;
            int w = span / count - 2;
            boolean open = (c.open() & (1 << vehicle)) != 0;
            int effort = c.driveAt(vehicle);
            fill(g, x, 45, w, 29, open ? AMBER : 0xffdbdad0);
            title(g, Integer.toString(vehicle % 10 + 1), x, 52, w, 14, INK);
            fill(g, x, 76, w, 6, effort > 0 ? GREEN : effort < 0 ? BLUE : OFF);
        }
        title(g, "次駅", 6, 96, 66, 13, SILVER);
        title(g, s.route().next().ja(), 82, 93, 230, 19, WHITE);
        title(g, "残距離", 6, 127, 66, 13, SILVER);
        title(g, c.remaining() < 0 ? "—" : c.remaining() + " m", 82, 123, 230, 21, BLUE);
        title(g, "行先", 6, 164, 66, 13, SILVER);
        title(g, s.route().terminal().ja(), 82, 160, 230, 21, GREEN);
    }

    // World-defined station names (including English) always take precedence.
    private static final Map<String, String> STATIONS = Map.ofEntries(
        Map.entry("大宮", "Omiya"), Map.entry("小山", "Oyama"), Map.entry("宇都宮", "Utsunomiya"),
        Map.entry("那須塩原", "Nasu-Shiobara"), Map.entry("新白河", "Shin-Shirakawa"),
        Map.entry("郡山", "Koriyama"), Map.entry("福島", "Fukushima"), Map.entry("白石蔵王", "Shiroishi-Zao"),
        Map.entry("仙台", "Sendai"), Map.entry("古川", "Furukawa"), Map.entry("くりこま高原", "Kurikoma-Kogen"),
        Map.entry("一ノ関", "Ichinoseki"), Map.entry("水沢江刺", "Mizusawa-Esashi"), Map.entry("北上", "Kitakami"),
        Map.entry("新花巻", "Shin-Hanamaki"), Map.entry("盛岡", "Morioka"), Map.entry("いわて沼宮内", "Iwate-Numakunai"),
        Map.entry("二戸", "Ninohe"), Map.entry("八戸", "Hachinohe"), Map.entry("七戸十和田", "Shichinohe-Towada"),
        Map.entry("新青森", "Shin-Aomori"), Map.entry("奥津軽いまべつ", "Okutsugaru-Imabetsu"),
        Map.entry("木古内", "Kikonai"), Map.entry("新函館北斗", "Shin-Hakodate-Hokuto"));

    static String station(DestinationNames.Name name, boolean english) {
        if (english && name.en().isBlank()) {
            return STATIONS.getOrDefault(name.ja(), name.ja());
        }
        return name.text(english);
    }

    static String service(String name, boolean english) {
        String plain = name.startsWith("E5 ") ? name.substring(3) : name;
        if (!english) {
            return plain;
        }
        return plain.replace("はやぶさ", "HAYABUSA ").replace("やまびこ", "YAMABIKO ")
            .replace("なすの", "NASUNO ").replace("はやて", "HAYATE ").replace("号", "").strip();
    }

    static String category(String name, int car, boolean english) {
        if (car == 10) {
            return english ? "GranClass" : "グランクラス";
        }
        if (car == 9) {
            return english ? "Green Car" : "グリーン車";
        }
        if (name.contains("やまびこ") && car <= 5 || name.contains("なすの")) {
            return english ? "Non-reserved" : "自由席";
        }
        if (name.contains("はやぶさ") || name.contains("はやて") || name.contains("やまびこ")) {
            return english ? "Reserved" : "指定席";
        }
        return english ? "Ordinary" : "普通車";
    }

    static String side(String side, boolean english) {
        return switch (side) {
            case "left" -> english ? "Doors on left" : "左側のドア";
            case "right" -> english ? "Doors on right" : "右側のドア";
            case "both" -> english ? "Both sides" : "両側のドア";
            default -> "";
        };
    }

    static void render(PoseStack pose, MultiBufferSource out, float width, float height,
                       CarriageContraptionEntity entity, int kind) {
        var car = OnboardClient.car(entity);
        var state = car == null ? null : car.state;
        if (state == null || state.info().supply() == E235Auxiliary.Supply.DARK) {
            return;
        }
        long age = Math.max(0, entity.level().getGameTime() - state.info().displaySince());
        boolean english = age / 65 % 2 != 0;
        boolean side = kind == 10;
        int pixels = side ? 160 : 296;
        pose.pushPose();
        pose.translate(0, height, 0);
        pose.scale(width / pixels, -height / 32, 1);
        rect(pose, out, 0, 0, pixels, 32, 0xff0a1111);
        if (side) {
            outside(pose, out, state, E5.number(entity.getContraption()), english, age);
        } else {
            saloon(pose, out, state, english, age);
        }
        pose.popPose();
    }

    private static void outside(PoseStack pose, MultiBufferSource out, OnboardSystems.State s,
                                int number, boolean english, long age) {
        var terminal = s.route().terminal();
        String route = station(terminal, english);
        if (DestinationNames.isService(terminal.ja())) {
            led(pose, out, route, 3, 2, 154, 28, 3f, WHITE);
            return;
        }
        String train = s.info().service().isBlank() ? s.info().line() : s.info().service();
        String name = service(train, english);
        String next = station(s.route().next(), english);
        // Reserve one row for stopping information, just as on the side LED.
        boolean stops = age / 130 % 2 == 1 && !next.isBlank();
        rect(pose, out, 1, 1, 67, 16, JADE);
        led(pose, out, name, 2, 1, 64, 15, 1.55f, WHITE);
        if (stops) {
            led(pose, out, english ? "Next" : "次は", 3, 18, 32, 13, 1.33f, AMBER);
            led(pose, out, next, 36, 18, 121, 13, 1.38f, WHITE);
        } else {
            led(pose, out, category(train, number, english), 2, 17, 64, 14, 1.44f, WHITE);
        }
        led(pose, out, route, 70, 1, 87, stops ? 15 : 30, stops ? 1.5f : 2.85f, WHITE);
    }

    private static void saloon(PoseStack pose, MultiBufferSource out, OnboardSystems.State s,
                               boolean english, long age) {
        var info = s.info();
        if (info.emergency()) {
            led(pose, out, english ? "Emergency stop. Please hold on." : "急停車します　つかまってください",
                3, 1, 290, 30, 2.78f, RED);
            return;
        }
        if (info.supply() == E235Auxiliary.Supply.RESERVE) {
            led(pose, out, english ? "Running on backup power" : "予備電源で動作中", 3, 1, 290, 30, 2.65f, AMBER);
            return;
        }
        boolean stopped = s.speed() < .04 && !s.route().current().ja().isBlank();
        String focus = station(stopped ? s.route().current() : s.route().next(), english);
        String doors = stopped || info.approaching() ? side(info.side(), english) : "";
        if (focus.isBlank() || !stopped && !info.approaching() && age / 130 % 3 == 1) {
            var terminal = s.route().terminal();
            String train = service(info.service().isBlank() ? info.line() : info.service(), english);
            String name = station(terminal, english);
            if (name.isBlank() || DestinationNames.isService(terminal.ja())) {
                led(pose, out, name.isBlank() ? train : name, 2, 2, 292, 28, 2.8f, WHITE);
            } else {
                led(pose, out, train, 2, 2, 104, 28, 2.65f, GREEN);
                led(pose, out, english ? "for " + name : name + " 行", 110, 2, 184, 28, 2.78f, WHITE);
            }
            return;
        }
        if (!stopped && !info.approaching() && age / 130 % 3 == 2 && !info.transfers().isEmpty()) {
            led(pose, out, english ? "Transfer" : "お乗換え", 2, 2, 86, 28, 2.55f, AMBER);
            int index = (int)(age / 390 % info.transfers().size());
            led(pose, out, info.transfers().get(index).text(english), 92, 2, 200, 28, 2.77f, WHITE);
            return;
        }
        String prefix = stopped ? english ? "Now at" : "ただいま"
            : info.approaching() ? english ? "Soon" : "まもなく" : english ? "Next" : "次は";
        led(pose, out, prefix, 2, 2, 75, 28, 2.56f, AMBER);
        led(pose, out, focus, 80, 2, doors.isBlank() ? 212 : 117, 28, 2.85f, WHITE);
        if (!doors.isBlank()) {
            led(pose, out, doors, 201, 2, 93, 28, 2.42f, GREEN);
        }
    }
}