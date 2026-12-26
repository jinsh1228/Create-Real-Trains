package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Layout;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/** Server-side snow in five roof sections. Fractions survive between six-bit network updates. */
final class RoofSnow {
    static final int SAMPLES = 5;
    static final int MASK = (1 << (SAMPLES * 6)) - 1;
    private static final int FULL = 63;
    private static final int PERIOD = 10;
    private final float[] depth = new float[SAMPLES];
    private int packed;

    static int localZ(int section) {
        return section * 8 - 16;
    }

    static int pack(float[] values) {
        int bits = 0;
        for (int i = 0; i < SAMPLES; i++)
            bits |= Math.clamp(Math.round(values[i]), 0, FULL) << (6 * i);
        return bits;
    }

    int update(ServerLevel level, CarriageContraptionEntity car, double metresPerSecond) {
        // Distribute cars between alternate five-tick telemetry packets.
        if (((level.getGameTime() / (PERIOD / 2) + car.getId()) & 1) != 0) return packed;
        boolean wet = level.isRaining();
        if (!wet && packed == 0) return 0;
        boolean day = level.isDay();
        for (int i = 0; i < SAMPLES; i++) {
            if (!wet && depth[i] == 0) continue;
            var point = E235Layout.point(car.getContraption(), 0, 6.42, localZ(i));
            var pos = BlockPos.containing(car.toGlobalVector(point, 1));
            if (!level.hasChunkAt(pos)) continue;
            boolean open = exposed(level, pos);
            if (!open && depth[i] == 0) continue;
            var climate = level.getBiome(pos).value().getPrecipitationAt(pos);
            depth[i] = advance(depth[i], metresPerSecond, climate, wet, open, day);
        }
        packed = pack(depth);
        return packed;
    }

    static boolean exposed(ServerLevel level, BlockPos pos) {
        // Glass lets skylight through but shields a parked car from precipitation.
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ()) <= pos.getY()
            && level.canSeeSky(pos);
    }

    /** One half-second weather sample at normal tick rate. */
    static float advance(float depth, double speed, Biome.Precipitation climate, boolean wet,
                         boolean open, boolean day) {
        double wind = Math.clamp(Math.abs(speed) * 3.6 / 120.0, 0, 1.5);
        boolean cold = climate == Biome.Precipitation.SNOW;
        boolean falling = wet && open && cold;
        boolean sunshine = open && day && !wet;
        double rate;
        if (falling) {
            // Parked: 21/63 after 20 seconds, saturated after a minute.
            rate = FULL / 60.0 * Math.max(.1, 1 - .9 * wind);
        } else if (open && wet && climate == Biome.Precipitation.RAIN) {
            rate = -2.1;
        } else if (cold) {
            rate = sunshine ? -.38 : -.05;
        } else {
            rate = sunshine ? -1.2 : -.55;
        }
        // Lighter deposits are harder to strip off than a deep layer.
        rate -= 1.35 * wind * wind * depth / FULL;
        return (float) Math.clamp(depth + rate * PERIOD / 20.0, 0, FULL);
    }
}
