package net.createtraincontrol.wayside;

/** Each row is a lens mask from top to bottom. Order: R, YY, Y, YG, G. */
enum Kind {
    THREE("--R", "--R", "-Y-", "-Y-", "G--"),
    FOUR("-R--", "-R--", "--Y-", "Y--G", "---G"),
    FIVE("--R--", "Y--Y-", "---Y-", "-Y--G", "----G"),
    SHUNT("WW-", "WW-", "WW-", "WW-", "W-W"),
    NAME, ROUTE, DEPARTURE, HOME, MATRIX, YARD, ATS, BRIDGE, MAST;

    boolean route() {
        return this == ROUTE || this == DEPARTURE || this == HOME || this == MATRIX || this == YARD;
    }

    String initialLabel() {
        return switch (this) {
            case NAME -> "一場";
            case DEPARTURE, HOME -> "↑";
            default -> "1";
        };
    }

    /** Lens bits are in reading order. On the nine-lamp face the stem is opposite the exit. */
    int routeMask(String selection) {
        if (this == DEPARTURE) {
            return switch (selection) {
                case "←", "左", "L", "1" -> 0b1011;
                case "↑", "直", "中", "C", "2" -> 0b1010;
                case "→", "右", "R", "3" -> 0b1110;
                default -> 0;
            };
        }
        if (this == HOME) {
            return switch (selection) {
                case "←", "左", "L", "1" -> 0b100_100_111;
                case "↑", "直", "中", "C", "2" -> 0b010_010_010;
                case "→", "右", "R", "3" -> 0b001_001_111;
                default -> 0;
            };
        }
        return 0;
    }

    private final String[] masks;

    Kind(String... masks) {
        this.masks = masks;
    }

    boolean head() {
        return masks.length > 0;
    }

    boolean structure() {
        return this == BRIDGE || this == MAST;
    }

    String lamps(int power) {
        return masks[power == 0 ? 0 : power <= 3 ? 1 : power <= 7 ? 2 : power <= 11 ? 3 : 4];
    }

    boolean permits(int power) {
        return head() && !lamps(power).equals(masks[0]);
    }
}
