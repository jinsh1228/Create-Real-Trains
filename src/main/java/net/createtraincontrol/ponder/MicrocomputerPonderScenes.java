package net.createtraincontrol.ponder;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createtraincontrol.displayboard.DisplayBoardBlockEntity;
import net.createtraincontrol.registry.CTItems;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

/** The microcomputer, its Simple GPU and the Info Link Tool that registers its screens and inputs. */
public final class MicrocomputerPonderScenes {
    private MicrocomputerPonderScenes() { }

    public static void micro(SceneBuilder scene, SceneBuildingUtil util) {
        scene.title("microcomputer", "A one-block computer for one app");
        scene.configureBasePlate(0, 0, 8);
        scene.scaleSceneView(.8f);
        scene.showBasePlate();
        var computer = util.grid().at(2, 1, 1);
        var tool = CTItems.INFO_LINK_TOOL.get().getDefaultInstance();
        scene.world().showSection(util.select().position(computer), Direction.DOWN);
        scene.world().showSection(util.select().fromTo(5, 1, 5, 7, 4, 7), Direction.DOWN);
        scene.idle(10);
        scene.overlay().showLine(net.createmod.ponder.api.PonderPalette.RED, util.vector().centerOf(6, 1, 6), util.vector().centerOf(computer), 110);
        scene.overlay().showText(110)
            .text("The microcomputer draws 10 W. Supply FE at its back or use a nearby railway substation.")
            .pointAt(util.vector().centerOf(computer)).placeNearTarget().attachKeyFrame();
        scene.idle(120);
        scene.overlay().showText(120)
            .text("Right-click it with empty hands to choose its app. It runs one app at a time, such as the information display.")
            .pointAt(util.vector().topOf(computer)).placeNearTarget().attachKeyFrame();
        scene.overlay().showControls(util.vector().topOf(computer), Pointing.DOWN, 50).rightClick();
        scene.idle(130);
        scene.world().showSection(util.select().fromTo(2, 2, 4, 4, 3, 4), Direction.DOWN);
        scene.overlay().showLine(net.createmod.ponder.api.PonderPalette.RED, util.vector().centerOf(6, 1, 6), util.vector().centerOf(2, 2, 4), 110);
        scene.idle(15);
        scene.overlay().showText(140)
            .text("Right-click the microcomputer with the Info Link Tool, then right-click two opposite corners of an LCD board. The board becomes its screen. It reaches 32 blocks in the same dimension.")
            .pointAt(util.vector().centerOf(3, 2, 4)).placeNearTarget().attachKeyFrame();
        scene.overlay().showControls(util.vector().topOf(computer), Pointing.DOWN, 40).rightClick().withItem(tool);
        scene.idle(50);
        scene.overlay().showControls(util.vector().centerOf(2, 2, 4), Pointing.DOWN, 40).rightClick().withItem(tool);
        scene.idle(45);
        scene.overlay().showControls(util.vector().centerOf(4, 3, 4), Pointing.DOWN, 40).rightClick().withItem(tool);
        scene.idle(60);
        scene.world().showSection(util.select().fromTo(4, 1, 0, 4, 1, 1), Direction.DOWN);
        scene.idle(15);
        scene.world().modifyBlockEntity(util.grid().at(4, 2, 4), DisplayBoardBlockEntity.class,
            board -> board.previewMicroForPonder(3, 2, java.util.List.of(Component.literal("16 rpm"))));
        scene.overlay().showText(140)
            .text("With the microcomputer chosen, right-click a block a Display Link can read, such as a speedometer, to add it as an input. Up to four inputs feed the information display.")
            .pointAt(util.vector().topOf(4, 1, 1)).placeNearTarget().attachKeyFrame();
        scene.overlay().showControls(util.vector().topOf(4, 1, 1), Pointing.DOWN, 50).rightClick().withItem(tool);
        scene.idle(150);
        scene.overlay().showText(140)
            .text("Without a GPU it drives one screen. Right-click it with a Simple GPU to add a second screen that shows the same view. Sneak and right-click with empty hands to take the GPU out.")
            .pointAt(util.vector().topOf(computer)).placeNearTarget().attachKeyFrame();
        scene.overlay().showControls(util.vector().topOf(computer), Pointing.DOWN, 60).rightClick()
            .withItem(CTItems.SIMPLE_GPU.get().getDefaultInstance());
        scene.idle(150);
        scene.overlay().showText(120)
            .text("Sneak and right-click a registered screen or input with the tool to remove it. Rail dispatch needs a server rack.")
            .pointAt(util.vector().centerOf(3, 2, 4)).placeNearTarget().attachKeyFrame();
        scene.idle(130);
        scene.markAsFinished();
    }
}
