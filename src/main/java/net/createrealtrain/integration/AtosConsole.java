package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.graph.EdgePointType;
import net.createrealtrain.integration.AtosScript.Greeting;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createtraincontrol.announce.audio.Anchor;
import net.createtraincontrol.announce.audio.AudioPackets;
import net.createtraincontrol.announce.audio.ServerAudio;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** Server-authoritative CRT station controller. Preview never addresses a platform channel. */
public final class AtosConsole extends Item {
    private static final String PREVIEW = "crt/atos/preview";
    static Consumer<Open> open = p -> {};
    static Consumer<Result> result = p -> {};

    public AtosConsole(Properties properties) { super(properties); }

    enum Action { SAVE, OFF, PREVIEW, PLAY, STOP }
    record Station(String name, Profile profile) {}
    private static void write(FriendlyByteBuf b, Profile p) {
        b.writeVarInt(p.track());
        b.writeUtf(p.mode(), 16);
        b.writeBoolean(p.numbered());
        b.writeEnum(p.greeting());
        b.writeBoolean(p.shortEnglish());
        b.writeBoolean(p.closeEnglish());
        b.writeBoolean(p.melody());
        b.writeVarInt(p.volume());
        b.writeVarInt(p.range());
        b.writeEnum(p.carOrder());
    }
    private static Profile read(FriendlyByteBuf b) {
        return new Profile(b.readVarInt(), b.readUtf(16), b.readBoolean(), b.readEnum(Greeting.class),
            b.readBoolean(), b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readEnum(AtosScript.CarOrder.class));
    }
    record Open(List<Station> stations) implements CustomPacketPayload {
        static final Type<Open> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "atos_open"));
        static final StreamCodec<FriendlyByteBuf, Open> CODEC = StreamCodec.of((b, msg) -> {
            b.writeVarInt(msg.stations.size());
            for (Station s : msg.stations) {
                b.writeUtf(s.name, 64);
                b.writeBoolean(s.profile != null);
                if (s.profile != null) write(b, s.profile);
            }
        }, b -> {
            int count = b.readVarInt();
            if (count < 0 || count > 512) throw new IllegalArgumentException("Invalid station list");
            var list = new ArrayList<Station>();
            for (int i = 0; i < count; ++i)
                list.add(new Station(b.readUtf(64), b.readBoolean() ? read(b) : null));
            return new Open(List.copyOf(list));
        });
        @Override public Type<Open> type() { return TYPE; }
    }
    record Request(Action action, String station, Profile profile, String cue, String options) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "atos_request"));
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.of((b, msg) -> {
            b.writeEnum(msg.action);
            b.writeUtf(msg.station, 64);
            write(b, msg.profile);
            b.writeUtf(msg.cue, 32);
            b.writeUtf(msg.options, 512);
        }, b -> new Request(b.readEnum(Action.class), b.readUtf(64), read(b), b.readUtf(32), b.readUtf(512)));
        @Override public Type<Request> type() { return TYPE; }
    }
    record Result(boolean ok, String text) implements CustomPacketPayload {
        static final Type<Result> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("create_real_trains", "atos_result"));
        static final StreamCodec<FriendlyByteBuf, Result> CODEC = StreamCodec.of((b, msg) -> {
            b.writeBoolean(msg.ok);
            b.writeUtf(msg.text, 1024);
        }, b -> new Result(b.readBoolean(), b.readUtf(1024)));
        @Override public Type<Result> type() { return TYPE; }
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        var channel = event.registrar("2");
        channel.playToClient(Open.TYPE, Open.CODEC, (p, ctx) -> open.accept(p));
        channel.playToClient(Result.TYPE, Result.CODEC, (p, ctx) -> result.accept(p));
        channel.playToServer(Request.TYPE, Request.CODEC, (p, ctx) -> {
            var player = (ServerPlayer)ctx.player();
            try {
                String text = act(player, p);
                PacketDistributor.sendToPlayer(player, new Result(true, text));
            } catch (IllegalArgumentException e) {
                PacketDistributor.sendToPlayer(player, new Result(false, e.getMessage()));
            }
        });
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        if (user instanceof ServerPlayer player) {
            if (!AudioPackets.mayEdit(player)) {
                player.displayClientMessage(Component.translatable("create_train_controlling_systems.broadcast.permission"), true);
                return InteractionResultHolder.fail(user.getItemInHand(hand));
            }
            record Candidate(String name, double distance) {}
            var all = new ArrayList<Candidate>();
            for (var graph : Create.RAILWAYS.trackNetworks.values()) {
                for (var station : graph.getPoints(EdgePointType.STATION)) {
                    if (station.getBlockEntityPos() != null && station.name.length() <= 64 && !station.name.isBlank()
                            && level.dimension().equals(station.getBlockEntityDimension()))
                        all.add(new Candidate(station.name, station.getBlockEntityPos().distSqr(player.blockPosition())));
                }
            }
            var options = all.stream().sorted(Comparator.comparingDouble(Candidate::distance).thenComparing(Candidate::name))
                .map(Candidate::name).distinct().limit(512).map(n -> new Station(n, AtosPlatform.profile(n))).toList();
            PacketDistributor.sendToPlayer(player, new Open(options));
        }
        return InteractionResultHolder.sidedSuccess(user.getItemInHand(hand), level.isClientSide);
    }

    static List<String> namePreview(net.minecraft.server.MinecraftServer server, String station, Profile profile) {
        var words = net.createtraincontrol.announce.BroadcastRules.wordSnapshot();
        String here = DestinationNames.station(net.createtraincontrol.lcd.train.StationNames.get(server), station).ja();
        var platform = AtosLibrary.station(server, words, profile, here, station);
        var cab = E235PaLibrary.onboardSlots(server, words, new String[]{station,"","","",""});
        String ja = cab.getOrDefault("@ja_A","");
        String en = cab.getOrDefault("@en_A","");
        if (!platform.present() || ja.isEmpty() || en.isEmpty()) return List.of();
        return List.of(platform.ja(), ServerAudio.pause(370), platform.en(), ServerAudio.pause(840),
            ja, ServerAudio.pause(370), en);
    }

    private static String act(ServerPlayer player, Request p) {
        if (p.action == Action.STOP) {
            ServerAudio.stop(List.of(player), PREVIEW);
            return "試聴を停止しました";
        }
        if (!AudioPackets.mayEdit(player) || !player.isHolding(s -> s.getItem() instanceof AtosConsole))
            throw new IllegalArgumentException("設定器と編集権限が必要です");
        var server = player.server;
        boolean preview = p.action == Action.PREVIEW;
        if (!preview && p.station.isBlank()) throw new IllegalArgumentException("駅を選んでください");
        var station = preview ? null : AtosCommands.station(player.createCommandSourceStack(), p.station);
        if (AtosLibrary.size() == 0) throw new IllegalArgumentException("ATOS音声が見つかりません");
        if (p.action == Action.SAVE || p.action == Action.OFF) {
            boolean enable = p.action == Action.SAVE;
            AtosPlatform.configure(server, station.name, enable ? p.profile : null,
                enable ? AtosCommands.script(server, station.name, p.profile, Map.of()) : null);
            return enable ? "駅の自動放送を保存しました" : "ATOSを解除しました";
        }
        if (preview && p.cue.equals("station_voice")) {
            if (p.station.isBlank()) throw new IllegalArgumentException("駅を選んでください");
            AtosCommands.station(player.createCommandSourceStack(), p.station);
            String progress = StationVoices.prioritize(p.station);
            var sequence = namePreview(server, p.station, p.profile);
            if (sequence.isEmpty()) return progress;
            ServerAudio.stop(List.of(player), PREVIEW);
            ServerAudio.playSequence(List.of(player), PREVIEW, sequence, p.profile.volume()/100f, 16, new Anchor.Listener());
            return "ホーム日英 → 車内日英";
        }
        var args = AtosCommands.options(p.options);
        if (args.containsKey("station")) throw new IllegalArgumentException("駅名は上の駅選択で指定してください");
        var profile = AtosTimetable.now(p.profile, server);
        var info = AtosCommands.script(server, p.station, profile, args);
        var parts = AtosScript.compose(p.cue, profile, info);
        if (preview) {
            if (AtosPlatform.seconds(server, parts) > 60) throw new IllegalArgumentException("放送が60秒を超えています");
            var sequence = parts.stream().map(part -> part.audio().isEmpty()
                ? ServerAudio.pause(part.value()) : part.audio()).toList();
            ServerAudio.stop(List.of(player), PREVIEW);
            ServerAudio.playSequence(List.of(player), PREVIEW, sequence, profile.volume() / 100f, 16, new Anchor.Listener());
            return "自分だけに試聴を再生中";
        }
        AtosCommands.announce(server, station, profile, p.cue, parts);
        return "ホームで放送を開始しました";
    }
}
