package net.createtraincontrol.client.mascon;

/** Local cab indications only. The train controller remains authoritative for all braking. */
final class AtcBell {
    // Manual acknowledgements normally arrive every two ticks, onboard data every five.
    private static final int STALE_TICKS = 15;
    private static final int GROUP_TICKS = 6;
    private static final int AUTOMATIC = 2;
    private record Reading(long tick, int cab, int mode, int aspect, boolean braking, int kmh, int ceiling, boolean curve) {}

    private Reading previous;
    private long lastBell;
    private boolean approach;

    boolean approach() {
        return approach;
    }

    void reset() {
        previous = null;
    }

    void endAutomatic() {
        if (previous != null && previous.mode == AUTOMATIC) reset();
    }

    void endManual() {
        if (previous != null && previous.mode != AUTOMATIC) reset();
    }

    /** Speeds in the mascon packet are blocks per tick. Infinity explicitly lifts a sign. */
    boolean manual(long tick, int cab, int reverser, int ats, int aspect, double limit, double maximum) {
        return manual(tick, cab, reverser, ats, aspect, limit, maximum, Double.POSITIVE_INFINITY, 0);
    }

    boolean manual(long tick, int cab, int reverser, int ats, int aspect, double limit, double maximum,
                   double pattern, double speed) {
        if ((ats != 1 && ats != 2) || (reverser != 1 && reverser != -1)
                || !(limit >= 0) || !(maximum > 0) || !Double.isFinite(maximum)) {
            endManual();
            return false;
        }
        int sign = Double.isInfinite(limit) ? Integer.MAX_VALUE : (int) Math.round(limit * 72);
        // The warning precedes intervention. Hysteresis prevents a held speed near the
        // computed curve from repeatedly firing it. Never use the line ceiling itself.
        boolean held = previous != null && previous.cab == cab && previous.mode == reverser
            && previous.curve && tick >= previous.tick && tick - previous.tick <= STALE_TICKS;
        boolean near = pattern >= 0 && pattern * 72 < Math.min(maximum, limit) * 72 - .5
            && Math.abs(speed) * 72 > 1 && (pattern - Math.abs(speed)) * 72 <= (held ? 10 : 5);
        return accept(new Reading(tick, cab, reverser, aspect, ats == 2, sign, (int) Math.round(maximum * 72), near));
    }

    /** Automatic driving sends the rounded cab display in km/h, including a continuous braking curve. */
    boolean automatic(long tick, int cab, boolean stop, boolean braking, int pattern, int ceiling) {
        if (pattern < 0 || ceiling <= 0) {
            endAutomatic();
            return false;
        }
        return accept(new Reading(tick, cab, AUTOMATIC, stop ? 3 : 1, braking, Math.min(pattern, ceiling), ceiling, false));
    }

    private boolean accept(Reading next) {
        var old = previous;
        previous = next;
        if (old == null || old.cab != next.cab || old.mode != next.mode
                || next.tick < old.tick || next.tick - old.tick > STALE_TICKS) {
            lastBell = next.tick - GROUP_TICKS;
            return false;
        }
        boolean aspect = valid(old.aspect) && valid(next.aspect) && old.aspect != next.aspect;
        boolean limit;
        if (next.mode == AUTOMATIC) {
            // A five-tick sample changes by about 1 km/h during a service stop. Ring at the
            // boundary of a restriction and at distinct steps, never at every rounded digit.
            limit = old.aspect != 3 && next.aspect != 3
                && ((old.kmh < old.ceiling) != (next.kmh < next.ceiling) || Math.abs(old.kmh - next.kmh) >= 5);
        } else {
            // Compare both signs at the same ceiling. Available traction alone can change maximum.
            limit = Math.min(old.kmh, next.ceiling) != Math.min(next.kmh, next.ceiling);
        }
        boolean entering = next.curve && !old.curve && !old.braking;
        boolean intervention = next.braking && !old.braking && !old.curve;
        if (!(aspect || limit || entering || intervention || old.braking && !next.braking)
                || next.tick - lastBell < GROUP_TICKS) return false;
        approach = entering || intervention
            || next.mode == AUTOMATIC && !aspect && old.kmh >= old.ceiling && next.kmh < next.ceiling;
        lastBell = next.tick;
        return true;
    }

    private static boolean valid(int aspect) {
        return aspect >= 1 && aspect <= 3;
    }
}
