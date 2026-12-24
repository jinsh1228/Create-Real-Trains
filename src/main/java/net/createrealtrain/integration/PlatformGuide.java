package net.createrealtrain.integration;

import com.google.gson.Gson;
import java.io.Reader;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

/** Optional platform plans. Positions are car numbers (the centre of car 3 is 3.0), independent of viewing side. */
record PlatformGuide(String station, String code, int cars, boolean matchPlainName, List<Exit> exits) {
    record Exit(String ja, String en, double stairs, double lift, double escalator, double stairs2) {
        double[] positions() { return new double[]{stairs,lift,escalator,stairs2}; }
    }

    private record Key(String station,String code,int cars) {}
    private static Map<Key,PlatformGuide> plans=Map.of();

    static void load(Reader input) {
        var result=new HashMap<Key,PlatformGuide>();
        for (var plan:new Gson().fromJson(input,PlatformGuide[].class)) {
            if (plan.station==null || plan.station.isBlank() || plan.code==null || plan.cars<1
                || plan.exits==null || plan.exits.isEmpty() || plan.exits.size()>4)
                throw new IllegalArgumentException("Invalid platform plan for "+plan.station);
            for (var exit:plan.exits) {
                if (exit.ja==null || exit.en==null || exit.ja.isBlank() || exit.ja.length()>64 || exit.en.length()>120)
                    throw new IllegalArgumentException("Invalid exit label for "+plan.station);
                boolean present=false;
                for (double number:exit.positions()) {
                    if (number==0) continue;
                    if (!Double.isFinite(number) || number<.5 || number>plan.cars+.5)
                        throw new IllegalArgumentException("Exit outside train at "+plan.station);
                    present=true;
                }
                if (!present) throw new IllegalArgumentException("Missing exit position at "+plan.station);
            }
            result.put(new Key(plan.station,plan.code,plan.cars),plan);
            if (plan.matchPlainName) result.put(new Key(plan.station,"",plan.cars),plan);
        }
        plans=Map.copyOf(result);
    }

    static void clear() { plans=Map.of(); }

    static PlatformGuide find(String station,String code,int cars) {
        return plans.get(new Key(station,code,cars));
    }
}
