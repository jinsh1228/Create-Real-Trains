package net.createrealtrain.integration;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.createrealtrain.E235Auxiliary.Supply;
import net.createtraincontrol.announce.Part;
import net.createtraincontrol.announce.Script;
import net.createtraincontrol.announce.Var;
import net.createtraincontrol.announce.audio.AudioStore;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class E5PaGameTests {
    @GameTest(template = "test_empty")
    public static void e5StudioLibraryAndSchedule(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var clips = E5PaLibrary.clips;
        var programs = E5PaLibrary.programs;
        h.assertTrue(clips.size() == 105 && programs.size() == 128
            && clips.values().stream().map(c -> c.id()).distinct().count() == 105, "105 distinct E5 clips plus 23 scripts");
        for (var row : clips.entrySet()) {
            var sound = row.getValue();
            h.assertTrue(sound.seconds() > 0 && AudioStore.file(server, sound.id()).isPresent()
                && programs.get(row.getKey()).steps().size() == 1, "Missing E5 clip " + row.getKey());
        }
        for (var row : programs.entrySet()) {
            var seq = E5PaLibrary.resolve(server, row.getValue(), "星見台", "臨海中央", "星見線");
            var encoded = Script.resolve(seq.parts(), Var.Values.NONE, Map.of(), k -> 1f, s -> Optional.empty());
            h.assertTrue(seq.ticks() > 0 && encoded.parts().size() == seq.parts().size() && seq.parts().size() <= 64,
                "Unplayable E5 sequence " + row.getKey());
        }
        for (String station : List.of("星見台", "臨海中央", "Tokyo", "木古内", "はちのへ", "新函館北斗", "雪見野")) {
            String id = E5PaLibrary.stationId(station);
            var seq = E5PaLibrary.resolve(server, E5PaLibrary.approach("arrive", "left", ""), station, "", "");
            var ids = seq.parts().stream().filter(p -> p.type() == Part.Type.FILE).map(Part::audio).toList();
            h.assertTrue(ids.equals(List.of("ja_soon", "ja_" + id, "ja_is", "ja_exit_left", "en_ladies", "en_soon",
                    "en_" + id, "en_exit_left").stream().map(k -> clips.get(k).id()).toList()),
                "Wrong E5 station language, sequence or exit at " + station);
        }
        var right = E5PaLibrary.approach("terminal", "right", "北海道新幹線").steps();
        h.assertTrue(right.stream().anyMatch(s -> s.key().equals("ja_hokkaido"))
            && right.getLast().key().equals("en_exit_right"), "Hokkaido arrival uses correct line and side");
        h.assertTrue(E5PaLibrary.approach("terminal", "both", "自作線").steps().stream()
            .noneMatch(s -> s.key().contains("exit") || s.key().equals("ja_line")), "No hard-coded line or side");
        boolean missing = false;
        try {
            E5PaLibrary.resolve(server, programs.get("arrival_full"), "星見台", "八戸", "");
        } catch (IllegalArgumentException expected) { missing = true; }
        h.assertTrue(missing, "Never announce a fictitious transfer");
        h.assertTrue(E5Announcements.arrival(false, "八戸", "星見線").equals("arrival_full")
            && E5Announcements.arrival(true, "", "").equals("terminal")
            && E5Announcements.departure("東北新幹線", "はやぶさ", "東京", "東京").equals("tohoku")
            && E5Announcements.departure("東北新幹線", "やまびこ", "東京", "東京").equals("next"),
            "Schedule-based selection must not invent a service");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void e5OutageAndManualTrip(GameTestHelper h) {
        var loss = new E5Announcements.Outage();
        h.assertTrue(!loss.due(0, Supply.RESERVE, false, true) && !loss.due(180, Supply.RESERVE, false, true),
            "A cold load on battery is not a new outage");
        loss.due(185, Supply.NORMAL, true, true);
        loss.due(245, Supply.NORMAL, true, false);
        h.assertTrue(!loss.due(330, Supply.RESERVE, false, false) && !loss.due(515, Supply.RESERVE, false, true)
            && !loss.due(570, Supply.RESERVE, false, true) && loss.due(575, Supply.RESERVE, false, true),
            "Announce only after a sustained stationary outage");
        loss.announced();
        h.assertTrue(!loss.due(750, Supply.RESERVE, false, true) && !loss.due(900, Supply.DARK, false, true),
            "One announcement per outage and no audio in the dark");
        var ride = new E5Announcements.UnscheduledRide();
        ride.due(0, true, 0);
        ride.due(100, true, 0);
        h.assertTrue(!ride.due(225, true, .3) && !ride.due(460, true, .5) && ride.due(465, true, .6),
            "Manual departure must be sustained");
        ride.announced();
        h.assertTrue(!ride.due(850, true, 1) && !ride.due(900, false, 0) && !ride.due(1260, false, 1),
            "Do not repeat a manual announcement or inject it into scheduled runs");
        h.succeed();
    }
}
