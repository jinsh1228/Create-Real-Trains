package net.createrealtrain.integration;

import net.createrealtrain.integration.AtosConsole.Action;
import net.createrealtrain.integration.AtosScript.Greeting;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createtraincontrol.client.ScrollFitScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.HashMap;
import java.util.Map;

/** CTCS scrolling and station speakers, with the JR East script choices kept on a separate controller. */
final class AtosScreen extends ScrollFitScreen {
    private static final int GREEN = 0xffabe25e, TEXT = 0xffeff6f6, MUTED = 0xffa8b9c4;
    private static final String[] TITLES = ("次発予告 次々発予告 接近 接近短縮 到着 停車中 発車 戸閉・日英 発車注意 " +
        "通過 回送 当駅止まり 終着 試運転 臨時 団体 始発 終電 乗り換え 次の停車駅 停車駅 各停区間 直通 経由 両数 グリーン車 全車指定 " +
        "短編成・前 短編成・中央 短編成・後 分割 先発 通過待ち 接続待ち 降車優先 2列整列 3列整列 ホームの隙間 足元注意 離隔注意 " +
        "駆け込み防止 お待ちください 次の電車 発車予告 お知らせ 遅延 運休 番線変更 運転見合わせ 運転再開 安全確認 信号点検 強風 " +
        "緊急注意 非常停止 落とし物 禁煙 歩きスマホ 手荷物 接近チャイム 発車メロディー 戸閉・日本語 朝の挨拶 番線なし予告 朝の予告 英語・各停 英語・快速").split(" ");
    private static final List<String> QUICK = List.of("next", "approach", "pass", "close", "depart", "doors",
        "morning_next", "next_plain", "east_local", "east_rapid", "stops", "arrival");
    private final List<AtosConsole.Station> stations;
    private final Map<String, Profile> saved = new HashMap<>();
    private int station, track, volume, range, page, left, top;
    private boolean male, gates, numbered, compact, closeEn, melody, error, manual;
    private Greeting greeting;
    private AtosScript.CarOrder carOrder;
    private String cue = "close", params = "", status = "";
    private Action pending;

    static void register() {
        AtosConsole.open = msg -> Minecraft.getInstance().setScreen(new AtosScreen(msg));
        AtosConsole.result = msg -> {
            if (Minecraft.getInstance().screen instanceof AtosScreen s) s.receive(msg);
        };
    }

    AtosScreen(AtosConsole.Open open) {
        super(Component.translatable("item.create_real_trains.atos_console"));
        stations = open.stations();
        for (var s : stations) if (s.profile() != null) saved.put(s.name(), s.profile());
        select(0);
    }

    private String name() { return stations.isEmpty() ? "" : stations.get(station).name(); }
    private void select(int step) {
        if (!stations.isEmpty()) station = Math.floorMod(station + step, stations.size());
        var p = saved.getOrDefault(name(), new Profile(1, "female", true, Greeting.AUTO, true, true, true, 90, 32));
        track = p.track();
        male = p.mode().startsWith("male");
        gates = p.gates();
        numbered = p.numbered();
        greeting = p.greeting();
        carOrder = p.carOrder();
        compact = p.shortEnglish();
        closeEn = p.closeEnglish();
        melody = p.melody();
        volume = p.volume();
        range = p.range();
        status = "";
    }

    private Profile profile() {
        return new Profile(track, (male ? "male" : "female") + (gates ? "_gate" : ""), numbered,
            greeting, compact, closeEn, melody, volume, range, carOrder);
    }

    private void send(Action action) {
        if (pending != null) return;
        pending = action;
        PacketDistributor.sendToServer(new AtosConsole.Request(action, name(), profile(), cue,
            action == Action.PREVIEW || action == Action.PLAY ? params : ""));
    }

    private void receive(AtosConsole.Result message) {
        if (message.ok() && pending == Action.SAVE) saved.put(name(), profile());
        if (message.ok() && pending == Action.OFF) saved.remove(name());
        error = !message.ok();
        status = message.text();
        pending = null;
        rebuildWidgets();
    }

    private void choose(String key) {
        cue = key;
        params = switch (key) {
            case "next", "following", "morning_next", "next_plain", "boarding" -> "time=08:30|kind=快速|cars=10";
            case "approach" -> "kind=各駅停車|cars=11";
            case "cars" -> "cars=11";
            case "delay" -> "delay=5";
            default -> "";
        };
    }

    private Button button(int x, int y, int w, String label, Runnable click) {
        return addRenderableWidget(Button.builder(Component.literal(label), b -> {
            if (pending != null) return;
            status = "";
            click.run();
            if (pending == null) rebuildWidgets();
        }).bounds(left + x, top + y, w, 18).build());
    }

    @Override protected int minHeight() { return 238; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() {
        if (minecraft.getConnection() != null)
            PacketDistributor.sendToServer(new AtosConsole.Request(Action.STOP, "", profile(), "", ""));
        super.removed();
    }

    @Override protected void layout() {
        left = width / 2 - 150;
        top = (height - minHeight()) / 2;
        button(0, 22, 20, "<", () -> select(-1)).active = stations.size() > 1;
        button(280, 22, 20, ">", () -> select(1)).active = stations.size() > 1;
        button(0, 43, 147, "駅の自動放送", () -> manual = false).active = manual;
        button(153, 43, 147, "手動放送・試聴", () -> manual = true).active = !manual;
        if (manual) sounds();
        else setup();
        button(163, 209, 81, "CTCS 辞書", () ->
            PacketDistributor.sendToServer(new net.createtraincontrol.announce.BroadcastRules.Request()));
        button(248, 209, 52, "完了", this::onClose);
    }

    private void setup() {
        button(0, 66, 20, "−", () -> track = (track + 23) % 24);
        button(82, 66, 20, "+", () -> track = (track + 1) % 24);
        button(108, 66, 76, male ? "男声" : "女声", () -> male = !male);
        button(190, 66, 110, gates ? "ホームドアあり" : "ホームドアなし", () -> gates = !gates);
        String greet = switch (greeting) {
            case AUTO -> "自動 4〜9時台";
            case MORNING -> "おはよう";
            case STANDARD -> "本日も";
            case NONE -> "なし";
        };
        button(0, 87, 147, "挨拶  " + greet, () -> greeting = Greeting.values()[(greeting.ordinal()+1)%4]);
        button(153, 87, 147, numbered ? "予告  番線あり" : "予告  番線なし", () -> numbered = !numbered);
        button(0, 108, 147, compact ? "接近英語  短文優先" : "接近英語  詳細", () -> compact = !compact);
        button(153, 108, 147, closeEn ? "戸閉  日本語＋英語" : "戸閉  日本語", () -> closeEn = !closeEn);
        button(0, 129, 147, melody ? "発車メロディー  あり" : "発車メロディー  なし", () -> melody = !melody);
        button(153, 129, 72, "駅名試聴", () -> {
            pending = Action.PREVIEW;
            PacketDistributor.sendToServer(new AtosConsole.Request(pending, name(), profile(), "station_voice", ""));
        }).active = !name().isEmpty();
        button(228, 129, 72, "発車試聴", () -> {
            pending = Action.PREVIEW;
            PacketDistributor.sendToServer(new AtosConsole.Request(pending, name(), profile(), "depart", ""));
        });
        button(0, 150, 20, "−", () -> volume = Math.max(1, volume - 5));
        button(127, 150, 20, "+", () -> volume = Math.min(100, volume + 5));
        button(153, 150, 20, "−", () -> range = Math.max(4, range - 4));
        button(280, 150, 20, "+", () -> range = Math.min(128, range + 4));
        String placement = switch (carOrder) {
            case AUTO -> "自動";
            case BEFORE -> "英語の前";
            case AFTER -> "英語の後";
            case OFF -> "なし";
        };
        var orders = AtosScript.CarOrder.values();
        button(0, 170, 300, "接近と男声時刻予告の両数  " + placement,
            () -> carOrder = orders[(carOrder.ordinal()+1) % orders.length]);
        button(0, 190, 147, "この駅に保存", () -> send(Action.SAVE)).active = !name().isEmpty();
        button(153, 190, 147, "この駅のATOSを解除", () -> send(Action.OFF)).active = saved.containsKey(name());
    }

    private void sounds() {
        int pages = 1 + (AtosScript.PROGRAMS.size() + 11) / 12;
        button(0, 64, 20, "<", () -> page = (page + pages - 1) % pages);
        button(280, 64, 20, ">", () -> page = (page + 1) % pages);
        var programs = page == 0 ? QUICK : AtosScript.PROGRAMS;
        for (int i = 0; i < 12; i++) {
            int ix = i + Math.max(0, page - 1) * 12;
            if (ix >= programs.size()) break;
            String k = programs.get(ix);
            button(i % 4 * 76, 85 + i / 4 * 20, 72, TITLES[AtosScript.PROGRAMS.indexOf(k)], () -> choose(k)).active = !cue.equals(k);
        }
        EditBox text = new EditBox(font, left + 1, top + 160, 298, 18, Component.literal("放送の指定"));
        text.setMaxLength(512);
        text.setValue(params);
        text.setHint(Component.literal(switch (cue) {
            case "transfer", "direct" -> "line=路線名";
            case "via" -> "via=経由駅|to=行先";
            case "next_stop", "local_after" -> "to=駅名";
            case "stops" -> "stops=停車駅1,停車駅2,停車駅3";
            case "doors", "close", "depart", "east_rapid", "east_local" -> "番線は「駅の自動放送」で変更";
            default -> "例  kind=快速|to=行先|cars=10";
        }));
        text.setResponder(s -> params = s);
        addRenderableWidget(text);
        button(0, 186, 92, "自分だけ試聴", () -> send(Action.PREVIEW));
        button(96, 186, 80, "試聴停止", () -> send(Action.STOP));
        button(180, 186, 120, "ホーム放送", () -> send(Action.PLAY)).active = !name().isEmpty();
    }

    @Override protected void renderPanel(GuiGraphics g, int mx, int my, float partial) {
        g.fill(left - 7, top + 2, left + 307, top + 235, 0xfa111c25);
        g.fill(left - 7, top + 2, left + 307, top + 5, GREEN);
        g.fill(left + 21, top + 22, left + 279, top + 40, 0xff203441);
        int tab = left + (manual ? 153 : 0);
        g.fill(tab + 1, top + 61, tab + 146, top + 62, GREEN);
    }
    private void center(GuiGraphics g, String s, int x, int y, int color) {
        g.drawCenteredString(font, s, left+x, top+y, color);
    }
    @Override protected void renderLabels(GuiGraphics g, int mx, int my, float partial) {
        g.drawString(font, title, left, top+11, GREEN);
        String tag = saved.containsKey(name()) ? "自動放送 ON" : "未設定";
        g.drawString(font, tag, left + 297 - font.width(tag), top+11, saved.containsKey(name()) ? GREEN : MUTED);
        center(g, name().isEmpty() ? "駅なし  試聴のみ" : (station + 1) + "/" + stations.size() + "   "
            + font.plainSubstrByWidth(name(), 202), 150, 27, TEXT);
        if (!manual) {
            center(g, track + "番線", 51, 71, GREEN);
            center(g, "音量 " + volume + "%", 73, 155, TEXT);
            center(g, "範囲 " + range + " m", 226, 155, TEXT);
        } else {
            center(g, (page == 0 ? "よく使う放送" : "全放送  " + page + " / 6") + "    " + track + "番線  " + (male?"男声":"女声"), 150, 69, TEXT);
            g.drawString(font, TITLES[AtosScript.PROGRAMS.indexOf(cue)] + "    " + cue, left, top+148, GREEN);
        }
        String msg = pending != null ? "送信中" : status.isEmpty() ? "CTCS ホーム用スピーカー" : status;
        g.drawString(font, font.plainSubstrByWidth(msg, 158), left, top+215, status.isEmpty()?MUTED:error?0xffffa38b:GREEN);
    }
}
