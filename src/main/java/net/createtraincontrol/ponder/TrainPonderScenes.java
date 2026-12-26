package net.createtraincontrol.ponder;

import net.createtraincontrol.block.entity.UnderfloorBlockEntity;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.PonderPalette;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;

public final class TrainPonderScenes {
    private TrainPonderScenes() { }

    public static void substation(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("traction_substation", "Feeding a railway from distributed substations");
        scene.configureBasePlate(0, 0, 9);
        scene.showBasePlate();
        scene.world().showSection(util.select().fromTo(3, 1, 3, 5, 4, 5)
            .substract(util.select().position(3, 1, 4)), Direction.DOWN);
        scene.overlay().showText(100).text("Place a railway substation beside the line to feed trains and station equipment.").pointAt(util.vector().topOf(4, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.world().showSection(util.select().fromTo(2, 1, 4, 3, 1, 4), Direction.DOWN);
        scene.overlay().showText(100).text("Supply FE or connect a rotating Create shaft. One FE per tick corresponds to 1 kW.").pointAt(util.vector().topOf(3, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.world().showSection(util.select().fromTo(6, 1, 2, 6, 1, 6).add(util.select().fromTo(7, 1, 2, 7, 2, 2)), Direction.DOWN);
        scene.overlay().showLine(PonderPalette.RED, util.vector().topOf(4, 1, 4), util.vector().topOf(7, 2, 2), 100);
        scene.overlay().showText(100).text("Connect the electrified section to the substation. Match the supply system to your trains.").pointAt(util.vector().topOf(7, 2, 2)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.world().showSection(util.select().position(7, 1, 6), Direction.DOWN);
        scene.overlay().showLine(PonderPalette.GREEN, util.vector().topOf(7, 1, 6), util.vector().topOf(6, 1, 6), 100);
        scene.overlay().showText(100).text("A relay substation extends the reach of the parent supply along the electrified line.").pointAt(util.vector().topOf(7, 1, 6)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Compare train voltage during simultaneous departures. Shorter distances to the feed reduce voltage drop.").pointAt(util.vector().topOf(6, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.world().hideSection(util.select().fromTo(2, 1, 4, 3, 1, 4), Direction.WEST);
        scene.overlay().showText(100).text("A relay needs a working parent supply. If input power runs out, trains lose traction as the reserve is depleted.").pointAt(util.vector().topOf(4, 1, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.markAsFinished();
    }

    public static void traction(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("underfloor_traction", "Powering trains with underfloor equipment");
        scene.configureBasePlate(0, 0, 11);
        scene.showBasePlate();
        scene.world().showSection(util.select().fromTo(1, 1, 2, 9, 1, 5), Direction.DOWN);
        for (int x : new int[] {1, 3, 5, 7, 9}) {
            scene.world().modifyBlockEntity(util.grid().at(x, 1, 3), UnderfloorBlockEntity.class, be -> {
                be.setConsumedItem(Blocks.OAK_PLANKS.asItem().getDefaultInstance());
                be.setMaterial(Blocks.OAK_PLANKS.defaultBlockState());
            });
        }
        scene.overlay().showText(100).text("Apply a building block to the top face of any underfloor unit. The copied material forms the carriage floor.").pointAt(util.vector().topOf(1, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Fill a tank with diesel. Engines draw from tanks on any carriage of the same train without pipes between them.").pointAt(util.vector().topOf(7, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(120).text("Diesel is used under power. One engine at rated speed on level track uses about 1,000 mB per 1,500 blocks. Braking remains available with an empty tank.").pointAt(util.vector().topOf(1, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(130);
        scene.overlay().showText(100).text("Traction motors and underfloor motors add up to 500 kW per motor. Fit a VVVF drive and a pantograph for electric running.").pointAt(util.vector().topOf(5, 1, 5)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Assembly stores mass and performance on the server; reassemble after equipment changes. Matched VVVF and motor capacity sets top speed, while weight changes acceleration.").pointAt(util.vector().topOf(5, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Trains in the same electrical section share its power. Simultaneous acceleration can reduce the available voltage.").pointAt(util.vector().topOf(5, 1, 5)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Copycat and FramedBlocks materials contribute their occupied volumes. Right-click an assembled underfloor unit to read stored mass, design speed and acceleration time.").pointAt(util.vector().topOf(3, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(100).text("Resistance controller: 300 kW at 50 percent, no regeneration; GTO: 300 kW at 80 percent; IGBT: 600 kW at 92 percent; SiC: 1000 kW at 98 percent. Low-carrier GTO and higher-carrier IGBT use three-phase PWM: pulse changes shape their traction and braking sounds.").pointAt(util.vector().topOf(5, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(110);
        scene.overlay().showText(110).text("A train without fuel or electricity runs as an ordinary Create train. CRT power adds its speed and acceleration, the driving HUD with the mascon, train LCDs and in-car announcements.").pointAt(util.vector().topOf(3, 1, 3)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        scene.markAsFinished();
    }
}
