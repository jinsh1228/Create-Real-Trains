package net.createrealtrain.integration;

import io.netty.buffer.Unpooled;
import net.createtraincontrol.lcd.train.StationNames;
import net.minecraft.network.FriendlyByteBuf;

/** CFS world overrides, unregistered stations, and the names sent across the Minecraft connection. */
public final class DestinationNamesQa {
    private DestinationNamesQa() {}

    public static void main(String[] args) {
        var names = new StationNames();
        names.set("loop.stop.3",StationNames.Spellings.clean("桜町","さくらまち","Sakura Town"));
        names.set("上野",StationNames.Spellings.clean("上野","うえの","Ueno Central"));
        var current = DestinationNames.station(names,"田端（駒込方面）");
        var next = DestinationNames.station(names,"loop.stop.3");
        var terminal = DestinationNames.destination(names,"loop.stop.3・上野方面");
        check(current.ja().equals("田端") && current.en().equals("Tabata"));
        check(next.ja().equals("桜町") && next.en().equals("Sakura Town"));
        check(terminal.ja().equals("桜町・上野方面") && terminal.en().equals("Sakura Town & Ueno Central"));
        check(DestinationNames.destination(names,"試運転").en().equals("TEST RUN"));
        check(DestinationNames.destination(names,"東京行").ja().equals("東京行"));
        check(DestinationNames.station(names,"未登録").text(true).equals("未登録"));
        var route = new DestinationNames.Route(current,next,terminal);
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            route.write(buf);
            check(route.equals(DestinationNames.Route.read(buf)) && buf.readableBytes()==0);
        } finally {
            buf.release();
        }
    }

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError("Unexpected CFS passenger information");
    }
}
