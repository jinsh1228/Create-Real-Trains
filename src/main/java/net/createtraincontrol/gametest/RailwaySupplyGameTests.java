package net.createtraincontrol.gametest;

import java.util.List;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.registry.CTBlocks;
import net.createtraincontrol.train.TrainElectric;
import net.createtraincontrol.train.TrainTraction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class RailwaySupplyGameTests {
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
        for (int volts : new int[] {600, 1500, 3000, 20000}) {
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
