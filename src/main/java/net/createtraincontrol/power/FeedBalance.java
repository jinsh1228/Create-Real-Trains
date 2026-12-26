package net.createtraincontrol.power;

/** Per-server gameplay scale. Distances are track metres; loads and capacities are kW. */
record FeedBalance(int dc600, int dc1500, int ac20, int ac25, double idle, double loaded, boolean explicitNeutral) {
    static final FeedBalance DEFAULT = new FeedBalance(1800, 5000, 30000, 37500, .06, .13, false);
    static volatile FeedBalance active = DEFAULT;

    double voltage(int nominal, double distance, double demand, double total, double capacity) {
        double range = switch (nominal) {
            case 600 -> dc600;
            case 20_000 -> ac20;
            case RailPower.SHINKANSEN_VOLTS -> ac25;
            default -> dc1500;
        };
        // The 25 kV supply serves a 9.6 MW set with converter losses. Do not count it as
        // three and a half suburban sets simply because the nominal power is higher.
        double reference = nominal == RailPower.SHINKANSEN_VOLTS ? 10_500 : 3000;
        double drop = distance / range * (idle + loaded * Math.max(0, demand) / reference);
        double ratio = Math.min(1, capacity / Math.max(1, total));
        return nominal * Math.max(0, 1 - drop) * ratio;
    }
}
