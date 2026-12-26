package net.createrealtrain.integration;

import net.createtraincontrol.lcd.train.StationNames;
import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.DestinationNames.Route;

import java.util.regex.Pattern;

/** Passenger-facing pages shared by the front and side LEDs. Never change the Create station keys. */
record E235Destination(Name line, Name terminal, Name next, boolean rapid, boolean heading) {
    // The server has already supplied any explicit spellings. For stripped platform and
    // service labels, reuse the normal bilingual fallback without loading a world.
    private static final StationNames DEFAULTS = new StationNames();
    private static final Name EMPTY = new Name("", "");
    private static final E235Destination OFF = new E235Destination(EMPTY,
        new Name("回送", "OUT OF SERVICE"), EMPTY, false, false);
    private static final Pattern CONSIST = Pattern.compile("(?:(.+?線)\\s+)?(?:E235系?|快速)?\\s*トウ[0-9]+編成");

    static E235Destination of(OnboardSystems.State state) {
        if (state == null) return OFF;
        var info = state.info();
        return resolve(state.route(), info.lineName(), info.service(), info.loop(), info.loopHeading());
    }

    static E235Destination resolve(Route route, Name line, String service, boolean loop, Name heading) {
        Name terminal = route.terminal();
        if (DestinationNames.isService(terminal.ja()))
            return new E235Destination(EMPTY, terminal, EMPTY, false, false);
        // Unassigned lines in the original six-train save fall back to Create's fleet labels.
        boolean rapid = service.equals("快速") || service.equalsIgnoreCase("Rapid")
            || terminal.ja().startsWith("快速 ") || line.ja().contains(" 快速 トウ")
            || line.ja().equals("山手快速線") || route.next().ja().contains("（快速")
                && !DestinationNames.stationBase(route.next().ja()).equals(route.next().ja());
        var fleet = CONSIST.matcher(line.ja());
        if (fleet.matches()) line = fleet.group(1) == null ? EMPTY : DestinationNames.line(null, fleet.group(1));
        else if (line.ja().startsWith("E235-") || line.ja().equals("E235系")) line = EMPTY;
        if (CONSIST.matcher(terminal.ja()).matches()) terminal = EMPTY;
        Name next = station(route.next());
        if (DestinationNames.isLine(terminal)) {
            line = terminal;
            terminal = EMPTY;
        }
        boolean ring = loop && !heading.ja().isBlank();
        if (ring) terminal = heading;
        else if (terminal.ja().isBlank() || terminal.equals(line)) terminal = next;
        else terminal = station(terminal);
        if (terminal.ja().isBlank()) {
            if (line.ja().isBlank()) return OFF;
            terminal = line;
        }
        String target = terminal.ja();
        if (target.equals(next.ja()) || target.equals(next.ja()+"行") || target.equals(next.ja()+"行き"))
            next = EMPTY;
        return new E235Destination(line, terminal, next, rapid, ring);
    }

    private static Name station(Name name) {
        String text = name.ja();
        if (text.isBlank()) return EMPTY;
        if (text.startsWith("快速 ")) text = text.substring(3).strip();
        text = DestinationNames.stationBase(text);
        if (text.equals(name.ja())) return name;
        if (!name.en().isBlank()) return new Name(text, name.en());
        return DestinationNames.destination(DEFAULTS, text);
    }

    boolean linePage(int page) {
        return !line.ja().isBlank() && (page == 0 || line.equals(terminal));
    }

    String text(int page) {
        if (linePage(page)) return line.ja();
        if (page == 2 && !terminal.en().isBlank()) return terminal.en();
        return rapid ? "快速 " + terminal.ja() : terminal.ja();
    }
}
