package net.createrealtrain.integration;

import io.netty.buffer.Unpooled;
import java.util.Collections;
import java.util.List;
import net.createrealtrain.E235Auxiliary;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.biome.Biome.Precipitation;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class RoofSnowGameTests {
    private static float snow(double kmh, int seconds) {
        float depth = 0;
        for (int i = 0; i < seconds * 2; i++)
            depth = RoofSnow.advance(depth, kmh / 3.6, Precipitation.SNOW, true, true, true);
        return depth;
    }

    @GameTest(template = "test_empty")
    public static void exposedRoofAccumulatesMoreAtRest(GameTestHelper h) {
        float medium = snow(0, 20);
        float full = snow(0, 60);
        float slow = snow(30, 60);
        float rapid = snow(120, 60);
        h.assertTrue(Math.round(medium) == 21 && Math.round(full) == 63 && snow(0, 120) == 63,
            "A stopped car fills in a minute and never overflows");
        h.assertTrue(full > slow && slow > rapid && rapid > 0 && rapid == snow(-120, 60),
            "Relative wind reduces accumulation in both directions");
        h.assertTrue(RoofSnow.advance(full, 120 / 3.6, Precipitation.SNOW, true, true, true) < full,
            "A snowy train sheds loose material on departure");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void roofShelterAndMelt(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        h.getLevel().setBlockAndUpdate(pos.above(), Blocks.GLASS.defaultBlockState());
        h.assertTrue(!RoofSnow.exposed(h.getLevel(), pos), "A transparent station canopy shields the car");
        h.assertTrue(RoofSnow.advance(0, 0, Precipitation.SNOW, true, false, true) == 0
            && RoofSnow.advance(0, 0, Precipitation.SNOW, false, true, true) == 0
            && RoofSnow.advance(0, 0, Precipitation.RAIN, true, true, true) == 0
            && RoofSnow.advance(0, 0, Precipitation.NONE, true, true, true) == 0,
            "Only exposed snowfall can deposit on a bare roof");
        float sun = RoofSnow.advance(32, 0, Precipitation.SNOW, false, true, true);
        float shade = RoofSnow.advance(32, 0, Precipitation.SNOW, false, false, true);
        float night = RoofSnow.advance(32, 0, Precipitation.SNOW, false, true, false);
        float rain = RoofSnow.advance(32, 0, Precipitation.RAIN, true, true, true);
        h.assertTrue(rain < sun && sun < shade && sun < night && night < 32 && shade > 31,
            "Snow survives a short tunnel but melts faster in sunlight or rain");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void snowSectionsRoundTripWithCarState(GameTestHelper h) {
        int mixed = RoofSnow.pack(new float[]{1, 9, 25, 47, 63});
        h.assertTrue(mixed == (1 | 9 << 6 | 25 << 12 | 47 << 18 | 63 << 24)
            && RoofSnow.localZ(0) == -16 && RoofSnow.localZ(2) == 0 && RoofSnow.localZ(4) == 16,
            "Snow samples stay in local Z order regardless of travel direction");
        h.assertTrue(RoofSnow.pack(new float[]{-1, 100, 0, 0, 0}) == 63 << 6
            && RoofSnow.pack(new float[]{63, 63, 63, 63, 63}) == 0x3fffffff,
            "Clamping must not spill into adjacent fields or the sign bit");

        var line = new DestinationNames.Name("山手線", "Yamanote Line");
        var info = new PassengerInfo(line, 0x82bb22, "", 0, 671, false, false, 25L,
            false, true, ServiceInformation.OFF, "left", "", List.of(), List.of(), List.of(),
            PassengerInfo.EMPTY, 2, E235Auxiliary.Supply.NORMAL, 0);
        var route = new DestinationNames.Route(PassengerInfo.EMPTY, PassengerInfo.EMPTY, line);
        var posters = Collections.nCopies(PosterAds.SLOTS, new PosterAds.Card("", -1));
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            for (int snow : new int[]{0, mixed, RoofSnow.MASK}) {
                var state = new OnboardSystems.State(7, 12.5f, route, 7.5f, posters,
                    12, 607L, CabLights.TAIL, info, null, snow);
                OnboardSystems.State.CODEC.encode(buf, state);
                h.assertTrue(state.equals(OnboardSystems.State.CODEC.decode(buf)) && !buf.isReadable(),
                    "Onboard telemetry must preserve the entire state with five snow samples");
            }
        } finally {
            buf.release();
        }
        h.succeed();
    }
}
