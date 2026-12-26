package net.createtraincontrol.timetable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.lcd.client.StationDataClient;
import net.createtraincontrol.screen.DisplayContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** A compact native board using the ordinary CRT station subscription and its request budget. */
@EventBusSubscriber(modid = CreateTrainControl.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LegacyFixtureRenderer implements BlockEntityRenderer<LegacyFixtures.FixtureData> {
    private record Face(long tick, String filter, String first, String second, String third) {}
    private final Map<LegacyFixtures.FixtureData, Face> faces = new WeakHashMap<>();

    @SubscribeEvent
    public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(LegacyFixtures.TYPE.get(), ctx -> new LegacyFixtureRenderer());
    }

    private static String field(JsonObject row, String key) {
        return row.has(key) && row.get(key).isJsonPrimitive() ? row.get(key).getAsString() : "";
    }

    private static Face face(long tick, String filter) {
        String title = filter;
        if (filter.isEmpty()) {
            title = Component.translatable("create_real_trains.route.unbound").getString();
        } else {
            var station = new JsonObject();
            station.addProperty("kind", "name");
            station.addProperty("value", filter);
            var data = new JsonObject();
            data.add("station", station);
            String value = StationDataClient.context(new DisplayContent("create_real_trains:departures", data.toString())).station();
            if (!"null".equals(value)) {
                var board = JsonParser.parseString(value).getAsJsonObject();
                if ("missing".equals(field(board, "status"))) {
                    title = Component.translatable("create_real_trains.route.unbound").getString();
                } else if (board.has("entries") && !board.getAsJsonArray("entries").isEmpty()) {
                    var row = board.getAsJsonArray("entries").get(0).getAsJsonObject();
                    String status = row.get("cancelled").getAsBoolean()
                        ? Component.translatable("create_real_trains.route.cancelled").getString() : field(row, "departureTime");
                    String destination = field(row, "destination");
                    return new Face(tick, filter, title, status + "  " + field(row, "service"),
                        destination.isBlank() ? field(row, "name") : destination);
                }
            }
        }
        return new Face(tick, filter, title, "--:--", "");
    }

    @Override
    public void render(LegacyFixtures.FixtureData data, float partialTicks, PoseStack pose,
                       MultiBufferSource buffers, int light, int overlay) {
        var state = data.getBlockState();
        var level = data.getLevel();
        boolean clock = state.getBlock() instanceof LegacyFixtures.Clock;
        if (level == null || !clock && !(state.getBlock() instanceof LegacyFixtures.Display)) return;
        var axis = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        var eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().subtract(data.getBlockPos().getCenter());
        if (eye.x * axis.getStepX() + eye.z * axis.getStepZ() < 0) {
            if (clock ? !state.getValue(LegacyFixtures.DOUBLE) : state.getValue(LegacyFixtures.SIDE) != LegacyFixtures.Side.BOTH) return;
            axis = axis.getOpposite();
        }
        long tick = level.getGameTime();
        var face = faces.get(data);
        if (face == null || tick < face.tick || tick - face.tick >= 10 || !face.filter.equals(data.filter())) {
            if (clock) {
                int min = Math.floorMod(level.getDayTime() + 6000, 24000) * 60 / 1000;
                face = new Face(tick, "", "", String.format(Locale.ROOT, "%02d:%02d", min / 60, min % 60), "");
            } else {
                face = face(tick, data.filter());
            }
            faces.put(data, face);
        }
        pose.pushPose();
        pose.translate(.5, .5, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-axis.toYRot()));
        pose.translate(0, 0, .127);
        float scale = clock ? 1 / 42f : 1 / 72f;
        pose.scale(scale, -scale, scale);
        line(face.first, -14, 0xff86deb1, pose, buffers);
        line(face.second, 0, 0xffffd480, pose, buffers);
        line(face.third, 14, 0xfff8fbfb, pose, buffers);
        pose.popPose();
    }

    private static void line(String text, int y, int color, PoseStack pose, MultiBufferSource buffers) {
        if (text.isBlank()) return;
        Font font = Minecraft.getInstance().font;
        int width = font.width(text);
        pose.pushPose();
        pose.scale(Math.min(1f, 61f / width), 1, 1);
        font.drawInBatch(text, -width / 2f, y - 4, color, false, pose.last().pose(), buffers,
            Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
