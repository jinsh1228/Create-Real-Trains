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
import java.util.UUID;
import net.createrealtrain.E5;
import net.createrealtrain.N700S;
import net.createrealtrain.Shinkansen;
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

/** World-space E5 and N700S cabs and full-colour indicators, fed by CRT's onboard snapshots. */
public final class E5Instruments {
    private static final int WHITE = 0xfff2f4ef, AMBER = 0xffffca46, RED = 0xffff5b43;
    private static final int GREEN = 0xff9df492, BLUE = 0xff81c8ff, SILVER = 0xffb4c0c3;
    private static final int INK = 0xff101718, OFF = 0xff283636, JADE = 0xff007959;
    private static final int YELLOW = 0xffffe42c, CYAN = 0xff70dfff, LIME = 0xffb8f24a;
    private static final int[] MAIN_MARKS = {0, 75, 110, 160, 210, 240, 320};
    private static final int[] FINE_MARKS = {300, 310, 320, 330};
    private static final int WIDTH = 320, HEIGHT = 196;
    private static final LinkedHashMap<Integer, E5Instruments> CABS = new LinkedHashMap<>(4, .75f, true);
    private static BufferedImage scratch;

    private final TrainVision.Panel glass;
    private OnboardSystems.State previous;
    private UUID vehicle;
    private final java.util.ArrayDeque<Sample> history = new java.util.ArrayDeque<>();
    private record Sample(long tick, float speed, int target) {}

    private E5Instruments(int id) {
        glass = TrainVision.Panel.create("e5_cab_" + id, WIDTH * 3, HEIGHT);
    }

    static void clear() {
        ShinkansenSign.clear();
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
        int key = Shinkansen.number(entity.getContraption());
        boolean j = Shinkansen.n700(key);
        double y = j ? 3.834 : 3.747, z = j ? -16.92 : -8.845;
        if (eye.z < z - .085 || eye.distanceToSqr(0, y, z) > 100) {
            return;
        }
        var view = OnboardClient.car(entity);
        var state = view == null ? null : view.state;
        // The watch is mechanical. It keeps showing the railway clock when traction power drops.
        if (j && eye.distanceToSqr(0, y, z) < 25) {
            int minutes = state == null
                ? (int) (Math.floorMod(entity.level().getDayTime() + 6000, 24000L) * 3 / 50)
                : state.info().minutes();
            needles(pose, buffers, minutes, state == null ? null : state.cab());
        }
        var member = entity.getCarriage();
        if (state == null || state.cab() == null || state.info().supply() == E235Auxiliary.Supply.DARK
                || member == null || member.train == null || E5Coupling.linked(member)) {
            return;
        }
        int id = entity.getId();
        E5Instruments deck = CABS.get(id);
        if (deck == null) {
            deck = CABS.size() < 3 ? new E5Instruments(CABS.size()) : CABS.pollFirstEntry().getValue();
            CABS.put(id, deck);
        }
        if (!entity.getUUID().equals(deck.vehicle)) {
            deck.previous = null;
            deck.vehicle = entity.getUUID();
            deck.history.clear();
        }
        if (deck.previous != state) {
            int count = member.train.carriages.size();
            int limit = E5.MAX_KMH;
            if (j) {
                limit = state.cab().has(CabReading.SANYO) ? N700S.SANYO_KMH : N700S.TOKAIDO_KMH;
                if (state.cab().has(CabReading.LOW_SPEED))
                    limit = count > E5Coupling.J_UNIT ? E5Coupling.J_RESCUE_KMH : N700S.BATTERY_KMH;
            }
            deck.repaint(state, view.lastState, count, Shinkansen.last(key), j, limit);
        }
        // Match the three sloping glass faces in e5_interior.desk.
        for (int i = -1; i <= 1; i++) {
            pose.pushPose();
            if (j) pose.scale(.81f,1,1);
            pose.translate(i * 1.156, y, z + Math.abs(i) * .122);
            pose.mulPose(Axis.YP.rotationDegrees(-i * 12f));
            pose.mulPose(Axis.XP.rotationDegrees(-30f));
            TrainVision.quad(pose, buffers, deck.glass, -.485f, -.297f, .485f, .297f,
                (i + 1) / 3f, 0, (i + 2) / 3f, 1, .021f);
            pose.popPose();
        }
    }

    /** Separate hands on the vertical dial planes in n700s_cab.round_gauges, ahead of the decals. */
    private static void needles(PoseStack pose, MultiBufferSource buffers, int minute, CabReading pressure) {
        pose.pushPose();
        pose.scale(.81f, 1, 1);
        hand(pose, buffers, .557, 3.737, -16.810, .054f, N700SDials.hour(minute), 23, 3, 0xff24292e);
        hand(pose, buffers, .557, 3.737, -16.809, .054f, N700SDials.minute(minute), 35, 2, 0xff24292e);
        if (pressure != null) {
            hand(pose, buffers, -1.735, 3.77, -16.475, .087f, N700SDials.pressure(pressure.mr()), 36, 2, WHITE);
            hand(pose, buffers, -1.735, 3.77, -16.474, .087f, N700SDials.pressure(pressure.bc()), 29, 2, RED);
        }
        pose.popPose();
    }

    private static void hand(PoseStack pose, MultiBufferSource buffers, double x, double y, double z, float radius,
                             float degrees, int length, int width, int color) {
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(Axis.ZN.rotationDegrees(degrees));
        pose.scale(radius / 48, -radius / 48, 1);
        rect(pose, buffers, -width, -length, width, 5, color);
        pose.popPose();
    }

    private void repaint(OnboardSystems.State state, long tick, int count, boolean reversed, boolean j, int limit) {
        if (scratch == null) {
            scratch = new BufferedImage(6 * WIDTH, 2 * HEIGHT, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D g = TrainVision.graphics(scratch);
        try {
            fill(g, 0, 0, WIDTH * 3, HEIGHT, INK);
            if (j) {
                jEquipment(g, state.cab());
                g.translate(WIDTH, 0);
                jSpeed(g, state, limit);
            } else {
                motion(g, state, limit);
                g.translate(WIDTH, 0);
                equipment(g, state.cab());
            }
            g.translate(WIDTH, 0);
            if (j) graph(g, state, limit, tick);
            consist(g, state, count, reversed, j, limit);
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
        indicators(g, c);
    }

    private static void indicators(Graphics2D g, CabReading c) {
        lamp(g, "戸閉", 6, 126, 73, c.has(CabReading.LOCKED), GREEN);
        lamp(g, "停車", 84, 126, 73, c.has(CabReading.BERTH), GREEN);
        lamp(g, "自動", 162, 126, 73, c.has(CabReading.ATO), GREEN);
        lamp(g, "定位置", 240, 126, 73, c.has(CabReading.TASC), BLUE);
        lamp(g, "保安", 6, 159, 73, c.has(CabReading.GUARD), GREEN);
        lamp(g, "開放", 84, 159, 73, c.has(CabReading.CUT), AMBER);
        lamp(g, "制動", 162, 159, 73, c.has(CabReading.BRAKING), AMBER);
        lamp(g, "非常", 240, 159, 73, c.notch() == MasconNotch.EMERGENCY, RED);
    }

    private static void jEquipment(Graphics2D g, CabReading c) {
        fill(g, 0, 0, WIDTH, HEIGHT, 0xff070e15);
        title(g, "架線電圧", 4, 8, 119, 14, SILVER);
        title(g, String.format(Locale.ROOT, "%.1f kV", c.voltage() / 1000d), 4, 30, 119, 20, GREEN);
        title(g, "主回路電流", 4, 66, 119, 14, SILVER);
        title(g, c.amps() + " A", 4, 89, 119, 20, c.amps() < 0 ? BLUE : WHITE);
        pressure(g, 130, "MR", c.mr(), 1000, CYAN);
        pressure(g, 226, "BC", c.bc(), 600, AMBER);
        indicators(g, c);
    }

    private static void pressure(Graphics2D g, int x, String name, int value, int maximum, int color) {
        title(g, name, x, 4, 88, 12, color);
        fill(g, x + 11, 21, 18, 78, SILVER);
        fill(g, x + 12, 22, 16, 76, OFF);
        int n = Math.clamp(value, 0, maximum) * 76 / maximum;
        fill(g, x + 13, 98 - n, 14, n, color);
        for (int k = 0; k <= maximum; k += 100) {
            int y = 98 - k * 76 / maximum;
            boolean major = k % 200 == 0;
            fill(g, x + 30, y, major ? 10 : 5, 1, WHITE);
            if (major) title(g, Integer.toString(k), x + 43, y - 4, 34, 9, SILVER);
        }
        title(g, value + " kPa", x, 106, 88, 12, color);
    }

    // The top scale stops at an unlabelled 330. Only the lower, high-speed inset labels that endpoint.
    private static void tape(Graphics2D g, int y, boolean fine, int speed, int permitted) {
        int left = fine ? 79 : 14;
        int width = WIDTH - 2 * left;
        int from = fine ? 300 : 0;
        int span = 330 - from;
        int actual = Math.clamp(speed - from, 0, span) * width / span;
        int target = Math.clamp(permitted - from, 0, span) * width / span;
        fill(g, left, y, width + 1, 35, WHITE);
        fill(g, left + 1, y + 1, width - 1, 33, INK);
        if (target > 1) fill(g, left + 1, y + 1, target - 1, 16, 0xff3e98f7);
        if (actual > 1) fill(g, left + 1, y + 18, actual - 1, 16, LIME);
        fill(g, left, y + 17, width, 1, SILVER);
        for (int kmh = from; kmh < 330; kmh += fine ? 1 : 5) {
            int x = left + (kmh - from) * width / span;
            int length = kmh % 10 == 0 ? 13 : kmh % 5 == 0 ? 8 : 4;
            fill(g, x, y + 34 - length, 1, length, x < left + actual ? INK : SILVER);
        }
        for (int kmh : fine ? FINE_MARKS : MAIN_MARKS) {
            int x = left + (kmh - from) * width / span;
            fill(g, x, y, 1, 35, WHITE);
            title(g, Integer.toString(kmh), x - 12, y - 16, 24, 12, WHITE);
        }
    }

    /** J formation, central speed screen. The target marker is separate from the actual speed strip. */
    private static void jSpeed(Graphics2D g, OnboardSystems.State s, int limit) {
        var c = s.cab();
        int speed = Math.round(s.speed() * 3.6f);
        boolean guard = c.has(CabReading.GUARD);
        int target = guard && c.pattern() >= 0 ? Math.min(limit, c.pattern()) : limit;
        int signal = speed > target ? RED : LIME;
        fill(g, 0, 0, WIDTH, HEIGHT, 0xff050a0f);
        title(g, "次駅", 4, 6, 40, 12, SILVER);
        title(g, s.route().next().ja(), 48, 5, 153, 15, WHITE);
        title(g, "残距離", 4, 29, 40, 11, SILVER);
        title(g, c.remaining() < 0 ? "—" : c.remaining() + " m", 48, 26, 153, 16, CYAN);
        title(g, "行先", 4, 51, 40, 12, SILVER);
        title(g, s.route().terminal().ja(), 48, 49, 153, 15, WHITE);
        g.setStroke(new BasicStroke(3));
        g.setColor(new Color(signal));
        g.drawOval(241, 6, 66, 66);
        title(g, Integer.toString(target), 246, 26, 56, 26, signal);
        title(g, guard && c.pattern() >= 0 ? "ATC" : "最高", 202, 32, 36, 13, signal);
        final int left = 16, width = 288, y = 98;
        int pointer = left + target * width / 300;
        g.setColor(new Color(WHITE));
        g.fillPolygon(new int[]{pointer - 7, pointer + 7, pointer}, new int[]{77, 77, 87}, 3);
        fill(g, left, y - 8, width, 8, 0xff182433);
        fill(g, left, y - 8, Math.clamp(speed, 0, 300) * width / 300, 8, speed > target ? RED : YELLOW);
        fill(g, left, y, width, 3, CYAN);
        for (int k = 0; k <= 300; k += 5) {
            int x = left + k * width / 300;
            fill(g, x, y + 3, 1, k % 50 == 0 ? 12 : k % 10 == 0 ? 8 : 4, WHITE);
            if (k % 50 == 0) title(g, Integer.toString(k), x - 15, 117, 30, 13, WHITE);
        }
        lamp(g, "戸閉", 9, 139, 59, c.has(CabReading.LOCKED), GREEN);
        lamp(g, "制動", 73, 139, 60, c.has(CabReading.BRAKING), AMBER);
        title(g, MasconNotch.label(c.notch()), 10, 168, 60, 20, c.notch() < 0 ? AMBER : BLUE);
        title(g, c.has(CabReading.STOP) ? "信号待ち" : c.has(CabReading.ACTIVE) ? "運転" : "後部",
            74, 170, 60, 15, c.has(CabReading.STOP) ? RED : SILVER);
        g.setColor(new Color(WHITE));
        g.setStroke(new BasicStroke(2));
        g.drawRect(160, 138, 147, 51);
        title(g, Integer.toString(speed), 166, 145, 86, 37, speed > target ? RED : YELLOW);
        title(g, "km/h", 254, 166, 46, 13, WHITE);
    }

    /** One minute of received samples. Never extrapolate the profile beyond the current time. */
    private void graph(Graphics2D g, OnboardSystems.State state, int limit, long now) {
        if (!history.isEmpty() && now < history.getLast().tick()) history.clear();
        if (!history.isEmpty() && now == history.getLast().tick()) history.removeLast();
        while (!history.isEmpty() && now - history.getFirst().tick() > 1200) history.removeFirst();
        int pattern = state.cab().pattern();
        int target = !state.cab().has(CabReading.GUARD) ? -1 : pattern < 0 ? limit : Math.min(limit, pattern);
        history.addLast(new Sample(now, state.speed() * 3.6f, target));
        fill(g, 0, 0, WIDTH, HEIGHT, 0xff060e19);
        title(g, "速度履歴", 5, 33, 67, 11, WHITE);
        title(g, "km/h", 81, 33, 42, 11, SILVER);
        fill(g, 166, 37, 19, 3, CYAN);
        title(g, "許容", 191, 33, 34, 11, CYAN);
        fill(g, 245, 37, 19, 3, YELLOW);
        title(g, "実速", 269, 33, 36, 11, YELLOW);
        final int left = 35, right = 305, bottom = 114;
        fill(g, left, 51, right - left, 64, 0xff08203c);
        for (int i = 0; i <= 6; i++) {
            int y = bottom - 10 * i;
            fill(g, left, y, right - left, 1, i % 2 == 0 ? 0xff4074a7 : 0xff254971);
            if (i % 2 == 0) title(g, Integer.toString(i * 50), 2, y - 5, 28, 10, WHITE);
        }
        for (int i = 0; i <= 12; i++) {
            int x = left + (right - left) * i / 12;
            fill(g, x, 51, 1, 64, i % 2 == 0 ? 0xff4074a7 : 0xff254971);
        }
        title(g, "−60 s", 15, 119, 40, 10, SILVER);
        title(g, "−30 s", 150, 119, 40, 10, SILVER);
        title(g, "現在", 286, 119, 32, 10, WHITE);
        trace(g, now, true, CYAN);
        trace(g, now, false, YELLOW);
    }

    private void trace(Graphics2D g, long now, boolean target, int color) {
        var line = new java.awt.geom.Path2D.Float();
        long previousTick = now;
        boolean started = false;
        float x = 0, y = 0;
        for (var point : history) {
            float speed = target ? point.target() : point.speed();
            if (speed < 0 || !Float.isFinite(speed)) {
                started = false;
                continue;
            }
            x = 305 - (now - point.tick()) * (270f / 1200f);
            y = 114 - Math.min(speed, 300) * .2f;
            if (started && point.tick() - previousTick <= 15) line.lineTo(x, y);
            else line.moveTo(x, y);
            previousTick = point.tick();
            started = true;
        }
        g.setStroke(new BasicStroke(target ? 2 : 1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(color));
        g.draw(line);
        if (started) g.fillOval(Math.round(x) - 2, Math.round(y) - 2, 5, 5);
    }

    private static void motion(Graphics2D g, OnboardSystems.State s, int limit) {
        CabReading c = s.cab();
        int speed = Math.round(Math.abs(s.speed()) * 3.6f);
        boolean guarded = c.has(CabReading.GUARD);
        // A live system without a more restrictive pattern is bounded by the train's own limit.
        int permitted = !guarded ? -1 : c.pattern() < 0 ? limit : Math.min(limit, c.pattern());
        int color = guarded && speed > permitted ? RED : WHITE;
        tape(g, 26, false, speed, permitted);
        title(g, "km/h", 262, 64, 45, 12, SILVER);
        if (speed >= 300) tape(g, 94, true, speed, permitted);
        title(g, Integer.toString(speed), 4, 91, 66, 30, color);
        title(g, guarded ? Integer.toString(permitted) : "—", 248, 88, 64, 23, GREEN);
        title(g, guarded && c.pattern() < 0 ? "最高" : "ATC", 248, 114, 64, 15, GREEN);
        lamp(g, "本線 ATC", 8, 148, 74, guarded, GREEN);
        lamp(g, "信号待ち", 88, 148, 78, c.has(CabReading.STOP), RED);
        lamp(g, c.has(CabReading.ACTIVE) ? "運転" : "後部", 172, 148, 63, c.has(CabReading.ACTIVE), GREEN);
        title(g, MasconNotch.label(c.notch()), 240, 147, 71, 25, c.notch() < 0 ? AMBER : BLUE);
    }

    private static void consist(Graphics2D g, OnboardSystems.State s, int count, boolean reversed, boolean j, int limit) {
        CabReading c = s.cab();
        fill(g, 4, 5, 312, 25, 0xff27435e);
        title(g, j ? "N700S   " + limit + " km/h" : "E5   車両モニタ", 8, 10, 168, 15, WHITE);
        int minute = s.info().minutes();
        title(g, String.format(Locale.ROOT, "%02d:%02d", minute / 60, minute % 60), 206, 10, 102, 15, WHITE);
        for (int i = 0; i < count; i++) {
            int vehicle = reversed ? count - i - 1 : i;
            boolean pair = j && count > 16;
            int columns = pair ? 16 : count;
            int span = !j && count > 10 ? 300 : 308;
            int x = 6 + span * (pair ? (reversed ? 15 - vehicle % 16 : vehicle % 16) : i) / columns;
            if (!j && count > 10 && i >= (reversed ? count - 10 : 10)) x += 8;
            int w = span / columns - 2;
            boolean open = (c.open() & (1 << vehicle)) != 0;
            int effort = c.driveAt(vehicle);
            int y = pair ? 135 + (reversed == (vehicle < 16) ? 28 : 0) : j ? 145 : 45;
            fill(g, x, y, w, pair ? 20 : 29, open ? AMBER : 0xffdbdad0);
            if (j) {
                int height = vehicle % 16 >= 9 ? 10 : 13;
                title(g, Integer.toString(vehicle%16+1), x+1, y+(pair ? 10 : 14)-height/2, w-2, height, INK);
            } else title(g, Integer.toString(vehicle % 10 + 1), x, 52, w, 14, INK);
            fill(g, x, y+(pair ? 21 : 31), w, pair ? 4 : 6, effort > 0 ? GREEN : effort < 0 ? BLUE : OFF);
        }
        if (j) return; // Its route fields are above the main speed scale.
        title(g, "次駅", 6, 96, 66, 13, SILVER);
        title(g, s.route().next().ja(), 82, 93, 230, 19, WHITE);
        title(g, "残距離", 6, 127, 66, 13, SILVER);
        title(g, c.remaining() < 0 ? "—" : c.remaining() + " m", 82, 123, 230, 21, BLUE);
        title(g, "行先", 6, 164, 66, 13, SILVER);
        title(g, s.route().terminal().ja(), 82, 160, 230, 21, GREEN);
    }

    // World-defined station names (including English) always take precedence.
    private static final Map<String, String> STATIONS = Map.ofEntries(
        Map.entry("東京", "Tokyo"), Map.entry("品川", "Shinagawa"), Map.entry("新横浜", "Shin-Yokohama"),
        Map.entry("小田原", "Odawara"), Map.entry("熱海", "Atami"), Map.entry("三島", "Mishima"),
        Map.entry("新富士", "Shin-Fuji"), Map.entry("静岡", "Shizuoka"), Map.entry("掛川", "Kakegawa"),
        Map.entry("浜松", "Hamamatsu"), Map.entry("豊橋", "Toyohashi"), Map.entry("三河安城", "Mikawa-Anjo"),
        Map.entry("名古屋", "Nagoya"), Map.entry("岐阜羽島", "Gifu-Hashima"), Map.entry("米原", "Maibara"),
        Map.entry("京都", "Kyoto"), Map.entry("新大阪", "Shin-Osaka"), Map.entry("新神戸", "Shin-Kobe"),
        Map.entry("西明石", "Nishi-Akashi"), Map.entry("姫路", "Himeji"), Map.entry("相生", "Aioi"),
        Map.entry("岡山", "Okayama"), Map.entry("新倉敷", "Shin-Kurashiki"), Map.entry("福山", "Fukuyama"),
        Map.entry("新尾道", "Shin-Onomichi"), Map.entry("三原", "Mihara"), Map.entry("東広島", "Higashi-Hiroshima"),
        Map.entry("広島", "Hiroshima"), Map.entry("新岩国", "Shin-Iwakuni"), Map.entry("徳山", "Tokuyama"),
        Map.entry("新山口", "Shin-Yamaguchi"), Map.entry("厚狭", "Asa"), Map.entry("新下関", "Shin-Shimonoseki"),
        Map.entry("小倉", "Kokura"), Map.entry("博多", "Hakata"),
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
        String plain = name.startsWith("N700S ") ? name.substring(6) : name.startsWith("E5 ") ? name.substring(3) : name;
        if (!english) {
            return plain;
        }
        return plain.replace("のぞみ", "NOZOMI ").replace("ひかり", "HIKARI ").replace("こだま", "KODAMA ")
            .replace("はやぶさ", "HAYABUSA ").replace("やまびこ", "YAMABIKO ")
            .replace("なすの", "NASUNO ").replace("はやて", "HAYATE ").replace("号", "").strip();
    }

    static String category(String name, int car, boolean english) {
        if (Shinkansen.n700(car)) {
            int n = Shinkansen.car(car);
            if (N700S.green(n)) return english ? "Green Car" : "グリーン車";
            if (n == 7 && !name.contains("こだま")) return "S Work";
            boolean free = name.contains("ひかり") ? n <= 5 : name.contains("こだま") ? n <= 7 || n >= 13 : n <= 2;
            return english ? (free ? "Non-reserved" : "Reserved") : (free ? "自由席" : "指定席");
        }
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
        if (kind == 10) {
            var info = state.info();
            String train = info.service().isBlank() ? info.line() : info.service();
            outside(train, state.route(), Shinkansen.number(entity.getContraption()), age).render(pose, out, width, height);
            return;
        }
        pose.pushPose();
        pose.translate(0, height, 0);
        pose.scale(width / 296, -height / 32, 1);
        rect(pose, out, 0, 0, 296, 32, 0xff0a1111);
        saloon(pose, out, state, english, age);
        pose.popPose();
    }

    static ShinkansenSign outside(String train, DestinationNames.Route stops, int number, long age) {
        boolean english = age / 65 % 2 != 0;
        String route = station(stops.terminal(), english);
        if (DestinationNames.isService(stops.terminal().ja())) return ShinkansenSign.special(route);
        String next = age / 130 % 2 == 1 ? station(stops.next(), english) : "";
        String lower = next.isBlank() ? category(train, number, english) : english ? "Next" : "次は";
        boolean j = Shinkansen.n700(number);
        boolean nozomi = j && train.contains("のぞみ");
        int band = nozomi ? 0xffffca16 : j ? (train.contains("ひかり") ? 0xffd32235 : 0xff1666ac) : JADE;
        int ink = nozomi ? INK : WHITE;
        return new ShinkansenSign(service(train, english), route, lower, next, band, ink);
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