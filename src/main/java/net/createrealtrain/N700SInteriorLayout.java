package net.createrealtrain;

/**
 * J13, post S Work conversion. Local coordinates increase towards Tokyo,
 * except on car 16 whose entire body is rotated. See tools/n700s_interior.py.
 */
public final class N700SInteriorLayout {
    private static final int[] ROWS = {0, 13,20,17,20,18,20,15,17,16,17,13,20,18,20,16,15};
    private static final double[] FIRST = {0, -7.15,-17.1,-15.3,-17.1,-17.1,-17.1,-17.1,
        -15.9,-17.85,-16.9,-13.76,-17.1,-17.1,-17.1,-15.3,-7.15};
    private static final double[] ORDINARY = {-2.34,-1.45,-.56,1.45,2.34};
    private static final double[] GREEN = {-2.195,-1.105,1.105,2.195};
    public static final double DRIVER_Z = -15.45, DRIVER_X = -.56, DRIVER_Y = 3.30;
    public static final double CAB_WALL = -10.66;

    private N700SInteriorLayout() {}

    public static boolean green(int number) { return number >= 8 && number <= 10; }
    public static int rows(int number) { return ROWS[number]; }
    public static double first(int number) { return FIRST[number]; }
    public static double pitch(int number) {
        return green(number) ? 2.0 : number == 1 ? 1.775 : number == 16 ? 1.73 : 1.8;
    }
    public static double aisle(int number) {
        return green(number) ? 0 : number == 16 ? -.445 : .445;
    }
    public static double divider(int number, int id) {
        double clearance = green(number) ? 1.30 : 1.13;
        return id == 13 ? first(number) - clearance
            : first(number) + (rows(number) - 1) * pitch(number) + (number == 1 ? 1.03 : clearance);
    }
    public static double baggageZ(int number) {
        return switch (number) {
            case 3, 5, 7, 9, 13, 15 -> 17.86;
            default -> Double.NaN;
        };
    }
    public static int baggageSide(int number) { return Double.isNaN(baggageZ(number)) ? 0 : -1; }

    /** Row numbers are one-based, columns A through E are zero-based. */
    public static boolean occupied(int number, int row, int column) {
        if (row < 1 || row > rows(number) || column < 0 || column >= (green(number) ? 4 : 5)) return false;
        if (number == 7 && column == 1 && row >= 6 && row <= 10) return false;
        return number != 11 || row < 11 || column < 2;
    }

    static void install(E235Layout plan, int number) {
        int direction = number == 16 ? -1 : 1;
        double[] cols = green(number) ? GREEN : ORDINARY;
        double half = green(number) ? .535 : .44;
        double front = divider(number, 13);
        double rear = divider(number, 14);
        partition(plan, front, aisle(number));
        partition(plan, rear, aisle(number));
        for (int i = 0; i < rows(number); i++) {
            double z = first(number) + i * pitch(number);
            int row = number == 16 ? rows(number) - i : i + 1;
            for (int col = 0; col < cols.length; col++) {
                double x = cols[col] * direction;
                if (!occupied(number, row, col)) {
                    // A solid table occupies the centre of each S Work P pair.
                    if (number == 7) {
                        plan.solid(plan.box(x - .418, 2, z - .39, x + .418, 3.12, z + .45));
                        plan.solid(plan.box(x - .037, 3.12, z - .32, x + .037, 4.06, z + .43));
                    }
                    continue;
                }
                plan.seat(x, 2.79, z, .84);
                plan.solid(plan.box(x - half, 2, z - .42, x + half, 2.79, z + .42));
                plan.solid(plan.box(x - half, 2.79, z + direction * .285,
                    x + half, green(number) ? 4.215 : 4.12, z + direction * .595));
            }
        }
        if (baggageSide(number) != 0) {
            double z = baggageZ(number);
            plan.baggageRack(plan.box(-2.79, 2, z - .63, -1.03, 4.42, z + .63));
        }
        switch (number) {
            case 1, 3, 5, 7, 9, 13, 15 -> {
                if (number == 3 || number == 15) rooms(plan, -21.45, -18.96);
                if (number == 7) rooms(plan, 11.65, 16.94);
                facilities(plan, number == 9 ? 16.05 : number == 15 ? 15.31 : 17.14, number == 1);
            }
            case 8 -> rooms(plan, -21.45, front - .14);
            case 10 -> rooms(plan, rear + .14, 21.45);
            case 11 -> {
                rooms(plan, -21.45, -17.85);
                rooms(plan, rear + .14, 12.84);
                plan.solid(plan.box(.86, 2, 15.30, 2.85, 5.68, 21.46));
                plan.solid(plan.box(-2.85, 2, 15.30, -1.56, 3.40, 17.80));
                plan.solid(plan.box(-2.85, 2, 17.80, -.86, 5.68, 21.46));
            }
            default -> { /* Open vestibules at both ends. */ }
        }
        if (number == 9) plan.solid(plan.box(-2.85, 2, -21.45, -.86, 5.68, front - .14));
        if (number == 1 || number == 16) {
            plan.solid(plan.desk);
            plan.solid(plan.box(-2.477, 2, -12.71, 2.477, 2.132, -12.205));
            plan.solid(plan.box(-2.67, 2, -17.56, 2.67, 2.26, -12.50));
            plan.solid(plan.box(-1.49, 2.26, -16.11, .39, 2.52, -14.80));
            plan.solid(plan.box(-1.02, 2.52, -15.89, -.10, 3.30, -15.03));
            // The driver is intentionally the last seat in each cab car.
            plan.seat(DRIVER_X, DRIVER_Y, DRIVER_Z, .86);
        }
    }

    private static void partition(E235Layout plan, double z, double x) {
        plan.solid(plan.box(-2.86, 2, z - .075, x - .75, 5.80, z + .075));
        plan.solid(plan.box(x + .75, 2, z - .075, 2.86, 5.80, z + .075));
        plan.solid(plan.box(x - .75, 4.99, z - .075, x + .75, 5.80, z + .075));
    }

    private static void rooms(E235Layout plan, double from, double to) {
        for (int s : new int[] {-1, 1}) plan.solid(plan.box(s * .86, 2, from, s * 2.85, 5.68, to));
    }

    private static void facilities(E235Layout plan, double start, boolean firstCar) {
        plan.solid(plan.box(.86, 2, start, 2.85, 5.68, 21.45));
        plan.solid(plan.box(-2.85, 2, firstCar ? start : 18.55, -1.56, 3.40, 20.05));
        plan.solid(plan.box(-2.85, 2, 20.05, -.86, 5.68, 21.45));
    }
}
