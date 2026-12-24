package net.createrealtrain.integration;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import com.simibubi.create.content.trains.station.GlobalStation;
import net.createrealtrain.integration.AtosScript.Info;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createtraincontrol.announce.BroadcastRule;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class AtosCommands {
    private static final Set<String> KEYS = Set.of("station", "to", "via", "line", "kind", "cars", "time", "delay",
        "name", "no", "second", "stops");
    private AtosCommands() {}

    static void register(RegisterCommandsEvent event) {
        var root = Commands.literal("atos").requires(s -> s.hasPermission(2));
        root.then(Commands.literal("voices").executes(c -> voices(c, false))
            .then(Commands.literal("reload").executes(c -> voices(c, true))));
        for (String operation : new String[]{"set", "play"}) {
            var mode = Commands.argument("mode", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(AtosScript.MODES, b))
                .executes(c -> run(c, operation, ""))
                .then(Commands.argument("options", StringArgumentType.greedyString())
                    .executes(c -> run(c, operation, StringArgumentType.getString(c, "options"))));
            var track = Commands.argument("track", IntegerArgumentType.integer(0, AtosScript.LAST_TRACK)).then(mode);
            if (operation.equals("set")) root.then(Commands.literal("set").then(track));
            else root.then(Commands.literal("play").then(Commands.argument("program", StringArgumentType.word())
                .suggests((c, b) -> SharedSuggestionProvider.suggest(AtosScript.PROGRAMS, b))
                .executes(c -> run(c, "repeat", "")).then(track)));
        }
        for (String operation : new String[]{"off", "status"}) {
            root.then(Commands.literal(operation).executes(c -> run(c, operation, ""))
                .then(Commands.argument("station", StringArgumentType.greedyString())
                    .executes(c -> run(c, operation, StringArgumentType.getString(c, "station")))));
        }
        event.getDispatcher().register(root);
    }

    private static int voices(CommandContext<CommandSourceStack> context, boolean reload) {
        String text = StationVoices.status(reload);
        context.getSource().sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    static Map<String, String> options(String raw) {
        var result = new HashMap<String, String>();
        if (raw.isBlank()) return result;
        for (String token : raw.split("\\|", -1)) {
            int eq = token.indexOf('=');
            String key = eq < 0 ? "station" : token.substring(0, eq).strip();
            String value = token.substring(eq + 1).strip();
            if (!KEYS.contains(key) || value.isEmpty() || result.put(key, value) != null)
                throw new IllegalArgumentException("指定を確認してください　" + token);
        }
        return result;
    }

    static GlobalStation station(CommandSourceStack source, String name) {
        var origin = BlockPos.containing(source.getPosition());
        double best = 64 * 64 + 1;
        GlobalStation selected = null;
        var same = new HashSet<String>();
        var seen = new HashSet<String>();
        for (var graph : Create.RAILWAYS.trackNetworks.values()) {
            for (var stop : graph.getPoints(EdgePointType.STATION)) {
                String key = stop.name.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) same.add(key);
                if (stop.getBlockEntityPos() == null || !source.getLevel().dimension().equals(stop.getBlockEntityDimension()))
                    continue;
                if (!name.isBlank() && !name.equals(stop.name)) continue;
                double distance = stop.getBlockEntityPos().distSqr(origin);
                if (distance < best || !name.isBlank()) {
                    selected = stop;
                    best = distance;
                }
            }
        }
        if (selected == null) throw new IllegalArgumentException(name.isBlank()
            ? "64ブロック以内にCreateの駅がありません。駅名を指定してください" : "駅が見つかりません　" + name);
        if (same.contains(selected.name.toLowerCase(Locale.ROOT)))
            throw new IllegalArgumentException("同名の駅があります。駅ブロックを番線ごとに別名にしてください");
        return selected;
    }

    private static int number(Map<String, String> values, String key) {
        if (!values.containsKey(key)) return 0;
        String value = values.get(key);
        if (!value.matches("[1-9][0-9]?")) throw new IllegalArgumentException(key + " の数値を確認してください");
        return Integer.parseInt(value);
    }

    static Info script(net.minecraft.server.MinecraftServer server, String station, Profile profile, Map<String, String> args) {
        String here = DestinationNames.station(StationNames.get(server), station).ja();
        var info = Info.resolve(server, BroadcastRules.wordSnapshot(), here, station,
            args.getOrDefault("to", ""), args.getOrDefault("via", ""), args.getOrDefault("line", ""),
            args.getOrDefault("kind", ""), number(args, "cars"), args.getOrDefault("time", ""), number(args, "delay"), profile);
        if (args.containsKey("kind") && info.service().isEmpty())
            throw new IllegalArgumentException("種別を確認してください　" + args.get("kind"));
        if (args.containsKey("to") && !info.to().present() || args.containsKey("via") && !info.via().present()
                || args.containsKey("line") && !info.line().present())
            throw new IllegalArgumentException("駅名の合成状況は /atos voices で確認できます。未登録の行先・路線はCTCSの単語辞書に登録してください");
        return info.detail(AtosDetails.request(server, profile, args.getOrDefault("name", ""), number(args, "no"),
            args.getOrDefault("stops", ""), args.getOrDefault("second", "")));
    }

    static void announce(net.minecraft.server.MinecraftServer server, GlobalStation station, Profile profile,
                         String key, java.util.List<net.createtraincontrol.announce.Part> parts) {
        boolean alert = key.equals("emergency") || key.equals("stop_button");
        if (!alert && AtosPlatform.busy(station, server))
            throw new IllegalArgumentException("この駅では放送中です");
        double duration = AtosPlatform.seconds(server, parts);
        if (duration > 60) throw new IllegalArgumentException("放送が60秒を超えています");
        var configured = AtosPlatform.profile(station.name);
        var channel = configured == null ? station.getId() : AtosPlatform.channel(station.name, configured);
        var rule = new BroadcastRule(channel, BroadcastRule.Kind.ARRIVAL, station.name, "", "",
            parts, profile.volume(), profile.range(), BroadcastRule.Trigger.ARRIVAL, 0, false);
        net.createtraincontrol.announce.TrainBroadcasts.rebuildSpeakers(server);
        double played = net.createtraincontrol.announce.TrainBroadcasts.playPlatform(server, station,
            new String[]{"", "", ""}, rule);
        if (played <= 0) throw new IllegalArgumentException("この駅で読み込み済みのCTCSホームスピーカーが見つかりません");
        AtosPlatform.reserve(station, server, duration);
    }

    private static int run(CommandContext<CommandSourceStack> context, String op, String input) {
        var source = context.getSource();
        var server = source.getServer();
        try {
            boolean play = op.equals("play") || op.equals("repeat");
            Map<String, String> args = play ? options(input) : Map.of();
            String request = play ? args.getOrDefault("station", "") : input.strip();
            GlobalStation station = station(source, request);
            String name = station.name;
            Profile configured = AtosPlatform.profile(name);
            Profile profile = configured;
            if (op.equals("status")) {
                String description = profile == null ? "未設定" : profile.track() + "番線 " + profile.mode();
                source.sendSuccess(() -> Component.literal(name + "　" + description), false);
                return 1;
            }
            if (op.equals("off")) {
                AtosPlatform.configure(server, name, null, null);
                source.sendSuccess(() -> Component.literal(name + " のATOS自動放送を解除しました"), true);
                return 1;
            }
            if (!op.equals("repeat")) profile = new Profile(IntegerArgumentType.getInteger(context, "track"),
                StringArgumentType.getString(context, "mode"));
            if (profile == null) throw new IllegalArgumentException("番線と声を指定するか、先に /atos set で設定してください");
            Info info = script(server, name, profile, args);
            if (op.equals("set")) {
                int installed = AtosPlatform.configure(server, name, profile, info);
                String message = name + "　" + profile.track() + "番線 " + profile.mode() + "　自動放送 " + installed
                    + "/5件";
                source.sendSuccess(() -> Component.literal(message), true);
                return installed;
            }
            var key = StringArgumentType.getString(context, "program");
            profile = AtosTimetable.now(profile, server);
            var parts = AtosScript.compose(key, profile, info);
            announce(server, station, profile, key, parts);
            source.sendSuccess(() -> Component.literal(name + "　" + key), false);
            return 1;
        } catch (IllegalArgumentException e) {
            source.sendFailure(Component.literal(e.getMessage()));
            return 0;
        }
    }
}
