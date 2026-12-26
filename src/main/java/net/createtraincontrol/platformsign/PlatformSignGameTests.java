package net.createtraincontrol.platformsign;

import static net.createtraincontrol.platformsign.PlatformSigns.*;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class PlatformSignGameTests {
    @GameTest(template = "test_empty")
    public static void platformIndicatorPersistsBothLanguages(GameTestHelper h) {
        var rel = new BlockPos(3, 2, 3);
        var pos = h.absolutePos(rel);
        h.setBlock(rel, SIGN.get().defaultBlockState());
        var display = (Display) h.getLevel().getBlockEntity(pos);
        var player = h.makeMockPlayer(GameType.CREATIVE);
        player.setPos(pos.getCenter().add(0, 0, 2));
        var face = new Face("11", 0x80c241, "山手線", "Yamanote Line", "池袋方面", "for Ikebukuro");
        var change = new Edit(pos, 0, Design.CLASSIC, face);
        h.assertTrue(change.apply(player) && display.face.equals(face), "Platform edit was not applied");
        h.assertTrue(!change.apply(player), "An outdated editor overwrote another player's changes");
        var lookup = h.getLevel().registryAccess();
        var synced = new Display(pos, display.getBlockState());
        synced.loadAdditional(display.getUpdateTag(lookup), lookup);
        h.assertTrue(synced.face.equals(face) && synced.revision == 1, "Client update lost bilingual fields");
        var invalid = new Face("1", -1, "L", "", "", "");
        h.assertTrue(!new Edit(pos, 1, Design.NIPPORI, invalid).apply(player), "Invalid RGB accepted");
        player.setPos(pos.getCenter().add(20, 0, 0));
        h.assertTrue(!new Edit(pos, 1, Design.TOKAI, Face.DEFAULT).apply(player), "Distant sign edit accepted");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void platformDesignSwapKeepsFieldsAndFacing(GameTestHelper h) {
        var rel = new BlockPos(3, 2, 3);
        var pos = h.absolutePos(rel);
        var initial = SIGN.get().defaultBlockState().setValue(FACING, net.minecraft.core.Direction.WEST);
        h.assertTrue(initial.getValue(DESIGN) == Design.CLASSIC, "Old placements must use classic");
        h.setBlock(rel, initial);
        var player = h.makeMockPlayer(GameType.CREATIVE);
        player.setPos(pos.getCenter().add(2, 0, 0));
        var face = new Face("2/1", 0xf18b35, "山陽線", "Sanyo Line", "倉敷・福山方面", "for Kurashiki, Fukuyama");
        long revision = 0;
        for (var design : Design.values()) {
            var edit = new Edit(pos, revision++, design, face);
            h.assertTrue(edit.apply(player), "Design update refused " + design);
            var state = h.getLevel().getBlockState(pos);
            h.assertTrue(state.getValue(DESIGN) == design && state.getValue(FACING) == initial.getValue(FACING),
                "Incorrect frame or direction " + design);
            var display = (Display) h.getLevel().getBlockEntity(pos);
            var copy = new Display(pos, state);
            var lookup = h.getLevel().registryAccess();
            copy.loadWithComponents(display.saveWithFullMetadata(lookup), lookup);
            h.assertTrue(copy.face.equals(face) && copy.revision == revision && !edit.apply(player),
                "Display or edit conflict lost on housing change " + design);
        }
        h.succeed();
    }
}
