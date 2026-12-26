package net.createrealtrain;

/**
 * Walkable E5 accommodation. Coordinates are relative to the rail midpoint in
 * tools/e5_interior.py. The driver's seat must remain the last logical seat.
 */
public final class E5InteriorLayout {
    private static final double[] STANDARD = {-2.34, -1.45, -.56, 1.45, 2.34};
    private static final double[] GREEN = {-2.19, -1.11, 1.11, 2.19};
    // E514 faces the opposite end of the consist, so its A seat is on +X.
    private static final double[] GRAN = {1.87, -.62, -2.02};

    private E5InteriorLayout() {}

    public static int rows(int number) {
        return switch (number) {
            case 1, 10 -> 6;
            case 3, 7 -> 17;
            case 5 -> 12;
            case 9 -> 14;
            default -> 20;
        };
    }

    public static double first(int number) {
        return switch (number) {
            case 1 -> 5.6;
            case 3, 7 -> -16;
            case 5 -> -13;
            case 9 -> -12.8;
            case 10 -> 4.9;
            default -> -16.435;
        };
    }

    public static double pitch(int number) {
        return number == 10 ? 2.29 : number == 9 ? 1.98 : 1.73;
    }

    /** Rack centre in car coordinates. The Green Car has its rack beyond row 14. */
    public static double baggageZ(int number) {
        if (number == 9) return 14.69;
        return number >= 1 && number <= 8 ? first(number) : Double.NaN;
    }

    public static int baggageSide(int number) {
        return number == 9 ? -1 : number >= 1 && number <= 8 ? 1 : 0;
    }

    static boolean occupied(int number, int row, int column) {
        if (number == 10) {
            return column < 3;
        }
        if (number == 9) {
            return column < 4 && (row != 14 || column != 2);
        }
        if (row == 1 && column >= 3) return false;
        // The U4 layout retains 11CDE and 12DE. Only 12C is absent on car 5.
        return column != 2 || !(number == 1 && row == 6 || number == 5 && row == 12);
    }

    private static double panelX(int column) {
        // The single A seat and the paired B/C seats have a narrow silver control strip.
        return GRAN[column] + (column == 1 ? -.59 : .59);
    }

    static int panel(E235Layout plan, net.minecraft.world.phys.Vec3 point) {
        int row = (int) Math.round(((point.z - plan.origin.z) / plan.scaleXZ - first(10) - .42) / pitch(10));
        if (row < 0 || row >= 6) return -1;
        double z = first(10) + row * pitch(10);
        for (int column = 0; column < GRAN.length; column++) {
            double x = panelX(column);
            if (plan.box(x - .096, 3.14, z + .13, x + .096, 3.278, z + .65).inflate(.017).contains(point))
                return row * 3 + column;
        }
        return -1;
    }

    public static double aisle(int number) {
        return number == 10 ? .55 : number == 9 ? 0 : .45;
    }

    public static double divider(int number, int id) {
        return id == 13 ? first(number) - (number == 10 ? 1.22 : 1.13)
            : first(number) + (rows(number) - 1) * pitch(number) + (number == 10 ? 1.24 : 1.13);
    }

    static void install(E235Layout plan, int number, boolean legacyDeck) {
        double[] columns = number == 10 ? GRAN : number == 9 ? GREEN : STANDARD;
        double half = number == 10 ? .64 : number == 9 ? .52 : .44;
        double reach = number == 10 ? .56 : .42;
        int direction = number == 10 ? -1 : 1;
        int count = rows(number);
        double start = first(number);
        partition(plan, divider(number, 13), aisle(number));
        partition(plan, divider(number, 14), aisle(number));

        for (int i = 0; i < count; i++) {
            double z = start + i * pitch(number);
            int row = number == 10 ? count - i : i + 1;
            for (int column = 0; column < columns.length; column++) {
                if (!occupied(number, row, column)) {
                    continue;
                }
                double x = columns[column];
                plan.seat(x, 2.79, z, reach * 2);
                plan.solid(plan.box(x - half, 2, z - reach, x + half, 2.79, z + reach));
                plan.solid(plan.box(x - half, 2.79, z + direction * .29,
                    x + half, 4.03, z + direction * (number == 10 ? 1.045 : .51)));
                if (number == 10) {
                    double panel = panelX(column);
                    plan.solid(plan.box(panel - .087, 2.3, z - .22, panel + .087, 3.251, z + .637));
                }
            }
        }
        int side = baggageSide(number);
        if (side != 0) {
            luggage(plan, baggageZ(number), number == 9 ? .543 : .63, side);
        }
        switch (number) {
            case 1 -> {
                sideRooms(plan, legacyDeck ? .09 : 1.91, 4.02);
                facilities(plan, 18.45, 21.45, false);
            }
            case 3, 7 -> facilities(plan, 15.7, 21.45, false);
            case 5 -> {
                sideRooms(plan, -21.45, -17.25);
                sideRooms(plan, 7.75, 12.24);
                facilities(plan, 15.24, 21.45, true);
            }
            case 9 -> {
                sideRooms(plan, -21.45, -14.33);
                facilities(plan, 17.75, 21.45, true);
            }
            case 10 -> sideRooms(plan, 18.22, 21.45);
            default -> {
                // Even ordinary cars have an open deck at each end.
            }
        }
        if (number == 1 || number == 10) {
            plan.solid(plan.desk);
            plan.solid(plan.box(-1.55, 2, -8.17, .45, 2.28, -6.76));
            plan.solid(plan.box(-1.01, 2.28, -7.85, -.09, 3.04, -6.99));
            plan.seat(-.55, 3.04, -7.42, .86);
        }
    }

    private static void luggage(E235Layout plan, double z, double reach, int side) {
        plan.baggageRack(plan.box(side * 1.03, 2, z - reach, side * 2.79, 4.42, z + reach));
    }

    private static void partition(E235Layout plan, double z, double aisle) {
        // Moving leaves are appended after the original surface profiles.
        plan.solid(plan.box(-2.86, 2, z - .075, aisle - .75, 5.8, z + .075));
        plan.solid(plan.box(aisle + .75, 2, z - .075, 2.86, 5.8, z + .075));
        plan.solid(plan.box(aisle - .75, 4.99, z - .075, aisle + .75, 5.8, z + .075));
    }

    private static void sideRooms(E235Layout plan, double from, double to) {
        for (int side = -1; side <= 1; side += 2) {
            plan.solid(plan.box(side * .86, 2, from, side * 2.85, 5.8, to));
        }
    }

    private static void facilities(E235Layout plan, double from, double to, boolean accessible) {
        double split = from + (to - from) * (accessible ? .37 : .43);
        sideRooms(plan, split, to);
        for (int side = -1; side <= 1; side += 2) {
            plan.solid(plan.box(side * 1.59, 2, from, side * 2.85, 3.37, split));
        }
    }
}
