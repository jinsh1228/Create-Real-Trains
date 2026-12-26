package net.createtraincontrol.gametest;

import java.util.List;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.track.TrackBlock;
import com.simibubi.create.content.trains.track.TrackShape;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.power.TrackWiring;
import net.createtraincontrol.registry.CTBlocks;
import net.createtraincontrol.train.TrainElectric;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class RailwaySupplyGameTests {
    @GameTest(template = "test_substations", timeoutTicks = 100)
    public static void changingWireSystemsReplacesTheOldMastSpacing(GameTestHelper h) {
        var level = h.getLevel();
        var track = AllBlocks.TRACK.getDefaultState().setValue(TrackBlock.SHAPE, TrackShape.XO);
        for (int x = 1; x <= 21; ++x) h.setBlock(new BlockPos(x, 2, 3), track);
        var from = h.absolutePos(new BlockPos(2, 2, 3));
        var to = from.east(18);
        h.runAfterDelay(15, () -> {
            try {
                h.assertTrue(TrackWiring.connect(level, from, to, null, 8) == 19
                        && TrackWiring.hasMast(level, from.east(8)) && TrackWiring.hasMast(level, from.east(16)),
                    "Conventional line has two intermediate masts");
                h.assertTrue(TrackWiring.connectShinkansen(level, from, to, null, 12) == 19
                        && !TrackWiring.hasMast(level, from.east(8)) && !TrackWiring.hasMast(level, from.east(16))
                        && TrackWiring.hasMast(level, from.east(12))
                        && TrackWiring.hasMast(level, from) && TrackWiring.hasMast(level, to),
                    "Conversion uses only the new spacing and keeps both endpoints");
                h.assertTrue(TrackWiring.connectShinkansen(level, from, to, null, 16) == 19
                        && TrackWiring.hasMast(level, from.east(12)) && TrackWiring.hasMast(level, from.east(16)),
                    "Overlapping spans of the same system retain their existing masts");
                h.assertTrue(TrackWiring.connect(level, from, to, null, 8) == 19
                        && !TrackWiring.hasMast(level, from.east(12))
                        && TrackWiring.hasMast(level, from.east(8)) && TrackWiring.hasMast(level, from.east(16)),
                    "Converting back restores the conventional spacing");
                var single = from.east(8).getX() % 12 == 0 ? from.east(16) : from.east(8);
                h.assertTrue(TrackWiring.connectShinkansen(level, single, single, null, 12) == 1
                        && !TrackWiring.hasMast(level, single), "Single-track conversion also clears a displaced mast");
            } finally {
                TrackWiring.disconnect(level, from, to, null);
            }
            h.succeed();
        });
    }

    @GameTest(template = "test_empty")
    public static void collectorsBelongToTheirOwnCarriages(GameTestHelper h) {
        var rig = TrainTractionGameTests.rig(h, 3, RailBlocks.PANTOGRAPH.get().defaultBlockState(),
            RailBlocks.MOTOR.get().defaultBlockState(), CTBlocks.UNDERFLOOR_IGBT.get().defaultBlockState());
        var train = rig.train();
        // Reproduce Create's shared default style even for bogey types with no default data.
        var template = train.carriages.getFirst().leadingBogey().bogeyData.copy();
        train.carriages.forEach(car -> car.leadingBogey().bogeyData = template);
        var original = template.copy();
        TrainTraction.update(h.getLevel(), train);
        java.lang.ref.Reference.reachabilityFence(rig);
        var bus = TrainElectric.get(train);
        h.assertTrue(template.equals(original), "A collector must never change the bogey style template");
        h.assertTrue(bus.pantographs.equals(List.of(0)), "Expected one collector on the first car, found " + bus.pantographs);
        h.assertTrue(TrainTraction.state(train).ratedElectric == 500_000, "A single motor limits converter output");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void tractionCutoffFollowsTheLineRating(GameTestHelper h) {
        var train = TrainTractionGameTests.rig(h, 1, RailBlocks.MOTOR.get().defaultBlockState()).train();
        var bus = TrainElectric.get(train);
        for (int volts : new int[] {600, 1500, 3000, 20000, 25000}) {
            bus.nominalOverride = volts;
            h.assertTrue(TrainElectric.live(train, volts * .7), "A modest drop keeps the converter connected");
            h.assertFalse(TrainElectric.live(train, volts * .6), "An excessive drop cuts out the converter");
        }
        h.assertFalse(TrainElectric.live(train, Double.NaN), "Invalid readings never energize the train");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void batteryChargesOnceThenDisconnectsOnLossOfFeed(GameTestHelper h) {
        var train = TrainTractionGameTests.rig(h, 1, RailBlocks.MOTOR.get().defaultBlockState()).train();
        var bus = TrainElectric.get(train);
        bus.accumulators = 1;
        bus.accumulatorCharge = .5;
        bus.nominalOverride = bus.voltageOverride = 1500;
        TrainTraction.update(h.getLevel(), train);
        TrainTraction.accountBattery(train);
        TrainTraction.accountBattery(train);
        h.assertTrue(Math.abs(bus.accumulatorCharge - .5 - 1d / TrainElectric.CHARGE_TICKS) < 1e-12,
            "The same traction tick cannot import two charge units");
        bus.voltageOverride = 0;
        TrainTraction.update(h.getLevel(), train);
        var state = TrainTraction.state(train);
        h.assertTrue(state.voltage == 0 && state.electricalWatts == 0 && state.potentialWatts > 0,
            "The drive immediately falls back to stored charge without a stale grid reading");
        h.succeed();
    }
}
