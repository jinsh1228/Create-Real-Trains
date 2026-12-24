package net.createrealtrain.integration;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.actors.trainControls.ControlsHandler;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createrealtrain.E235Interaction;
import net.createrealtrain.client.CarRenderer;
import net.createrealtrain.E235Layout;
import net.createrealtrain.E235Stock;
import net.minecraft.client.GraphicsStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Opt-in development harness; not part of a published build. */
@EventBusSubscriber(modid = "createrealtrain", value = Dist.CLIENT)
public final class VehicleQa {
    private static final Logger LOG = LoggerFactory.getLogger("E235-QA");
    private static final BlockPos TRACK = new BlockPos(0, -60, 0);
    private static final AtomicReference<String> FAILURE = new AtomicReference<>();
    private static final boolean GEOMETRY_QA = Boolean.getBoolean("createrealtrain.geometryQa");
    private static int phase, ticks, age;
    private static volatile boolean tappedDoor;
    private static int idleLens, peakLens, openingCount, closingCount;
    private static boolean sawDarkInterval;
    private static boolean openingLensLit;
    private static boolean sawLogicalLight;
    private static SoundInstance reversingCar, reversingPlatform;
    private static boolean masconDrawn;
    private static volatile TrialLineQa trialLine;
    private static boolean firstDestinationSeen, secondDestinationSeen;
    private static final SeasonalDisplayQa SEASONAL = new SeasonalDisplayQa();
    private record GlassView(String name, boolean motor, Vec3 eye, Vec3 target) {}
    private static final GlassView[] GLASS_VIEWS = {
        new GlassView("gangway-from-cab-car",false,new Vec3(.03,4.45,15.62),new Vec3(0,4.43,21)),
        new GlassView("gangway-from-motor",true,new Vec3(-.03,4.45,-15.62),new Vec3(0,4.43,-21)),
        new GlassView("saloon-window-outside",false,new Vec3(4.55,4.34,.25),new Vec3(-2.45,4.28,-.45)),
        new GlassView("saloon-window-inside",false,new Vec3(.17,4.34,-.25),new Vec3(2.55,4.34,.12)),
        new GlassView("passenger-window-outside",false,new Vec3(-4.6,4.37,3.87),new Vec3(1.4,4.37,3.87)),
        new GlassView("passenger-window-inside",false,new Vec3(.30,4.37,3.87),new Vec3(-2.53,4.37,3.87)),
        new GlassView("windshield-and-partition",false,new Vec3(-.23,4.44,-20.6),new Vec3(-.23,4.44,-11.2)),
        new GlassView("partition-and-windshield",false,new Vec3(-.24,4.44,-11.43),new Vec3(-.23,4.44,-21)),
        new GlassView("cab-partition-door",false,new Vec3(1.46,4.29,-11.6),new Vec3(1.46,4.29,-16.75)),
        new GlassView("cab-partition-door-reverse",false,new Vec3(1.46,4.29,-15.4),new Vec3(1.46,4.29,-11.5)),
        new GlassView("crew-window-outside",false,new Vec3(4.5,4.44,-14.18),new Vec3(-2.5,4.44,-14.18)),
        new GlassView("crew-window-inside",false,new Vec3(.32,4.44,-14.18),new Vec3(2.55,4.44,-14.18)),
        new GlassView("seat-divider",false,new Vec3(1.9,3.56,-4.05),new Vec3(1.98,3.55,-.15)),
        new GlassView("seat-divider-reverse",false,new Vec3(1.96,3.60,-1.42),new Vec3(1.96,3.56,-4.32)),
        new GlassView("car-to-platform",false,new Vec3(-.74,3.74,3.72),new Vec3(-5.4,3.70,3.92)),
        new GlassView("platform-to-car",false,new Vec3(-5.72,3.69,3.77),new Vec3(2.48,3.79,4.20)),
        new GlassView("drawbar-mounts",false,new Vec3(-4.0,1.05,18.26),new Vec3(0,1.16,18.20))
    };
    private static int glassView;
    private static int graphicsPreset;
    private static GraphicsStatus originalGraphics;
    private static GameType cameraMode;

    @SubscribeEvent
    public static void mascon(RenderGuiLayerEvent.Post event) {
        if (phase == 90 && event.getName().toString().equals("create_train_controlling_systems:mascon")
                && net.createtraincontrol.client.mascon.MasconClient.visible())
            masconDrawn = true;
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("createrealtrain.vehicleQa") || phase < 0) return;
        var mc = Minecraft.getInstance();
        try {
            if (FAILURE.get() != null) throw new IllegalStateException(FAILURE.get());
            if (++age > 6000) throw new IllegalStateException("Timeout in phase " + phase + ", screen=" + mc.screen);
            ticks++;
            if (phase == 0) {
                mc.options.pauseOnLostFocus = false;
                if (mc.screen instanceof TitleScreen && mc.getOverlay() == null && ticks > 30) {
                    LOG.info("E235 QA OpenGL renderer={} vendor={}",
                        org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER),
                        org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VENDOR));
                    advance();
                    mc.createWorldOpenFlows().createFreshLevel("e235-qa-" + System.currentTimeMillis(),
                        new LevelSettings("E235 vehicle QA", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(235L, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), mc.screen);
                }
                return;
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.getOverlay() != null) return;
            if (phase == 1) {
                if (ticks < 40) return;
                var originalState = OnboardSystems.onState;
                OnboardSystems.onState = packet ->
                    originalState.accept(TrainVisionQa.ENABLED ? TrainVisionQa.arrival(packet,mc.level.getGameTime()) : packet);
                mc.options.hideGui = true;
                mc.setScreen(null);
                server(mc, p -> {
                    var level = p.serverLevel();
                    if (!TrainVisionQa.ENABLED) CraftingQa.verify(level);
                    level.setDayTime(6000);
                    level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
                    level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
                    var rail = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.ZO);
                    for (int cz=-7; cz<=7; cz++) level.setChunkForced(0,cz,true);
                    for (int z = -110; z <= 110; z++) level.setBlockAndUpdate(new BlockPos(0, -60, z), rail);
                    p.getInventory().selected = 0;
                    p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(E235Stock.CAR.get()));
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    p.connection.teleport(.5, -58.6, -2.7, 0, 35);
                });
                advance();
                return;
            }
            if (phase == 2) {
                if (ticks < 100 || !mc.player.getMainHandItem().is(E235Stock.CAR.get()) || !AllBlocks.TRACK.has(mc.level.getBlockState(TRACK))) return;
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(TRACK).add(0, .2, 0), Direction.UP, TRACK, false);
                LOG.info("E235 QA ordinary client item use: {}", mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit));
                advance();
                return;
            }
            var entity = mc.level.getEntitiesOfClass(CarriageContraptionEntity.class,
                mc.player.getBoundingBox().inflate(155), car -> E235Layout.isCar(car.getContraption()) && !E235Layout.isCoach(car.getContraption()) && !E235Layout.isReversed(car.getContraption())).stream().findFirst().orElse(null);
            if (phase == 3 && entity == null && ticks > 300) throw new IllegalStateException("Stock item produced no client-side Create carriage");
            if (entity == null) return;
            if (TrainVisionQa.ENABLED && phase==3) {
                if (ticks<=45) return;
                if (TrainVisionQa.visit(mc,entity,ticks-45)) {
                    LOG.info("E235 vision QA PASS");
                    phase=-1;
                    mc.stop();
                }
                return;
            }
            if (phase == 3 && ticks > 45) {
                final int checked = entity.getId();
                server(mc, p -> {
                    var car = (CarriageContraptionEntity) p.serverLevel().getEntity(checked);
                    ConsistQa.verifyShell(p,car);
                    p.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                });
                mc.options.fov().set(31);
                camera(mc, entity, new Vec3(-20, 6, -25), new Vec3(0, 3.15, -5.30));
                advance();
            } else if (phase == 4 && ticks > 35) {
                shoot(mc, "exterior");
                mc.options.fov().set(51);
                camera(mc, entity, new Vec3(-5.5, 4.1, -24), new Vec3(0, 3.55, -16.6));
                phase = 40;
                ticks = 0;
            } else if (phase == 40 && ticks > 30) {
                shoot(mc, "front-quarter");
                mc.options.fov().set(70);
                camera(mc, entity, new Vec3(.22, 4.70, -10.95), new Vec3(0, 4.45, 7));
                phase = 5;
                ticks = 0;
            } else if (phase == 5 && ticks > 35) {
                shoot(mc, "saloon");
                camera(mc, entity, new Vec3(-.25, 4.75, -11.02), new Vec3(-2.30, 5.58, -10.66));
                advance();
            } else if (phase == 6 && ticks > 35) {
                var screen = OnboardClient.car(entity);
                if (screen == null || screen.state == null) {
                    if (ticks > 300) throw new IllegalStateException("Onboard telemetry did not reach the vehicle LCD");
                    return;
                }
                LOG.info("E235 QA onboard telemetry ready for native TrainVision displays");
                shoot(mc, "passenger-displays");
                camera(mc, entity, new Vec3(-5.5, 4.0, -10.66), new Vec3(-2.53, 4, -10.66));
                advance();
            } else if (phase == 7 && ticks > 30) {
                var id = entity.getId();
                server(mc, p -> {
                    var car = (CarriageContraptionEntity) p.serverLevel().getEntity(id);
                    var cell = BlockPos.containing(E235Layout.point(car.getContraption(),-2.53,4,-10.66));
                    boolean used = car.handlePlayerInteraction(p, cell, Direction.WEST, InteractionHand.MAIN_HAND);
                    tappedDoor = used && E235Layout.doorOpen(car.getContraption(), 0);
                });
                advance();
            } else if (phase == 8 && ticks > 80) {
                if (!tappedDoor || !E235Layout.doorOpen(entity.getContraption(), 0)) throw new IllegalStateException("Door click failed");
                if (!SoundQa.ready("car_door_open",1,ticks)) return;
                shoot(mc, "door-open");
                mc.options.fov().set(48);
                // A standing passenger looks up at the underside of the projecting door cover.
                camera(mc,entity,new Vec3(-.74,4.51,-10.66),new Vec3(-2.425,5.278,-10.66));
                phase = 80;
                ticks = 0;
            } else if (phase == 80 && ticks > 30) {
                var baseline = SoundQa.lens(mc);
                idleLens = baseline.redPixels();
                LOG.info("E235 QA idle lamp raw {}",baseline);
                shoot(mc,"door-lamp-idle");
                setDoor(mc,entity.getId(),0,false);
                advance();
            } else if (phase == 81) {
                if (ticks <= 62 && ticks % 2 == 0) {
                    var probe = SoundQa.lens(mc);
                    boolean logical = CarRenderer.passengerLampLit(entity,0,.5f);
                    if (ticks == 4 || ticks == 12 || ticks == 18 || (logical && !sawLogicalLight)) {
                        LOG.info("E235 QA closing lamp tick={} logical={} raw={}",ticks,logical,probe);
                        shoot(mc,"door-lamp-closing-"+ticks);
                    }
                    sawLogicalLight |= logical;
                    int pixels = probe.redPixels();
                    if (pixels > idleLens + 12 && peakLens <= idleLens + 12) shoot(mc,"door-lamp-lit");
                    if (peakLens > idleLens + 12 && pixels <= idleLens + 4) sawDarkInterval = true;
                    peakLens = Math.max(peakLens,pixels);
                }
                if (ticks <= 88) return;
                if (!SoundQa.ready("car_door_close",1,ticks)) return;
                int endLens = SoundQa.redLensPixels(mc);
                if (peakLens <= idleLens + 12 || !sawDarkInterval || endLens > idleLens + 4 || !sawLogicalLight)
                    throw new IllegalStateException("Lamp framebuffer idle/peak/end " + idleLens + "/" + peakLens + "/" + endLens + ", dark pulse=" + sawDarkInterval + ", logical pulse=" + sawLogicalLight);
                LOG.info("E235 QA red door lamp framebuffer idle={} lit={} end={} dark interval={}",idleLens,peakLens,endLens,sawDarkInterval);
                openingCount = SoundQa.count("car_door_open");
                closingCount = SoundQa.count("car_door_close");
                setDoor(mc,entity.getId(),0,true);
                advance();
            } else if (phase == 82) {
                if (ticks % 2 == 0 && SoundQa.redLensPixels(mc) > idleLens + 12) openingLensLit = true;
                if (ticks <= 20) return;
                if (!openingLensLit) throw new IllegalStateException("The opening lamp never illuminated in the framebuffer");
                if (!SoundQa.ready("car_door_open",openingCount+1,ticks)) return;
                if (SoundQa.count("car_door_open") != openingCount+1) throw new IllegalStateException("Missing fresh vehicle opening on reversal test");
                reversingCar = SoundQa.latest("car_door_open");
                if (!mc.getSoundManager().isActive(reversingCar)) throw new IllegalStateException("Vehicle opening ended before reversal");
                setDoor(mc,entity.getId(),0,false);
                advance();
            } else if (phase == 83 && ticks > 18) {
                if (!SoundQa.ready("car_door_close",closingCount+1,ticks)) return;
                if (SoundQa.count("car_door_close") != closingCount+1) throw new IllegalStateException("Vehicle reversal did not play exactly one closing cue");
                SoundQa.requireStopped(mc,reversingCar);
                if (ticks <= 90) return;
                mc.options.fov().set(70);
                camera(mc, entity, new Vec3(.80, 4.68, -15.05), new Vec3(-.70, 3.85, -16.90));
                phase = 9;
                ticks = 0;
            } else if (phase == 9 && ticks > 35) {
                shoot(mc, "cab");
                camera(mc, entity, new Vec3(.8, 4.68, -15.05), new Vec3(-1.07, 3.60, -16.40));
                phase = 91;
                ticks = 0;
            } else if (phase == 91 && ticks > 25) {
                int id = entity.getId();
                server(mc, p -> {
                    var car = (CarriageContraptionEntity)p.serverLevel().getEntity(id);
                    var pos = E235Layout.controlPosition(car.getContraption());
                    if (!car.handlePlayerInteraction(p, pos, Direction.UP, InteractionHand.MAIN_HAND)
                        || !net.createtraincontrol.train.TrainMascon.authorized(p, car, pos))
                        throw new IllegalStateException("Driver could not take the tested E235 controls");
                });
                mc.options.hideGui = false;
                // Xvfb has no window manager to report keyboard focus automatically.
                mc.setWindowActive(true);
                ControlsHandler.startControlling(entity, E235Layout.controlPosition(entity.getContraption()));
                phase = 90;
                ticks = 0;
            } else if (phase == 90 && ticks > 35) {
                if (!masconDrawn || net.createtraincontrol.client.mascon.MasconClient.waiting()) {
                    if (ticks <= 240) return;
                    throw new IllegalStateException("The standard CFS HUD did not render with acknowledged controls: drawn="
                        + masconDrawn + " focus=" + mc.isWindowActive() + " controls=" + ControlsHandler.getControlsPos()
                        + " visible=" + net.createtraincontrol.client.mascon.MasconClient.visible()
                        + " waiting=" + net.createtraincontrol.client.mascon.MasconClient.waiting());
                }
                shoot(mc, "mascon");
                LOG.info("E235 QA live CFS controls acknowledged with the standard CFS HUD");
                net.createtraincontrol.client.mascon.MasconClient.exit();
                mc.options.hideGui = true;
                camera(mc, entity, new Vec3(-9, 4.5, -7), new Vec3(0, 3.1, -3));
                phase = 10;
                ticks = 0;
            } else if (phase == 10) {
                int id = entity.getId();
                if (ticks > 45) {
                    server(mc, p -> {
                        var car = (CarriageContraptionEntity)p.serverLevel().getEntity(id);
                        if (net.createrealtrain.E235Power.energized(car.getCarriage().train))
                            throw new IllegalStateException("The detached cab cannot collect traction power");
                        ConsistQa.attach(p,id,false);
                    });
                    phase = 50;
                    ticks = 0;
                }
            } else if (phase == 50 && ticks > 50) {
                final int id = entity.getId();
                server(mc, p -> ConsistQa.attach(p, id, true));
                advance();
            } else if (phase == 51 && ticks > 60) {
                var consist = entity.getCarriage().train;
                if (consist.carriages.size() != 3 || !consist.doubleEnded) throw new IllegalStateException("Client has incomplete consist");
                final int id = entity.getId();
                server(mc, p -> {
                    var level=p.serverLevel();
                    var lead=(CarriageContraptionEntity)level.getEntity(id);
                    var train=lead.getCarriage().train;
                    var traction=net.createtraincontrol.train.TrainTraction.state(train);
                    if (net.createrealtrain.E235Power.energized(train) || traction == null || !traction.ats
                            || !"mitsubishi_sic".equals(traction.assembly.soundProfile()))
                        throw new IllegalStateException("Expected an unpowered MoHa, CFS SC104/MT79 and an ATS-equipped cab");
                    LOG.info("E235 QA confirmed cold traction, native CFS SC104/MT79 profile and ATS equipment");
                    var battery=net.createrealtrain.E235TestPower.build(level,TRACK,-106,106);
                    level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount()+3,() ->
                        net.createrealtrain.E235TestPower.voltage(level,battery,net.createrealtrain.E235TestPower.LIVE_VOLTAGE)));
                });
                phase = 59;
                ticks = 0;
            } else if (phase == 59 && ticks > 15) {
                var consist = entity.getCarriage().train.carriages;
                boolean allReady = consist.stream().allMatch(carriage -> {
                    var state = OnboardClient.car(carriage.anyAvailableEntity());
                    return state != null && state.state != null;
                });
                if (!allReady) {
                    if (ticks <= 300) return;
                    throw new IllegalStateException("Three-car telemetry did not reach every carriage");
                }
                LOG.info("E235 QA all three carriages received onboard telemetry");
                mc.options.fov().set(62);
                camera(mc, entity, new Vec3(-9, 5.5, -15.2), new Vec3(-2.6, 3.5, -8.5));
                phase = 58;
                ticks = 0;
            } else if (phase == 58 && ticks > 35) {
                final int id = entity.getId();
                server(mc, p -> ConsistQa.install(p, id));
                phase = 52;
                ticks = 0;
            } else if (phase == 52 && ticks > 100) {
                if (!SoundQa.ready("platform_open_wide",1,ticks)) return;
                shoot(mc, "platform-open");
                final int id = entity.getId();
                server(mc, p -> ConsistQa.checkGate(p, id, true));
                phase = 57;
                ticks = 0;
            } else if (phase == 57 && ticks > 130) {
                if (!SoundQa.ready("platform_close_wide",1,ticks)) return;
                final int id = entity.getId();
                server(mc, p -> ConsistQa.checkGate(p,id,false));
                camera(mc,entity,new Vec3(-7,4.65,-4.30),new Vec3(-2.7,3.35,-4.30));
                phase = 60;
                ticks = 0;
            } else if (phase == 60 && ticks > 25) {
                setDoor(mc,entity.getId(),1,true);
                advance();
            } else if (phase == 61 && ticks > 16) {
                if (!SoundQa.ready("platform_open",1,ticks)) return;
                reversingPlatform = SoundQa.latest("platform_open");
                if (!mc.getSoundManager().isActive(reversingPlatform)) throw new IllegalStateException("Platform opening ended before reversal");
                setDoor(mc,entity.getId(),1,false);
                advance();
            } else if (phase == 62 && ticks > 20) {
                if (!SoundQa.ready("platform_close",1,ticks)) return;
                SoundQa.requireStopped(mc,reversingPlatform);
                LOG.info("E235 QA regular and wide platform cues decoded; vehicle and platform reversals stopped their previous OpenAL sources");
                mc.options.fov().set(43);
                camera(mc, entity, new Vec3(83, 19, 5), new Vec3(0, 3.4, 32));
                phase = 53;
                ticks = 0;
            } else if (phase == 53 && ticks > 65) {
                shoot(mc, "formation");
                var motor = mc.level.getEntitiesOfClass(CarriageContraptionEntity.class, entity.getBoundingBox().inflate(100),
                    e -> E235Layout.isCoach(e.getContraption())).stream().findFirst().orElseThrow();
                mc.options.fov().set(68);
                camera(mc, motor, new Vec3(.4, 4.70, -13.3), new Vec3(-.35, 4.30, 3));
                advance();
            } else if (phase == 54 && ticks > 45) {
                shoot(mc, "motor-saloon");
                mc.options.fov().set(65);
                camera(mc,entity,new Vec3(.95,4.65,.10),new Vec3(-2.41,5.59,.30));
                advance();
            } else if (phase == 55 && ticks > 50) {
                shoot(mc, "rack-displays");
                mc.options.fov().set(67);
                cameraMode = mc.gameMode.getPlayerMode();
                server(mc,p -> p.setGameMode(GameType.SPECTATOR));
                glassView = 0;
                glassCamera(mc,entity);
                phase = 550;
                ticks = 0;
            } else if (phase == 550 && ticks >= 14) {
                shoot(mc,"glass-" + GLASS_VIEWS[glassView].name());
                if (++glassView < GLASS_VIEWS.length) {
                    glassCamera(mc,entity);
                    ticks = 0;
                    return;
                }
                camera(mc,entity,new Vec3(-5.72,3.69,3.77),new Vec3(2.48,3.79,4.20));
                originalGraphics = mc.options.graphicsMode().get();
                graphicsPreset = 0;
                graphics(mc, GraphicsStatus.values()[graphicsPreset]);
                phase = 551;
                ticks = 0;
            } else if (phase == 551 && ticks >= 50) {
                var preset = GraphicsStatus.values()[graphicsPreset];
                if (mc.options.graphicsMode().get() != preset) throw new IllegalStateException("Graphics mode unavailable: " + preset);
                shoot(mc,"glass-platform-" + preset);
                if (++graphicsPreset < GraphicsStatus.values().length) {
                    graphics(mc,GraphicsStatus.values()[graphicsPreset]);
                    ticks = 0;
                    return;
                }
                graphics(mc,originalGraphics);
                originalGraphics = null;
                int id=entity.getId();
                server(mc,p -> ConsistQa.openGangway(p,id));
                camera(mc,entity,new Vec3(.10,4.47,14.85),new Vec3(0,3.32,18.65));
                phase = 56;
                ticks = 0;
            } else if (phase == 56 && ticks > 45) {
                shoot(mc, "gangway");
                camera(mc,entity,new Vec3(0,4.35,18.18),new Vec3(0,1.65,18.19));
                phase = 560;
                ticks = 0;
            } else if (phase == 560 && ticks >= 16) {
                shoot(mc,"gangway-deck");
                int id = entity.getId();
                server(mc,p -> {
                    p.setGameMode(cameraMode);
                    trialLine = TrialLineQa.start(p,id);
                });
                phase = 70;
                ticks = 0;
            } else if (phase == 70 && trialLine != null) {
                SEASONAL.observe(mc,entity,trialLine.opened);
                var onboard = OnboardClient.car(entity);
                if (onboard != null && onboard.state != null) {
                    String front = OnboardDisplay.destinationText(onboard.state,80,false);
                    String side = OnboardDisplay.destinationText(onboard.state,80,true);
                    String english = OnboardDisplay.destinationText(onboard.state,160,true);
                    if (front.equals(side)) {
                        firstDestinationSeen |= front.equals(TrialLineQa.FIRST_TITLE) && english.equals("Ueno & Tōkyō");
                        secondDestinationSeen |= front.equals(TrialLineQa.SECOND_TITLE) && english.equals("Tōkyō");
                    }
                }
                if (ticks > 2100) throw new IllegalStateException("The Create schedule did not complete both platform stops");
                if (!trialLine.completed) {
                    server(mc, trialLine::verify);
                    return;
                }
                if (!SEASONAL.hasStoppedPhoto()) return;
                if (!firstDestinationSeen || !secondDestinationSeen)
                    throw new IllegalStateException("Front and side LEDs did not receive both bilingual schedule destinations");
                SEASONAL.verify();
                int side = trialLine.viewSide();
                camera(mc,entity,new Vec3(side*9,5,-8),new Vec3(side*2.5,3.4,-4));
                phase = 71;
                ticks = 0;
            } else if (phase == 71 && ticks > 19) {
                shoot(mc, "automatic-stop");
                mc.options.fov().set(43);
                camera(mc,entity,new Vec3(0,5.82,-20.9),new Vec3(0,5.82,-17.25));
                advance();
            } else if (phase == 72 && ticks > 14 && mc.level.getGameTime()/80%2 == 1) {
                shoot(mc,"destination-front");
                camera(mc,entity,new Vec3(-4.55,5.58,0),new Vec3(-2.6,5.58,0));
                advance();
            } else if (phase == 73 && ticks > 14 && mc.level.getGameTime()/80%3 == 1) {
                shoot(mc,"destination-side");
                camera(mc,entity,new Vec3(-5.00,4.89,14.65),new Vec3(-2.61,4.89,14.65));
                advance();
            } else if (phase == 74 && ticks > 14) {
                shoot(mc,"number-and-access-signs");
                LOG.info("E235 QA both exterior LED faces followed the schedule title change from {} to {}",
                    TrialLineQa.FIRST_TITLE,TrialLineQa.SECOND_TITLE);
                LOG.info("E235 {} PASS: native CFS HUD and SC104/MT79, ATS equipment, actual catenary, three-car controller binding, twelve platform openings, six door audio cues, gangway and two scheduled stops with interlock",
                    GEOMETRY_QA ? "geometry QA" : "QA");
                phase = -1;
                if (Boolean.getBoolean("createrealtrain.leaveDebugOpen")) {
                    mc.options.hideGui = false;
                    mc.player.displayClientMessage(net.minecraft.network.chat.Component.literal("E235 試験完了: 自動運転・連動開閉・発車インターロック"),false);
                } else {
                    mc.stop();
                }
            }
        } catch (Exception ex) {
            if (originalGraphics != null) graphics(mc,originalGraphics);
            LOG.error("E235 QA FAIL phase=" + phase, ex);
            phase = -1;
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.execute(() -> {
            try { action.accept(server.getPlayerList().getPlayer(id)); }
            catch (Throwable error) { LOG.error("E235 QA server failure", error); FAILURE.set(error.toString()); }
        });
    }

    static void setDoor(Minecraft mc,int carId,int door,boolean open) {
        server(mc,p -> E235Interaction.setDoor((CarriageContraptionEntity)p.serverLevel().getEntity(carId),door,open));
    }

    static void camera(Minecraft mc, CarriageContraptionEntity car, Vec3 eye, Vec3 target) {
        var c = car.getContraption();
        var at = car.toGlobalVector(E235Layout.point(c,eye.x,eye.y,eye.z), 1);
        var look = car.toGlobalVector(E235Layout.point(c,target.x,target.y,target.z), 1).subtract(at);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(look.y, look.horizontalDistance()));
        server(mc, p -> {
            p.getAbilities().flying = true;
            p.onUpdateAbilities();
            p.connection.teleport(at.x, at.y - p.getEyeHeight(), at.z, yaw, pitch);
        });
    }

    private static void glassCamera(Minecraft mc,CarriageContraptionEntity lead) {
        var view = GLASS_VIEWS[glassView];
        var car = view.motor() ? lead.getCarriage().train.carriages.get(1).anyAvailableEntity() : lead;
        camera(mc,car,view.eye(),view.target());
    }

    private static void graphics(Minecraft mc, GraphicsStatus value) {
        if (mc.options.graphicsMode().get() == value) return;
        mc.options.graphicsMode().set(value);
        mc.levelRenderer.allChanged();
    }

    static void shoot(Minecraft mc, String suffix) {
        mc.getToasts().clear();
        Screenshot.grab(mc.gameDirectory, "e235-" + suffix + ".png", mc.getMainRenderTarget(), ignored -> {});
        LOG.info("E235 QA captured {}", suffix);
    }

    private static void advance() {
        ticks = 0;
        LOG.info("E235 QA phase {}", ++phase);
    }
}





