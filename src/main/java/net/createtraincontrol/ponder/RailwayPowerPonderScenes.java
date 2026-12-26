package net.createtraincontrol.ponder;

import net.createtraincontrol.registry.CTBlocks;

import net.createtraincontrol.block.entity.UnderfloorBlockEntity;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

public final class RailwayPowerPonderScenes {
    private RailwayPowerPonderScenes() { }

    public static void monorail(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("monorail_feed", "Monorail track power");
        scene.configureBasePlate(0, 0, 7);
        scene.showBasePlate();
        scene.world().showSection(util.select().fromTo(1, 2, 3, 5, 2, 3), Direction.DOWN);
        scene.overlay().showText(90).text("Lay ordinary monorail track and put a feed track on a straight, level section.")
            .pointAt(util.vector().topOf(2, 2, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(100);
        scene.world().showSection(util.select().fromTo(2, 1, 0, 4, 4, 2), Direction.DOWN);
        var feed = util.grid().at(2, 2, 3);
        var source = util.grid().at(3, 1, 1);
        scene.overlay().showLine(net.createmod.ponder.api.PonderPalette.RED, util.vector().centerOf(source), util.vector().centerOf(feed), 240);
        scene.overlay().showText(120).text("Place a railway substation near the feed and supply it with FE or a spinning shaft.")
            .pointAt(util.vector().topOf(2, 2, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(130);
        scene.overlay().showText(110).text("The supply reaches the beam through the feed track. Leave clearance for the train.")
            .pointAt(util.vector().of(2.5, 2, 3.1)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        scene.overlay().showLine(PonderPalette.RED, util.vector().centerOf(2, 2, 3), util.vector().centerOf(5, 2, 3), 110);
        scene.overlay().showText(110).text("Electric bogeys pick up power along the connected monorail. The line loses voltage with distance and load.")
            .pointAt(util.vector().topOf(4, 2, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        scene.overlay().showText(130).text("Check the substation supply and the position of the feed if trains lose power.")
            .colored(PonderPalette.RED).pointAt(util.vector().topOf(4, 2, 3)).placeNearTarget().attachKeyFrame();
    }

    private static void setup(SceneBuilder scene, SceneBuildingUtil util) {
        scene.configureBasePlate(0, 0, 15);
        scene.scaleSceneView(.7f);
        scene.showBasePlate();
        scene.world().showSection(util.select().fromTo(0, 1, 0, 14, 7, 8), Direction.DOWN);
        scene.overlay().showLine(net.createmod.ponder.api.PonderPalette.RED, util.vector().centerOf(4, 6, 7), util.vector().centerOf(12, 6, 7), 1440);
        floor(scene, util);
    }

    private static void floor(SceneBuilder scene, SceneBuildingUtil util) {
        scene.world().modifyBlockEntity(util.grid().at(6, 2, 7), UnderfloorBlockEntity.class, be -> {
            be.setMaterial(Blocks.OAK_PLANKS.defaultBlockState());
            be.setConsumedItem(Blocks.OAK_PLANKS.asItem().getDefaultInstance());
        });
    }

    public static void flow(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("train_power_flow", "From the substation to the traction motors");
        setup(scene, util);
        scene.world().setBlocks(util.select().fromTo(5, 2, 6, 9, 2, 6), Blocks.AIR.defaultBlockState(), false);
        scene.overlay().showText(160).text("This line uses 1500 V DC. Feed the railway substation with FE or Create rotational power.")
            .pointAt(util.vector().topOf(1, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showLine(PonderPalette.RED, util.vector().centerOf(1, 1, 4), util.vector().centerOf(4, 6, 7), 160);
        scene.overlay().showLine(PonderPalette.RED, util.vector().of(4.5, 6, 7.5), util.vector().of(7.5, 6, 7.5), 160);
        scene.overlay().showText(160).text("Electrify the track and raise the pantograph under the contact wire.")
            .pointAt(util.vector().topOf(7, 3, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showLine(PonderPalette.RED, util.vector().centerOf(1, 1, 4), util.vector().centerOf(4, 6, 7), 160);
        scene.overlay().showLine(PonderPalette.RED, util.vector().of(4.5, 6, 7.5), util.vector().of(7.5, 6, 7.5), 160);
        scene.overlay().showText(160).text("The red line shows the feed path. Trains take power from their track section as they move.")
            .pointAt(util.vector().topOf(1, 1, 6)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showText(160).text("The pantograph collects electricity for the VVVF drive. Each traction motor adds up to 500 kW.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showText(160).text("Electrical input equals voltage times current. At 1500 V and 200 A the input is 300 kW.")
            .pointAt(util.vector().topOf(7, 3, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showText(160).text("Assemble the carriage at a Create station. Manual controls and schedules use the same power limits. Five seconds after the power is lost the train runs as an ordinary Create train, without the driving HUD, LCDs and announcements.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.markAsFinished();
    }

    public static void budget(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("train_power_budget", "Rated output, electrical input and efficiency");
        setup(scene, util);
        scene.world().setBlocks(util.select().fromTo(5, 2, 6, 9, 2, 6), Blocks.AIR.defaultBlockState(), false);
        scene.overlay().showText(160).text("The drive rating is mechanical output, not electricity drawn from the wire. Input equals output divided by efficiency. The example has one carriage, two motors and no battery charging.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showText(180).text("A 300 kW GTO drive at 80 percent efficiency draws 375 kW. With 2 kW of auxiliaries it needs 377 kW or 251.3 A at 1500 V.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(200).text("Toggle TASC with T, then hold the jump key near a station to use Create's precise stop. Rebind every mascon key, including exit and TASC, in Minecraft's Controls settings.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(200).text("Returning from a service brake to N, or EB to B8, plays the air-brake release. EB uses air brakes only; service braking can regenerate, and scheduled departures wait one second after release.")
            .pointAt(util.vector().topOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.world().setBlock(util.grid().at(6, 2, 7), CTBlocks.UNDERFLOOR_IGBT.get().defaultBlockState(), false);
        floor(scene, util);
        scene.overlay().showText(180).text("With two motors the 600 kW IGBT drive at 92 percent efficiency needs about 654.2 kW including auxiliaries, or 436.1 A at 1500 V.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.world().setBlock(util.grid().at(6, 2, 7), CTBlocks.UNDERFLOOR_SIC.get().defaultBlockState(), false);
        floor(scene, util);
        scene.overlay().showText(180).text("With two motors the 1000 kW SiC drive at 98 percent efficiency needs about 1022.4 kW including auxiliaries, or 681.6 A at 1500 V. One motor limits output to 500 kW.")
            .pointAt(util.vector().centerOf(8, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(170).text("Higher efficiency saves electricity for equal output. A higher-rated drive at full power can still draw more. At an equal 300 kW output, traction input would be 375, 326.1 and 306.1 kW.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.overlay().showText(170).text("CRT requests only the work needed for acceleration or powered cruising. Stronger acceleration adds losses; coasting and parking remove traction demand. Auxiliaries and battery charging remain separate.")
            .pointAt(util.vector().topOf(7, 3, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.overlay().showText(170).text("These are ideal examples at the train terminals, before feeder losses. More time at a given power uses more energy; 377 kW for ten seconds is 3.77 MJ.")
            .pointAt(util.vector().topOf(1, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.markAsFinished();
    }

    public static void dynamics(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("train_dynamics", "Acceleration, braking and manufacturer sound selection");
        setup(scene, util);
        scene.overlay().showText(180).text("Aim for 3.0 km/h per second. More motors and VVVF capacity can accelerate the same mass faster, up to 5.0 km/h per second.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(180).text("Faster acceleration costs more electricity per unit of acceleration. CRT stores mass and performance tables at assembly; it does not rescan the moving train.")
            .pointAt(util.vector().topOf(8, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(180).text("Schedules brake at up to 4.0 km/h per second. An overloaded train or rain weakens the brake, a descent lengthens the stop and a climb shortens it. Manual mascon control has eight service steps of the same brake, plus a separate emergency brake. Braking still works without traction power.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(200).text("Z/Q move the handle, and holding one keeps it moving as far as N; E selects EB and X selects N. From EB, Z or X first selects B8, which releases EB even while moving.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(200).text("The lower-left driving HUD shows the accepted notch, speed, voltage and electrical input. Connect a ZUIKI handle and return it to N. F8 captures its fifteen positions in order while stopped.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(200).text("Toggle TASC with T, then hold the jump key near a station to use Create's precise stop. Rebind every mascon key, including exit and TASC, in Minecraft's Controls settings.")
            .pointAt(util.vector().topOf(5, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(200).text("Returning from a service brake to N, or EB to B8, plays the air-brake release. EB uses air brakes only; service braking can regenerate, and scheduled departures wait one second after release.")
            .pointAt(util.vector().topOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.world().setBlock(util.grid().at(6, 2, 7), CTBlocks.UNDERFLOOR_IGBT.get().defaultBlockState(), false);
        floor(scene, util);
        scene.overlay().showText(200).text("On a placed IGBT unit, hold a wrench at a side face to select a researched manufacturer and series. Reassemble to use it. Sound selection never upgrades power, efficiency or the hardware generation.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.markAsFinished();
    }

    public static void capacity(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("train_high_capacity", "Electrifying a railway");
        setup(scene, util);
        scene.overlay().showText(180).text("Lay electrified track for automatic catenary, or retrofit an existing line with the electrification kit.")
            .pointAt(util.vector().centerOf(4, 6, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(180).text("The contact wire follows the track. Check the clearance above curves and slopes.")
            .pointAt(util.vector().of(8, 6, 7.5)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(200).text("Place a railway substation beside the track and connect a power source.")
            .pointAt(util.vector().topOf(1, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(200).text("Add relay substations along long lines to reduce the distance between the train and its nearest feed.")
            .pointAt(util.vector().topOf(7, 3, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(210);
        scene.overlay().showText(180).text("Check the train monitor under load and adjust the spacing of your substations.")
            .pointAt(util.vector().of(12.5, 7.375, 7.5)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.markAsFinished();
    }

    public static void sag(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("train_grid_sag", "Shared feeders, voltage sag and recovery");
        setup(scene, util);
        scene.scaleSceneView(.55f);
        scene.overlay().showText(160).text("Voltage drops with the distance along the track from its feed and with the load in that section.")
            .pointAt(util.vector().centerOf(4, 6, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.world().showSection(util.select().fromTo(4, 1, 9, 12, 7, 14), Direction.DOWN);
        scene.overlay().showLine(net.createmod.ponder.api.PonderPalette.RED, util.vector().centerOf(4, 6, 11), util.vector().centerOf(12, 6, 11), 1100);
        scene.overlay().showText(160).text("A second train on the same feeder adds another load. The shared wire carries both currents, so both trains can lose voltage. A separate, independent supply is not penalized by the global train count.")
            .pointAt(util.vector().topOf(7, 3, 11)).placeNearTarget().attachKeyFrame();
        scene.idle(170);
        scene.overlay().showText(180).text("As voltage falls, less power reaches the motors. The train may accelerate more slowly.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(170).text("If the line cannot power the train, a charged accumulator or a fuelled diesel can take over.")
            .pointAt(util.vector().topOf(7, 3, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.world().showSection(util.select().fromTo(12, 1, 12, 14, 3, 14), Direction.DOWN);
        scene.overlay().showLine(PonderPalette.GREEN, util.vector().centerOf(13, 1, 13), util.vector().centerOf(12, 6, 11), 170);
        scene.overlay().showText(170).text("Add a relay near the busy section to reduce voltage drop. Check that the parent substation can supply enough power.")
            .pointAt(util.vector().topOf(13, 1, 13)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.overlay().showText(180).text("Compare the train monitor readings under load. The rated output on stationary units is a design value.")
            .pointAt(util.vector().centerOf(6, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(190);
        scene.overlay().showText(170).text("Mass and design performance stay saved from assembly; live supply changes usable power. Reassemble after structural changes. Stagger departures or lighten trains to reduce demand; increasing drive rating alone does not strengthen the grid.")
            .pointAt(util.vector().topOf(7, 2, 7)).placeNearTarget().attachKeyFrame();
        scene.idle(180);
        scene.markAsFinished();
    }
}
