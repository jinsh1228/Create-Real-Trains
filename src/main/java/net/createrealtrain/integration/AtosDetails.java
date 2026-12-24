package net.createrealtrain.integration;

import net.createrealtrain.integration.AtosLibrary.Pair;
import net.createrealtrain.integration.AtosScript.Details;
import net.createrealtrain.integration.AtosScript.Info;
import net.createrealtrain.integration.AtosScript.Profile;
import net.createtraincontrol.announce.BroadcastRules;
import net.createtraincontrol.announce.Var;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

final class AtosDetails {
    private static final Pattern EXPRESS = Pattern.compile("^(?:特急\\s*)?(.+?)\\s*([1-9][0-9]?)?号?$");
    private static final Pair NONE = new Pair("", "");

    private AtosDetails() {}

    static Info live(MinecraftServer server, Profile profile, Info info, String service, String trainName) {
        for (String candidate : List.of(trainName, service)) {
            var m = EXPRESS.matcher(java.text.Normalizer.normalize(candidate.strip(), java.text.Normalizer.Form.NFKC));
            if (!m.matches()) continue;
            String suffix = AtosLibrary.express(m.group(1).strip());
            if (!suffix.isEmpty()) {
                String audio = AtosLibrary.clip(profile.prefix() + suffix).id();
                return info.detail(new Details(audio, m.group(2) == null ? 0 : Integer.parseInt(m.group(2)),
                    info.details().stops(), info.details().second()));
            }
        }
        return info;
    }

    static Pair stop(MinecraftServer server, Profile p, String name) {
        var words = BroadcastRules.wordSnapshot();
        String base = name.strip().replaceFirst("行き?$", "");
        return AtosLibrary.destination(server, words, p, base);
    }

    static Details request(MinecraftServer server, Profile p, String express, int number, String stops, String via) {
        String id = "";
        if (!express.isBlank()) {
            var custom = AtosLibrary.word(server, BroadcastRules.wordSnapshot(), Var.CATEGORY, "愛称:" + express);
            String suffix = AtosLibrary.express(express);
            if (custom.present()) id = custom.ja();
            else if (!suffix.isEmpty()) id = AtosLibrary.clip(p.prefix() + suffix).id();
            else throw new IllegalArgumentException("未登録の愛称　" + express);
        }
        List<Pair> list = new ArrayList<>();
        if (!stops.isBlank()) {
            for (String name : stops.split("[,、・]", -1)) {
                var pair = stop(server, p, name);
                if (!pair.present()) throw new IllegalArgumentException("未登録の停車駅　" + name);
                list.add(pair);
            }
        }
        Pair second = via.isBlank() ? NONE : stop(server, p, via);
        if (!via.isBlank() && !second.present()) throw new IllegalArgumentException("未登録の行先　" + via);
        return new Details(id, number, list, second);
    }
}
