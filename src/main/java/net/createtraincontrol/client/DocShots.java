package net.createtraincontrol.client;

import net.createtraincontrol.computer.ControlComputerEntity;
import net.createtraincontrol.power.DevWires;
import net.createrealtrain.E235TestPower;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLayerInfo;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;

/**
 * Explicit -PdocShots=&lt;file.json&gt; fixture for the documentation screenshots. It opens a fresh flat world (or {@code "world"}: a saved one), runs {@code "setup"} commands,
 * then for each entry of {@code "shots"}: runs its commands, places the camera, optionally places server racks ({@code "racks"}),
 * right-clicks a block (or uses the held item),
 * opens a Ponder scene or a JEI recipe, clicks and types into the open screen, waits and saves
 * {@code run/screenshots/<name>.png}. Never installed by ordinary gameplay. Format: docs/screenshots.md.
 * ponytail: commands run without waiting for chunk loads; a shot far from the last one needs a longer "commandWait".
 */
public final class DocShots {
    private static final Logger LOG = LogUtils.getLogger();
    private static JsonObject spec;
    private static List<JsonObject> shots;
    private static int shot = -1, step, wait, delay, ticks, jeiWaits, frame;
    private static boolean started, ready, done;
    private static volatile E235TestPower.PhotoRun stockRun;
    private static CompletableFuture<UUID> customCar;
    private static UUID stagedTrain;
    private static CompletableFuture<Void> customCheck;

    private DocShots() { }

    public static void register() {
        try {
            spec = JsonParser.parseString(Files.readString(Path.of(System.getProperty("createtraincontrol.docShots")))).getAsJsonObject();
        } catch (IOException | RuntimeException e) {
            LOG.error("DOC SHOTS: cannot read {}", System.getProperty("createtraincontrol.docShots"), e);
            return;
        }
        shots = new ArrayList<>();
        for (JsonElement element : spec.getAsJsonArray("shots")) {
            shots.add(element.getAsJsonObject());
        }
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(DocShots::client);
        // Only enabled by an explicit launch of the documentation client.
        if (shots.stream().anyMatch(entry -> entry.has("verticalFov"))) {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.client.event.ViewportEvent.ComputeFov event) -> {
                    if (shot < 0 || shot >= shots.size() || !event.usedConfiguredFov()) return;
                    var lens = shots.get(shot).get("verticalFov");
                    if (lens != null) event.setFOV(Math.clamp(lens.getAsDouble(),4,100));
                });
        }
        if (shots.stream().anyMatch(entry -> entry.has("stockRun"))) {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(
                (net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> {
                    var run = stockRun;
                    if (run != null) run.tick(event.getServer());
                });
        }
    }

    private static boolean showRecipes(ItemStack stack) {
        var runtime = com.simibubi.create.compat.jei.CreateJEI.runtime;
        if (runtime == null) {
            return false;
        }
        runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory()
            .createFocus(mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, mezz.jei.api.constants.VanillaTypes.ITEM_STACK, stack));
        return true;
    }

    private static void run(Minecraft mc, JsonArray commands) {
        if (commands == null || commands.isEmpty()) {
            return;
        }
        var server = mc.getSingleplayerServer();
        List<String> list = new ArrayList<>();
        for (JsonElement command : commands) {
            list.add(command.getAsString());
        }
        server.execute(() -> {
            var source = server.createCommandSourceStack().withPermission(4).withSuppressedOutput();
            for (String command : list) {
                server.getCommands().performPrefixedCommand(source, command);
            }
        });
    }

    private static void client(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) {
            return;
        }
        if (++ticks % 200 == 0) {
            LOG.info("DOC SHOTS: tick {}, screen {}, level {}", ticks, mc.screen == null ? "none" : mc.screen.getClass().getName(), mc.level != null);
        }
        if (mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen) {
            mc.options.onboardAccessibility = false;
            mc.options.save();
            mc.setScreen(new TitleScreen());
            return;
        }
        if (mc.level == null) {
            if (!started && mc.screen instanceof TitleScreen && ++wait > 40) {
                started = true;
                wait = 0;
                mc.options.hideGui = false;
                if (spec.has("world")) {
                    mc.createWorldOpenFlows().openWorld(spec.get("world").getAsString(), () -> {
                        LOG.error("DOC SHOTS: cannot open world {}", spec.get("world").getAsString());
                        mc.stop();
                    });
                } else {
                    // A fresh world every run: the old save kept the last run's dimension and scene (a player left in the_frontier shot black).
                    var old = mc.getLevelSource().getBaseDir().resolve("crt-doc-shots");
                    if (java.nio.file.Files.exists(old)) {
                        try (var paths = java.nio.file.Files.walk(old)) {
                            paths.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                        } catch (java.io.IOException e) {
                            LOG.error("DOC SHOTS: cannot delete the old world", e);
                        }
                    }
                    var settings = new LevelSettings("crt-doc-shots", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                        new GameRules(), WorldDataConfiguration.DEFAULT);
                    mc.createWorldOpenFlows().createFreshLevel("crt-doc-shots", settings, new WorldOptions(1L, false, false),
                        access -> {
                            var dims = access.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions();
                            if (!spec.has("e5Snow") || !spec.get("e5Snow").getAsBoolean()
                                || !(dims.overworld() instanceof FlatLevelSource flat)) return dims;
                            var settingsSnow = flat.settings();
                            var layers = new ArrayList<>(settingsSnow.getLayersInfo());
                            layers.set(layers.size()-1, new FlatLayerInfo(1, Blocks.SNOW_BLOCK));
                            var biome = access.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.SNOWY_PLAINS);
                            var winter = settingsSnow.withBiomeAndLayers(layers, settingsSnow.structureOverrides(), biome);
                            return dims.replaceOverworldGenerator(access, new FlatLevelSource(winter));
                        },
                        mc.screen);
                }
            } else if (started && mc.screen instanceof net.minecraft.client.gui.screens.BackupConfirmScreen backup) {
                for (var child : backup.children()) {
                    if (child instanceof net.minecraft.client.gui.components.Button button
                        && button.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key
                        && key.getKey().contains("backupJoinSkip")) {
                        button.onPress();
                    }
                }
            }
            return;
        }
        if (mc.player == null || mc.getSingleplayerServer() == null) {
            return;
        }
        if (shot >= 0 && shot < shots.size() && spec.has("fixedView") && spec.get("fixedView").getAsBoolean()
                && !spec.has("world") && shots.get(shot).has("camera")) {
            // Make repeated views comparable even if the window gains or loses mouse focus.
            var camera = shots.get(shot).getAsJsonArray("camera");
            mc.player.setYRot(camera.get(3).getAsFloat());
            mc.player.setXRot(camera.get(4).getAsFloat());
        }
        wait++;
        if (!ready) {
            if (wait < 60) {
                return;
            }
            ready = true;
            wait = 0;
            mc.options.hideGui = true;
            var setup = new JsonArray();
            for (String rule : List.of("doDaylightCycle false", "doWeatherCycle false", "doMobSpawning false", "sendCommandFeedback false",
                "announceAdvancements false", "doImmediateRespawn true")) setup.add("gamerule " + rule);
            setup.add("gamemode creative @a");
            setup.add("time set 6000");
            setup.add("weather clear");
            if (spec.has("setup")) {
                setup.addAll(spec.getAsJsonArray("setup"));
            }
            run(mc, setup);
            delay = spec.has("setupWait") ? spec.get("setupWait").getAsInt() : 60;
            return;
        }
        if (wait < delay) {
            return;
        }
        wait = 0;
        delay = 0;
        if (shot < 0 && spec.has("e5Trial") && !spec.has("world")
                && !net.createrealtrain.client.E5Shots.ready(spec.has("e5Slab") && spec.get("e5Slab").getAsBoolean(),
                    spec.has("n700sTrial") && spec.get("n700sTrial").getAsBoolean())) {
            return;
        }
        if (shot < 0 && spec.has("wireRoutes")) {
            var routes = spec.remove("wireRoutes").getAsJsonArray();
            var server = mc.getSingleplayerServer();
            var dimension = mc.level.dimension();
            server.execute(() -> {
                var level = server.getLevel(dimension);
                for (var route : routes) {
                    var v = route.getAsJsonArray();
                    var from = new net.minecraft.core.BlockPos(v.get(0).getAsInt(),v.get(1).getAsInt(),v.get(2).getAsInt());
                    var to = new net.minecraft.core.BlockPos(v.get(3).getAsInt(),v.get(4).getAsInt(),v.get(5).getAsInt());
                    LOG.info("DOC SHOTS: wired {} positions", net.createtraincontrol.power.TrackWiring.connect(level,from,to,null));
                }
            });
            delay = 35;
            return;
        }
        if (shot < 0 || step > 4) {
            if (shot + 1 == shots.size() && spec.has("e5Trial") && spec.get("e5Trial").getAsBoolean()
                && !spec.has("world") && !net.createrealtrain.client.E5Shots.drive(mc, spec.has("e5Snow") && spec.get("e5Snow").getAsBoolean())) {
                return;
            }
            shot++;
            step = 0;
            if (shot >= shots.size()) {
                LOG.info("DOC SHOTS DONE: {} saved", shots.size());
                done = true;
                mc.stop();
                return;
            }
        }
        var current = shots.get(shot);
        switch (step++) {
            case 0 -> {
                if (!current.has("keepScreen")) {
                    mc.setScreen(null);
                }
                mc.options.hideGui = !(current.has("hud") && current.get("hud").getAsBoolean());
                int scale = current.has("guiScale") ? current.get("guiScale").getAsInt() : spec.has("guiScale") ? spec.get("guiScale").getAsInt() : 0;
                if (mc.options.guiScale().get() != scale) {
                    mc.options.guiScale().set(scale);
                    mc.resizeDisplay();
                }
                if (current.has("slot")) {
                    mc.player.getInventory().selected = current.get("slot").getAsInt();
                }
                run(mc, current.getAsJsonArray("commands"));
                // "customCar": [x, y, z] is the track under the central pantograph. Never build in a user's saved world.
                if (current.has("customCar")) {
                    if (spec.has("world")) {
                        LOG.error("DOC SHOTS: customCar requires a fresh documentation world");
                        done = true;
                        mc.stop();
                        return;
                    }
                    var request = current.getAsJsonArray("customCar");
                    var rail = new BlockPos(request.get(0).getAsInt(), request.get(1).getAsInt(), request.get(2).getAsInt());
                    var server = mc.getSingleplayerServer();
                    var dimension = mc.level.dimension();
                    var owner = mc.player.getUUID();
                    customCar = CompletableFuture.supplyAsync(() -> DocTrain.assemble(server.getLevel(dimension), owner, rail), server);
                }
                if (current.has("toggleArm") && current.get("toggleArm").getAsBoolean() &&
                    !spec.has("world") && stagedTrain!=null) {
                    var server=mc.getSingleplayerServer();
                    customCar=CompletableFuture.supplyAsync(() ->
                        DocTrain.switchArm(stagedTrain,server.getPlayerList().getPlayers().getFirst()),server);
                }
                if (current.has("e5Reverse") && spec.has("e5Trial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.roll(current.get("e5Reverse").getAsBoolean());
                }
                if (current.has("e5Stripe") && spec.has("e5Trial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.stripe(current.get("e5Stripe").getAsBoolean());
                }
                if (current.has("e5Cover") && spec.has("e5Trial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.cover(current.get("e5Cover").getAsBoolean());
                }
                if (current.has("impact") && spec.has("e5Trial") && !spec.has("world")) {
                    for (var each : current.getAsJsonArray("impact")) {
                        var hit = each.getAsJsonArray();
                        net.createrealtrain.client.E5Shots.impact(hit.get(0).getAsString(), hit.get(1).getAsDouble(), hit.get(2).getAsDouble());
                    }
                }
                if (current.has("n700sRescue") && spec.has("n700sTrial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.rescue(current.get("n700sRescue").getAsBoolean());
                }
                if (current.has("shinkansenGate") && spec.has("e5Trial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.gate(current.get("shinkansenGate").getAsInt(),
                        current.has("gateStyle") && spec.has("n700sTrial") ? current.get("gateStyle").getAsInt() : -1);
                }
                if (current.has("e5Doors") && spec.has("e5Trial") && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.doors(current.get("e5Doors").getAsBoolean(),
                        spec.has("platformSideOnly") && spec.get("platformSideOnly").getAsBoolean());
                }
                if (current.has("stockCar")) {
                    var request=current.getAsJsonArray("stockCar");
                    var pos=new net.minecraft.core.BlockPos(request.get(0).getAsInt(),request.get(1).getAsInt(),request.get(2).getAsInt());
                    var server=mc.getSingleplayerServer();
                    var dimension=mc.level.dimension();
                    server.execute(()->net.createrealtrain.E235TestPower.photoCar(server.getLevel(dimension),
                        server.getPlayerList().getPlayers().getFirst(),pos,request.get(3).getAsInt()));
                }
                if (current.has("camera")) {
                    var c = current.getAsJsonArray("camera");
                    double x = c.get(0).getAsDouble(), y = c.get(1).getAsDouble(), z = c.get(2).getAsDouble();
                    float yaw = c.get(3).getAsFloat(), pitch = c.get(4).getAsFloat();
                    var server = mc.getSingleplayerServer();
                    server.execute(() -> {
                        var player = server.getPlayerList().getPlayers().getFirst();
                        player.getAbilities().flying = true;
                        player.onUpdateAbilities();
                        player.connection.teleport(x, y, z, yaw, pitch);
                    });
                }
                delay = current.has("commandWait") ? current.get("commandWait").getAsInt() : 10;
            }
            case 1 -> {
                if (current.has("recline") && spec.has("n700sTrial") && !spec.has("world")) {
                    var args = current.getAsJsonArray("recline");
                    net.createrealtrain.client.E5Shots.recline(args.get(0).getAsInt(),args.get(1).getAsInt(),args.get(2).getAsInt());
                }
                if (current.has("e5Baggage") && spec.has("e5Trial") && spec.get("e5Trial").getAsBoolean()
                        && !spec.has("world")) {
                    net.createrealtrain.client.E5Shots.baggage(current.get("e5Baggage").getAsString());
                }
                if (current.has("board")) {
                    board(mc, current.getAsJsonObject("board"));
                }
                if (current.has("racks")) for (JsonElement r : current.getAsJsonArray("racks")) {
                    rack(mc, r.getAsJsonObject());
                }
                if (current.has("use")) {
                    var u = current.getAsJsonArray("use");
                    var pos = new BlockPos(u.get(0).getAsInt(), u.get(1).getAsInt(), u.get(2).getAsInt());
                    var face = u.size() > 3 ? Direction.byName(u.get(3).getAsString()) : Direction.UP;
                    if (current.has("sneak")) {
                        mc.player.setShiftKeyDown(true);
                    }
                    mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(pos).relative(face, .5), face, pos, false));
                    mc.player.setShiftKeyDown(false);
                }
                if (current.has("useItem")) {
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                }
                if (current.has("ponder")) {
                    var p = current.getAsJsonObject("ponder");
                    var ui = net.createmod.ponder.foundation.ui.PonderUI.of(ResourceLocation.parse(p.get("id").getAsString()));
                    mc.setScreen(ui);
                    for (int i = 0; i < (p.has("scene") ? p.get("scene").getAsInt() : 0); i++) {
                        ui.mouseScrolled(0, 0, 0, 1);
                    }
                    if (p.has("time")) {
                        ui.seekToTime(p.get("time").getAsInt());
                    }
                }
                if (current.has("jei")) {
                    var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse(current.get("jei").getAsString()));
                    // JEI starts after the world loads and takes a while on a software renderer: wait for it.
                    if (!showRecipes(new ItemStack(item)) && ++jeiWaits < 120) {
                        step--;
                        delay = 20;
                        return;
                    }
                }
                delay = current.has("openWait") ? current.get("openWait").getAsInt() : 20;
            }
            case 2 -> {
                var screen = mc.screen;
                if (screen != null && current.has("clicks")) {
                    for (JsonElement click : current.getAsJsonArray("clicks")) {
                        var c = click.getAsJsonArray();
                        double x = c.get(0).getAsDouble(), y = c.get(1).getAsDouble();
                        int button = c.size() > 2 ? c.get(2).getAsInt() : 0;
                        screen.mouseClicked(x, y, button);
                        screen.mouseReleased(x, y, button);
                    }
                }
                if (screen != null && current.has("type")) {
                    for (char ch : current.get("type").getAsString().toCharArray()) {
                        screen.charTyped(ch, 0);
                    }
                }
                if (screen != null && current.has("keys")) {
                    for (JsonElement key : current.getAsJsonArray("keys")) {
                        screen.keyPressed(key.getAsInt(), 0, 0);
                    }
                }
                if (mc.screen != null && current.has("scroll")) {
                    // [x, y, wheel steps]: negative scrolls down
                    var w = current.getAsJsonArray("scroll");
                    mc.screen.mouseScrolled(w.get(0).getAsDouble(), w.get(1).getAsDouble(), 0, w.get(2).getAsDouble());
                }
                delay = current.has("wait") ? current.get("wait").getAsInt() : 60;
            }
            case 3 -> {
                if (customCar != null) {
                    if (customCheck == null) customCheck = customCar.thenAcceptAsync(DocTrain::report, mc.getSingleplayerServer());
                    if (!customCheck.isDone()) {
                        step--;
                        return;
                    }
                    try {
                        customCheck.join();
                        stagedTrain=customCar.join();
                    } catch (java.util.concurrent.CompletionException e) {
                        LOG.error("DOC SHOTS: custom carriage failed", e);
                        done = true;
                        mc.stop();
                        return;
                    }
                    customCar = null;
                    customCheck = null;
                }
                // Let weather, camera and chunks settle before rolling. Trigger on wheel travel, not elapsed client ticks.
                if (current.has("stockRun")) {
                    if (stockRun == null) {
                        stockRun = new E235TestPower.PhotoRun(mc.level.dimension(), mc.player.getUUID(),
                            current.get("stockRun").getAsDouble(),
                            current.has("stockSpeed") ? current.get("stockSpeed").getAsDouble() : 14.4);
                    }
                    if (stockRun.failure() != null) {
                        LOG.error("DOC SHOTS: E235 capture aborted: {}", stockRun.failure());
                        done = true;
                        mc.stop();
                        return;
                    }
                    if (!stockRun.ready()) {
                        step--;
                        return;
                    }
                }
                mc.getToasts().clear();
                if (mc.gui != null) {
                    mc.gui.getChat().clearMessages(false);
                }
                delay = 2;
                run(mc, current.getAsJsonArray("captureCommands"));
                if (current.has("contactArc") && current.get("contactArc").getAsBoolean()) {
                    var server = mc.getSingleplayerServer();
                    var dimension = mc.level.dimension();
                    server.execute(() -> net.createtraincontrol.power.RailPower.photoArc(server.getLevel(dimension)));
                    delay = 0;
                }
            }
            default -> {
                String name = current.get("name").getAsString();
                // "frames": n saves n screenshots on consecutive ticks as <name>-00.png and so on, for an animation.
                int frames = current.has("frames") ? current.get("frames").getAsInt() : 1;
                String file = frames > 1 ? String.format("%s-%02d.png", name, frame) : name + ".png";
                Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), message -> { });
                if (++frame < frames) {
                    step--;
                    return;
                }
                frame = 0;
                var run = stockRun;
                if (run != null) {
                    stockRun = null;
                    mc.getSingleplayerServer().execute(run::stop);
                }
                LOG.info("DOC SHOTS: saved {} ({}/{}), screen {}", name, shot + 1, shots.size(),
                    mc.screen == null ? "none" : mc.screen.getClass().getSimpleName());
                if (current.has("e5Baggage") && current.get("e5Baggage").getAsString().startsWith("open")
                        && spec.has("e5Trial") && !spec.has("world")) {
                    if (mc.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen) {
                        mc.player.closeContainer();
                    } else {
                        LOG.error("DOC SHOTS: E5 baggage container did not open");
                    }
                }
                delay = 5;
            }
        }
    }

    /**
     * "racks": [{"pos": [x,y,z], "facing": "north", "clusters": 12, "running": true}] places server racks. pos is the bottom front cell
     * on the right as seen from the front, and facing is the way the front looks. Each rack holds that many clusters .
     * "running" (twelve clusters only) supplies the rear terminal from a test substation and boots the rack.
     */
    private static void rack(Minecraft mc, JsonObject r) {
        var p = r.getAsJsonArray("pos");
        var base = new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt());
        var front = Direction.byName(r.get("facing").getAsString());
        int clusters = r.has("clusters") ? r.get("clusters").getAsInt() : 0;
        boolean running = r.has("running") && r.get("running").getAsBoolean();
        var server = mc.getSingleplayerServer();
        var dimension = mc.level.dimension();
        server.execute(() -> {
            var level = server.getLevel(dimension);
            var player = server.getPlayerList().getPlayers().getFirst();
            if (!net.createtraincontrol.computer.RackStructure.placeCabinet(level, base, front, player)) {
                LOG.error("DOC SHOTS: no room for the rack at {}", base);
                return;
            }
            for (int i = 0; i < clusters; i++) {
                net.createtraincontrol.computer.RackStructure.addCluster(level, base, front, player, true);
            }
            var terminal = net.createtraincontrol.computer.RackStructure.cell(base, front, 0, net.createtraincontrol.computer.RackStructure.REAR_TERMINAL);
            if (running && level.getBlockEntity(terminal) instanceof ControlComputerEntity computer) {
                DevWires.station(level, terminal);
                computer.bootNow();
            }
        });
    }

    /**
     * "board": {"pos": [x,y,z], "size": [w,h], "mode": "logo|home|start|off|image|video|micro", "url": "...", "lines": ["..."]}.
     * A placed board has no FE supply or computer link, so its screen is dark; this shows the client-side preview state
     * (the one the Ponder scenes use) on the formed board at pos, as a powered, running computer would show it.
     */
    private static void board(Minecraft mc, JsonObject b) {
        var p = b.getAsJsonArray("pos");
        var pos = new BlockPos(p.get(0).getAsInt(), p.get(1).getAsInt(), p.get(2).getAsInt());
        int w = b.getAsJsonArray("size").get(0).getAsInt(), h = b.getAsJsonArray("size").get(1).getAsInt();
        if (!(mc.level.getBlockEntity(pos) instanceof net.createtraincontrol.displayboard.DisplayBoardBlockEntity board)) {
            LOG.error("DOC SHOTS: no display board at {}", pos);
            return;
        }
        var url = b.has("url") ? b.get("url").getAsString() : "";
        switch (b.get("mode").getAsString()) {
            case "logo" -> board.previewForPonder(w, h, true);
            case "start" -> board.previewStartMenuForPonder(w, h, 3, 8);
            case "off" -> board.previewComputerOffForPonder(w, h);
            case "image" -> board.previewMediaForPonder(w, h, net.createtraincontrol.displayboard.DisplayBoardBlockEntity.IMAGE, url);
            case "video" -> board.previewMediaForPonder(w, h, net.createtraincontrol.displayboard.DisplayBoardBlockEntity.VIDEO, url);
            case "micro" -> {
                var lines = new ArrayList<net.minecraft.network.chat.Component>();
                if (b.has("lines")) for (JsonElement l : b.getAsJsonArray("lines")) {
                    lines.add(net.minecraft.network.chat.Component.literal(l.getAsString()));
                }
                board.previewMicroForPonder(w, h, lines);
            }
            default -> board.previewComputerForPonder(w, h);
        }
    }
}
