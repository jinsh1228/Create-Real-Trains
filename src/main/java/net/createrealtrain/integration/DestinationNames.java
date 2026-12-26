package net.createrealtrain.integration;

import net.createtraincontrol.lcd.train.ScheduleSigns;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Passenger-facing names for Create station keys. World-specific CFS spellings take precedence. */
final class DestinationNames {
    private static final Map<String, String> YAMANOTE = Map.ofEntries(
        Map.entry("東京","Tōkyō"), Map.entry("神田","Kanda"), Map.entry("秋葉原","Akihabara"),
        Map.entry("御徒町","Okachimachi"), Map.entry("上野","Ueno"), Map.entry("鶯谷","Uguisudani"),
        Map.entry("日暮里","Nippori"), Map.entry("西日暮里","Nishi-Nippori"), Map.entry("田端","Tabata"),
        Map.entry("駒込","Komagome"), Map.entry("巣鴨","Sugamo"), Map.entry("大塚","Ōtsuka"),
        Map.entry("池袋","Ikebukuro"), Map.entry("目白","Mejiro"), Map.entry("高田馬場","Takadanobaba"),
        Map.entry("新大久保","Shin-Ōkubo"), Map.entry("新宿","Shinjuku"), Map.entry("代々木","Yoyogi"),
        Map.entry("原宿","Harajuku"), Map.entry("渋谷","Shibuya"), Map.entry("恵比寿","Ebisu"),
        Map.entry("目黒","Meguro"), Map.entry("五反田","Gotanda"), Map.entry("大崎","Ōsaki"),
        Map.entry("品川","Shinagawa"), Map.entry("高輪ゲートウェイ","Takanawa Gateway"), Map.entry("田町","Tamachi"),
        Map.entry("浜松町","Hamamatsuchō"), Map.entry("新橋","Shimbashi"), Map.entry("有楽町","Yūrakuchō"),
        Map.entry("清瀬","Kiyose"), Map.entry("秋津","Akitsu"), Map.entry("所沢","Tokorozawa"),
        Map.entry("小手指","Kotesashi"), Map.entry("飯能","Hanno"), Map.entry("豊島園","Toshimaen"),
        Map.entry("西武球場前","Seibukyujo-mae"), Map.entry("西武秩父","Seibu-Chichibu"), Map.entry("保谷","Hoya"),
        Map.entry("東久留米","Higashi-Kurume"), Map.entry("ひばりヶ丘","Hibarigaoka"),
        Map.entry("石神井公園","Shakujii-koen"), Map.entry("練馬","Nerima"), Map.entry("東長崎","Higashi-Nagasaki"));
    private static final Map<String, String> SERVICES = Map.of("試運転","TEST RUN","回送","OUT OF SERVICE",
        "臨時","EXTRA","団体","PARTY");
    // The timetable exposes a single line label. Explicit bilingual names and the
    // world's CTCS spellings take precedence over these common JR line names.
    private static final Map<String,String> LINES = Map.ofEntries(
        Map.entry("山手線","Yamanote Line"), Map.entry("山手快速線","Yamanote Rapid Line"),
        Map.entry("中央線","Chuo Line"),
        Map.entry("中央線快速","Chuo Line (Rapid)"), Map.entry("中央線快速電車","Chuo Line (Rapid)"),
        Map.entry("中央・総武線各駅停車","Chuo-Sobu Line (Local)"), Map.entry("中央・総武線","Chuo-Sobu Line"),
        Map.entry("横須賀線","Yokosuka Line"), Map.entry("総武快速線","Sobu Line (Rapid)"),
        Map.entry("総武線快速","Sobu Line (Rapid)"), Map.entry("総武本線","Sobu Main Line"),
        Map.entry("横須賀線・総武快速線","Yokosuka / Sobu Line (Rapid)"),
        Map.entry("横須賀・総武快速線","Yokosuka / Sobu Line (Rapid)"),
        Map.entry("京浜東北線","Keihin-Tohoku Line"), Map.entry("根岸線","Negishi Line"),
        Map.entry("京浜東北・根岸線","Keihin-Tohoku / Negishi Line"),
        Map.entry("上野東京ライン","Ueno-Tokyo Line"), Map.entry("湘南新宿ライン","Shonan-Shinjuku Line"),
        Map.entry("埼京線","Saikyo Line"), Map.entry("川越線","Kawagoe Line"),
        Map.entry("宇都宮線","Utsunomiya Line"), Map.entry("高崎線","Takasaki Line"),
        Map.entry("東海道線","Tokaido Line"), Map.entry("常磐線","Joban Line"),
        Map.entry("常磐線快速","Joban Line (Rapid)"), Map.entry("横浜線","Yokohama Line"),
        Map.entry("京葉線","Keiyo Line"), Map.entry("武蔵野線","Musashino Line"),
        Map.entry("南武線","Nambu Line"), Map.entry("青梅線","Ome Line"),
        Map.entry("内房線","Uchibo Line"), Map.entry("外房線","Sotobo Line"),
        Map.entry("成田線","Narita Line"), Map.entry("東急池上線","Tokyu Ikegami Line"));
    private static final int LIMIT = 120;

    record Name(String ja, String en) {
        Name {
            ja = bounded(ja);
            en = bounded(en);
        }
        String text(boolean english) { return english && !en.isBlank() ? en : ja; }
        void write(FriendlyByteBuf buf) { buf.writeUtf(ja,LIMIT); buf.writeUtf(en,LIMIT); }
        static Name read(FriendlyByteBuf buf) { return new Name(buf.readUtf(LIMIT),buf.readUtf(LIMIT)); }
    }

    record Route(Name current, Name next, Name terminal) {
        void write(FriendlyByteBuf buf) { current.write(buf); next.write(buf); terminal.write(buf); }
        static Route read(FriendlyByteBuf buf) { return new Route(Name.read(buf),Name.read(buf),Name.read(buf)); }
    }

    private DestinationNames() {}

    static Name line(StationNames names,String raw) {
        int split=raw.indexOf('|');
        String ja=(split<0 ? raw : raw.substring(0,split)).strip();
        String en=split<0 ? "" : raw.substring(split+1).strip();
        if (en.isBlank() && !ja.isBlank() && names!=null) en=names.of(ja).en();
        if (en.isBlank()) en=LINES.getOrDefault(ja,"");
        return new Name(ja,en);
    }

    static boolean isLine(Name name) { return LINES.containsKey(name.ja()); }

    private static String bounded(String value) {
        int end = Math.min(value.length(), LIMIT);
        if (end > 0 && Character.isHighSurrogate(value.charAt(end-1))) end--;
        return value.substring(0,end);
    }

    private static final java.util.regex.Pattern RAPID_PLATFORM =
        java.util.regex.Pattern.compile("(駒込|西日暮里)（快速[0-9]+）");

    static String stationBase(String key) {
        if (key.equals("田端（駒込方面）") || key.equals("田端（西日暮里方面）")) return "田端";
        var rapid=RAPID_PLATFORM.matcher(key);
        return rapid.matches() ? rapid.group(1) : key;
    }

    static Name station(StationNames names, String key) {
        var spelling = names.of(key);
        // Retain the unique Create key for routing and prefer a player's spelling over the base name.
        String base = stationBase(key);
        var common = key.equals(base) ? spelling : names.of(base);
        String ja = spelling.kanji().isBlank() ? common.kanji() : spelling.kanji();
        if (ja.isBlank()) {
            ja=base.replaceFirst("^\\[[A-Za-z]{1,3}[ -]?[0-9]{1,3}\\]\\s*(?=\\S)", "");
        }
        String en = spelling.en().isBlank() ? common.en() : spelling.en();
        if (en.isBlank()) en = YAMANOTE.getOrDefault(ja, "");
        if (en.isBlank() && ja.codePoints().allMatch(c -> !Character.isLetter(c)
                || Character.UnicodeScript.of(c) == Character.UnicodeScript.LATIN)) en = ja;
        return new Name(ja,en);
    }

    static boolean isService(String name) { return SERVICES.containsKey(name); }

    static Name destination(StationNames names, String title) {
        if (isService(title)) return new Name(title,SERVICES.get(title));
        if (!names.of(title).isEmpty()) return station(names,title);
        if (LINES.containsKey(title) || title.contains("|")) return line(names,title);
        String suffix = title.endsWith("方面") ? "方面" : title.endsWith("行き") ? "行き" : title.endsWith("行") ? "行" : "";
        String body = title.substring(0,title.length()-suffix.length());
        List<String> stops = new ScheduleSigns.Signs(body,null).directionStations();
        if (stops.isEmpty()) return station(names,title);
        var parts = stops.stream().map(key -> station(names,key)).toList();
        String ja = parts.stream().map(Name::ja).collect(Collectors.joining("・")) + suffix;
        String en = parts.stream().anyMatch(p -> p.en().isBlank()) ? ""
            : parts.stream().map(Name::en).collect(Collectors.joining(" & "));
        return new Name(ja,en);
    }
}
