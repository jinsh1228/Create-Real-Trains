package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionWorld;
import net.createrealtrain.mixin.E235ContraptionWorldAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Body coordinates are measured from the rail under the centre of the car. The cab faces -Z.
 * Only the single car mesh is drawn. The clipped pieces below provide Create's block-local
 * walkable surfaces, ray targets and moving collisions, including partial door jambs. */
public final class E235Layout {
    public static final BlockPos ORIGIN = new BlockPos(0, -1, 12);
    static final BlockPos SCALED_ORIGIN = new BlockPos(0, -1, 9);
    // The standard Create straight rail head is at 5.54375 model pixels (z_ortho.json).
    public static final double RAIL_HEAD = 5.54375 / 16;
    public static final double COMPACT_HEIGHT = 5;
    public static final double COMPACT_SCALE = COMPACT_HEIGHT / 7;
    public static final Vec3 CENTER = Vec3.atLowerCornerOf(ORIGIN).add(.5, RAIL_HEAD, .5);
    public static final int BOGEY_SPACING = 18;
    public static final int CAR_PITCH = 26;
    public static final double CREW_DOOR_Z = -14.18;
    static final int OLD_BOGEY_SPACING = 24;
    public static final double[] PASSENGER_DOORS = {-10.66, -4.30, 4.40, 13.12};
    public static final int DOORS = 12;
    private static final double[] MOTOR_DOORS = {-13.04,-4.35,4.35,13.04};
    private static final double[] TRAILER_DOORS = {-11.85,-4.35,4.35,13.04};
    static final String TRAILER_KEY = "E235Trailer";
    static final List<Surfaces> PALETTE = new ArrayList<>();
    private static final Map<List<List<AABB>>,Integer> paletteIds = new LinkedHashMap<>();
    static final Map<Integer,Integer> closedProfiles = new LinkedHashMap<>();
    // Preserve 0.1.0 profile IDs and door targets for cars already in saved worlds.
    private static final E235Layout LEGACY_CAB = new E235Layout(false,true,1,1);
    private static final E235Layout TALL_CAB = new E235Layout(false,false,1,1), TALL_MOTOR = new E235Layout(true,false,1,1);
    private static final E235Layout SHORT_CAB, SHORT_MOTOR;
    static final E235Layout CAB, MOTOR;
    private static final E235Layout SEIBU_CAB, SEIBU_MOTOR;
    private static final E235Layout[] J_SERIES = new E235Layout[17];
    private static final E235Layout[] SHINKANSEN = new E235Layout[11];
    static final E235Layout TRAILER;
    private static final E235Layout LEGACY_COMPACT_CAB, LEGACY_COMPACT_MOTOR;
    static {
        // Append the hinged partition's profiles after the previous versions' full palette.
        // Its open leaf and the right-hand crew door share several Minecraft cells.
        TALL_CAB.hingedPartition();
        SHORT_CAB = new E235Layout(false,false,COMPACT_SCALE,1);
        SHORT_MOTOR = new E235Layout(true,false,COMPACT_SCALE,1);
        SHORT_CAB.hingedPartition();
        LEGACY_COMPACT_CAB = new E235Layout(false,false,COMPACT_SCALE,COMPACT_SCALE);
        LEGACY_COMPACT_MOTOR = new E235Layout(true,false,COMPACT_SCALE,COMPACT_SCALE);
        LEGACY_COMPACT_CAB.hingedPartition();
        CAB = new E235Layout(false,false,COMPACT_SCALE,COMPACT_SCALE,true);
        MOTOR = new E235Layout(true,false,COMPACT_SCALE,COMPACT_SCALE,true);
        CAB.hingedPartition();
        // Existing saves contain the original palette numbers. Allocate the wider deck last.
        CAB.sealGangwayDeck(1);
        MOTOR.sealGangwayDeck(-1);
        MOTOR.sealGangwayDeck(1);
        for (var cab : List.of(LEGACY_COMPACT_CAB, SHORT_CAB, TALL_CAB)) cab.sealGangwayDeck(1);
        for (var motor : List.of(LEGACY_COMPACT_MOTOR, SHORT_MOTOR, TALL_MOTOR)) {
            motor.sealGangwayDeck(-1);
            motor.sealGangwayDeck(1);
        }
        // The stock in existing saves keeps its exact surface IDs.
        SEIBU_CAB = new E235Layout(false);
        SEIBU_MOTOR = new E235Layout(true);
        TRAILER = new E235Layout(true,false,COMPACT_SCALE,COMPACT_SCALE,true,true);
        TRAILER.sealGangwayDeck(-1);
        TRAILER.sealGangwayDeck(1);
        for (var plan : List.of(LEGACY_CAB,TALL_CAB,TALL_MOTOR,SHORT_CAB,SHORT_MOTOR,LEGACY_COMPACT_CAB,
                LEGACY_COMPACT_MOTOR,CAB,MOTOR,TRAILER)) plan.sealRoof();
        // Only append profile IDs after every original body has been initialized.
        for (int n = 1; n <= 10; n++) {
            SHINKANSEN[n] = new E235Layout(n, true);
        }
        // All existing profile numbers are persistent. Append after the original ten cars.
        for (int n = 1; n <= 10; n++) {
            var prior = SHINKANSEN[n];
            if (n == 1) SHINKANSEN[n] = new E235Layout(n, false);
            SHINKANSEN[n].finishE5(n, prior);
        }
        // Append profiles so every existing block state retains its palette index.
        for (int n = 1; n <= 16; n++) {
            int key = Shinkansen.J + n;
            var plan = new E235Layout(key, false);
            plan.finishE5(key, plan);
            J_SERIES[n] = plan;
        }
        // Preserve all existing profiles, including J-series interiors and partitions.
        J_SERIES[1].rescueNose();
        J_SERIES[16].rescueNose();
    }
    // Kept for single-cab consumers and for testing the original car.
    static final Map<BlockPos,Cell> CELLS = CAB.cells;
    static final List<Seat> SEATS = CAB.seats;
    final Map<BlockPos,Cell> cells = new LinkedHashMap<>();
    final List<Seat> seats = new ArrayList<>();
    final List<List<BlockPos>> doorCells = new ArrayList<>();
    final double scaleY;
    final double scaleXZ;
    final Vec3 origin;
    private final boolean separatePartition;
    private final double[] passengerDoors;
    final AABB desk;
    final BlockPos controls;
    private final List<AABB> doorClosed = new ArrayList<>();
    private final List<List<AABB>> doorOpenTargets = new ArrayList<>();
    private final List<AABB> posters = new ArrayList<>();
    private AABB baggageTarget;
    final Map<BlockPos,Integer> previousDeckProfiles = new LinkedHashMap<>();
    private final Map<BlockPos,VoxelShape> roofCollisions = new LinkedHashMap<>();

    record Seat(BlockPos key, Vec3 cushion, AABB click) {}
    record Surfaces(VoxelShape closed, VoxelShape open, VoxelShape openTarget) {}
    static final class Cell {
        final List<AABB> fixed = new ArrayList<>(), closed = new ArrayList<>(), open = new ArrayList<>(), targets = new ArrayList<>();
        final List<AABB> partitionClosed = new ArrayList<>(), partitionOpen = new ArrayList<>(), partitionTargets = new ArrayList<>();
        int door = -1, palette, overlayDoor = -1, overlayPalette;
    }

    private E235Layout(boolean motor, boolean legacy, double scaleY, double scaleXZ) {
        this(motor,legacy,scaleY,scaleXZ,false);
    }

    private E235Layout(boolean motor, boolean legacy, double scaleY, double scaleXZ, boolean editablePosters) {
        this(motor,legacy,scaleY,scaleXZ,editablePosters,false);
    }

    private E235Layout(boolean motor, boolean legacy, double scaleY, double scaleXZ, boolean editablePosters, boolean trailer) {
        this.scaleY = scaleY;
        this.scaleXZ = scaleXZ;
        passengerDoors = trailer ? TRAILER_DOORS : motor ? MOTOR_DOORS : PASSENGER_DOORS;
        separatePartition = !motor && scaleXZ != 1;
        origin = Vec3.atBottomCenterOf(scaleXZ == 1 ? ORIGIN : SCALED_ORIGIN).add(0,RAIL_HEAD,0);
        desk = box(-2.15, 2.25, -16.95, .05, 3.73, -16.04);
        controls = BlockPos.containing(designPoint(-1.07,3.60,-16.40));
        for (int i = 0; i < DOORS; i++) {
            doorCells.add(new ArrayList<>());
            doorClosed.add(null);
            doorOpenTargets.add(new ArrayList<>());
        }
        solid(box(-2.56, 1.58, -17.16, 2.56, 2, 17.16));
        solid(box(-2.46, 5.79, -17.16, 2.46, 6.28, 17.16));
        if (!motor) solid(box(-2.50, 2, -17.24, 2.50, 5.80, -17.09));
        for (int side : new int[]{-1, 1}) {
            double wall = 2.53 * side;
            double previous = -17.16;
            for (int n = motor ? 0 : -1; n < 4; n++) {
                double z = n == -1 ? CREW_DOOR_Z : passengerDoors[n];
                double half = n == -1 ? .59 : 1.125;
                int id = n == -1 ? (side < 0 ? 8 : 9) : (side < 0 ? n : n + 4);
                solid(box(wall - .07, 2, previous, wall + .07, 5.82, z - half));
                solid(box(wall - .07, 5.32, z - half, wall + .07, 5.82, z + half));
                moving(id, box(wall - .06, 2, z-half, wall + .06, 5.32, z+half), false);
                if (n == -1) {
                    moving(id, box(wall, 2, z+half-.08, wall-side*1.17, 5.32, z+half), true);
                } else {
                    // The leaves retract into the wall pockets; either jamb can be used to close.
                    target(id, box(wall-.10, 2, z-half-.12, wall+.10, 5.32, z-half+.10));
                    target(id, box(wall-.10, 2, z+half-.10, wall+.10, 5.32, z+half+.12));
                }
                previous = z + half;
            }
            solid(box(wall-.07, 2, previous, wall+.07, 5.82, 17.16));
            bank(side, trailer ? -8.10 : motor ? -8.695 : -7.48, trailer ? 5 : motor ? 7 : 4);
            bank(side, motor ? 0 : .05, 7);
            bank(side, motor ? 8.695 : 8.76, 7);
        }
        bank(-1, motor ? 15.90 : 15.92, 3);
        if (motor) {
            bank(1, 15.90, 3);
            bank(-1, trailer ? -15.20 : -15.90, trailer ? 4 : 3);
        }
        endWall(motor ? -17.24 : -13.30, 10, motor ? .76 : .60, motor || legacy ? 0 : 1.46);
        endWall(motor ? 17.24 : 17.26, 11, .76, 0);
        if (!motor) {
            solid(desk);
            solid(box(-2.10, 2, -17.02, -.45, 2.27, -14.92));
            seat(-1.16, 2.96, -15.52, .65);
            solid(box(-1.52, 2.27, -15.88, -.80, 2.96, -15.16));
        }
        indexCells();
        if (legacy) return;
        // Extend the gangway threshold to meet the adjacent car at 36-block pitch.
        double threshold = scaleXZ == 1 ? 18 : CAR_PITCH / (2 * scaleXZ);
        solid(box(-.71,1.82,17.16,.71,2,threshold));
        if (motor) solid(box(-.71,1.82,-threshold,.71,2,-17.16));
        solid(box(-.38,.82,17.14,.38,1.31,17.77));
        solid(box(-.38,.82,-17.72,.38,1.31,-17.14));
        if (editablePosters) {
            for (int end = motor ? -1 : 1; end <= 1; end += 2) {
                for (int side : new int[]{-1,1}) solid(box(side*.76,2.015,end*17.24,side*.93,5.42,end*threshold));
                solid(box(-.93,5.32,end*17.24,.93,5.46,end*threshold));
            }
            for (int bay=0; bay<3; bay++) for (double dz : new double[]{-.42,.42}) {
                double z = (passengerDoors[bay]+passengerDoors[bay+1])/2 + dz;
                var frame = box(-.93,5.16,z-.035,.93,5.82,z+.035);
                posters.add(frame);
                solid(frame);
            }
        }
        indexCells();
    }

    private E235Layout(boolean motor) {
        scaleY = scaleXZ = COMPACT_SCALE;
        separatePartition = !motor;
        passengerDoors = motor ? Seibu2071.MOTOR_DOORS : Seibu2071.CAB_DOORS;
        origin = Vec3.atBottomCenterOf(SCALED_ORIGIN).add(0,RAIL_HEAD,0);
        desk = box(-2.17,2.0,-17.08,-.78,3.62,-15.88);
        controls = BlockPos.containing(designPoint(-1.25,3.47,-16.05));
        for (int id=0;id<=Seibu2071.FRONT_DOOR;id++) {
            doorCells.add(new ArrayList<>());
            doorClosed.add(null);
            doorOpenTargets.add(new ArrayList<>());
        }
        solid(box(-2.46,1.61,-17.20,2.46,2,17.20));
        solid(box(-2.42,5.76,-17.24,2.42,6.35,17.24));
        for (int side : new int[]{-1,1}) {
            double wall=side*2.46, previous=-17.20;
            for (int n=motor ? 0 : -1;n<4;n++) {
                boolean crew=n<0;
                double center=crew ? Seibu2071.CREW_Z : passengerDoors[n];
                double half=crew ? .51 : Seibu2071.DOOR_HALF;
                double top=crew ? 5.20 : 5.12;
                int id=crew ? (side<0 ? 8 : 9) : n+(side<0 ? 0 : 4);
                solid(box(wall-.07,2,previous,wall+.07,5.78,center-half));
                solid(box(wall-.07,top,center-half,wall+.07,5.78,center+half));
                moving(id,box(wall-.054,2,center-half,wall+.054,top,center+half),false);
                if (crew) moving(id,box(wall,2,center+half-.07,wall-side*1.02,top,center+half),true);
                else for (int edge : new int[]{-1,1}) {
                    double jamb=center+edge*half;
                    target(id,box(wall-.10,2,jamb-.10,wall+.10,top,jamb+.10));
                }
                previous=center+half;
            }
            solid(box(wall-.07,2,previous,wall+.07,5.78,17.20));
            for (int bay=0;bay<3;bay++) seibuBench(side,(passengerDoors[bay]+passengerDoors[bay+1])*.5,7);
            if (motor) seibuBench(side,-15.48,3);
            if (motor || side<0) seibuBench(side,15.50,3);
        }
        endWall(17.24,11,.76,0);
        if (motor) endWall(-17.24,10,.76,0);
        else {
            endWall(Seibu2071.PARTITION_Z,10,.60,1.42);
            solid(desk);
            solid(box(-2.20,2,-17.04,-.73,2.26,-14.98));
            seat(-1.45,2.91,-15.38,.67);
            solid(box(-1.81,2.25,-15.75,-1.09,2.91,-15.01));
            double z=Seibu2071.FRONT_Z, hinge=Seibu2071.FRONT_HINGE;
            solid(box(-2.49,2,z-.07,hinge,5.76,z+.07));
            solid(box(-hinge,2,z-.07,2.49,5.76,z+.07));
            solid(box(hinge,5.20,z-.07,-hinge,5.76,z+.07));
            moving(Seibu2071.FRONT_DOOR,box(hinge,2,z-.04,-hinge,5.20,z+.04),false);
            moving(Seibu2071.FRONT_DOOR,box(hinge-.06,2,z+hinge*2,hinge+.06,5.20,z),true);
        }
        // Couple the hinged and sliding end doors to the same deck geometry used by the bridge renderer.
        double end=CAR_PITCH/(2*scaleXZ);
        for (int sign : new int[]{-1,1})
            solid(box(-.45,.96,sign*17.18,.45,1.44,sign*17.90));
        for (int sign=motor ? -1 : 1;sign<=1;sign+=2) {
            solid(box(-.956,1.82,sign*17.19,.956,2.044,sign*end));
            for (int side : new int[]{-1,1}) solid(box(side*.76,2.04,sign*17.24,side*.93,5.42,sign*end));
        }
        for (int bay=0;bay<3;bay++) for (double dz : new double[]{-.38,.38}) {
            double z=(passengerDoors[bay]+passengerDoors[bay+1])*.5+dz;
            var frame=box(-.94,5.13,z-.025,.94,5.76,z+.025);
            posters.add(frame);
            solid(frame);
        }
        indexCells();
        if (!motor) hingedPartition(Seibu2071.PARTITION_HINGE,Seibu2071.PARTITION_Z,5.32);
    }

    static E235Layout e5(int number) {
        return Shinkansen.n700(number) ? J_SERIES[Shinkansen.car(number)] : SHINKANSEN[number];
    }

    private E235Layout(int number, boolean legacyDeck) {
        boolean cab = !Shinkansen.motor(number);
        boolean j = Shinkansen.n700(number);
        scaleY = scaleXZ = COMPACT_SCALE;
        origin = Vec3.atBottomCenterOf(E5.ORIGIN).add(0, RAIL_HEAD, 0);
        separatePartition = j && cab;
        passengerDoors = number == 1 && legacyDeck ? new double[]{17.2} : Shinkansen.doors(number);
        desk = j ? box(-1.68, 2.26, -17.35, 1.68, 4.08, -16.05) : box(-2.16, 2.25, -9.46, 2.16, 4.06, -8.05);
        controls = BlockPos.containing(j ? designPoint(-.56, 3.51, -16.22) : designPoint(-.55, 3.48, -8.29));
        for (int i = 0; i < (cab ? 13 : DOORS); i++) {
            doorCells.add(new ArrayList<>());
            doorClosed.add(null);
            doorOpenTargets.add(new ArrayList<>());
        }
        double front = cab ? (j ? -17.35 : -9.72) : -21.8;
        solid(box(-2.93, 1.58, front, 2.93, 2, 21.8));
        solid(box(-2.76, 5.8, cab && !j ? -9.30 : front, 2.76, j ? 6.15 : 6.48, 21.8));
        for (int side : new int[]{-1, 1}) {
            double wall = side * 2.93;
            double start = front;
            for (int slot = cab ? -1 : 0; slot < passengerDoors.length; slot++) {
                int n = number == 1 && !legacyDeck && slot >= 0 ? 1 - slot : slot;
                boolean crew = n < 0;
                double z = crew ? Shinkansen.crew(number) : passengerDoors[n];
                double half = crew ? .55 : Shinkansen.doorHalf(number);
                int id = crew ? (side < 0 ? 8 : 9) : n + (side < 0 ? 0 : 4);
                solid(box(wall - .07, 2, start, wall + .07, 5.8, z - half));
                solid(box(wall - .07, 5.32, z - half, wall + .07, 5.8, z + half));
                moving(id, box(wall - .06, 2, z - half, wall + .06, 5.32, z + half), false);
                if (crew) {
                    moving(id, box(wall, 2, z + half - .09, wall - side * 1.10, 5.32, z + half), true);
                }
                for (int sign : new int[]{-1, 1}) {
                    double edge = z + sign * half;
                    target(id, box(wall - .1, 2, edge - .1, wall + .1, 5.32, edge + .1));
                }
                start = z + half;
            }
            solid(box(wall - .07, 2, start, wall + .07, 5.8, 21.8));
            solid(box(side * 2.76, 5.7, front, side * 2.99, 6.12, 21.8));
        }
        if (cab) {
            if (j) n700sNose();
            else e5Nose();
        }
        for (int sign : new int[]{-1, 1}) {
            double z = cab && sign == -1 ? Shinkansen.partition(number) : sign * 21.72;
            endWall(z, sign < 0 ? 10 : 11, .76, 0);
            for (int side : new int[]{-1, 1}) {
                solid(box(side * 2.53, 2, z - .07, side * 2.91, 5.82, z + .07));
            }
            if (cab && sign < 0) {
                continue;
            }
            double end = sign * E5.PITCH / (2 * scaleXZ);
            solid(box(-.956, 1.82, sign * 21.7, .956, 2.044, end));
            for (int side : new int[]{-1, 1}) {
                solid(box(side * .76, 2.04, z, side * .93, 5.42, end));
            }
        }
        if (j) N700SInteriorLayout.install(this, Shinkansen.car(number));
        else E5InteriorLayout.install(this, number, legacyDeck);
        indexCells();
    }

    private void finishE5(int number, E235Layout prior) {
        Map<BlockPos,Integer> old = new LinkedHashMap<>();
        prior.cells.forEach((key, cell) -> old.put(key, cell.palette));
        while (doorCells.size() < 15) {
            doorCells.add(new ArrayList<>());
            doorClosed.add(null);
            doorOpenTargets.add(new ArrayList<>());
        }
        double aisle = Shinkansen.aisle(number);
        for (int id = 13; id <= 14; id++) {
            double z = Shinkansen.divider(number, id);
            moving(id, box(aisle - .75, 2.02, z - .037, aisle + .75, 4.99, z + .037), false);
            target(id, box(aisle + .70, 2.02, z - .09, aisle + .84, 4.99, z + .09));
        }
        // Each end contributes half of the outer bellows. Leave the central passage open.
        for (int end : new int[]{-1, 1}) {
            if (end < 0 && !Shinkansen.motor(number)) continue;
            double mid = end * E5.PITCH / (2 * scaleXZ);
            for (int side : new int[]{-1, 1}) {
                solid(box(side*.93, 1.57, end*21.78, side*2.91, 5.78, mid));
                solid(box(side*2.33, .33, end*21.78, side*2.87, 1.57, mid));
            }
            solid(box(-2.33, .33, end*21.78, 2.33, 1.84, mid));
            solid(box(-2.73, 5.78, end*21.78, 2.73, 6.26, mid));
        }
        for (int side : new int[]{-1, 1}) {
            solid(box(side*2.42, .32, Shinkansen.motor(number) ? -21.78 : Shinkansen.n700(number) ? -17.35 : -9.72, side*2.85, 1.58, 21.78));
        }
        indexCells();
        if (separatePartition) indexPartition();
        cells.forEach((key, cell) -> {
            int previous = old.getOrDefault(key, -1);
            if (previous != cell.palette) previousDeckProfiles.put(key, previous);
        });
        old.forEach((key, palette) -> {
            if (!cells.containsKey(key)) previousDeckProfiles.put(key, palette);
        });
    }

    private void n700sNose() {
        // Original closed envelope. Append the removable surfaces after the old palette.
        double[][] sections = {
            {-25.94,0,1.53,1.53}, {-25.85,.638,1.105,2.088}, {-25.56,1.435,.766,2.527},
            {-25.32,1.737,.644,2.636}, {-24.96,1.996,.538,2.829}, {-24.44,2.205,.451,2.974},
            {-23.78,2.384,.389,3.134}, {-22.94,2.524,.344,3.31}, {-21.69,2.681,.295,3.527},
            {-20.28,2.805,.251,3.789}, {-19.25,2.861,.232,4.19}, {-18.42,2.898,.239,4.516},
            {-17.35,2.936,.262,4.94}
        };
        for (int i = 1; i < sections.length; i++) {
            double[] a = sections[i - 1], b = sections[i];
            double w = (a[1] + b[1]) * .5;
            solid(box(-w, (a[2] + b[2]) * .5, a[0], w, (a[3] + b[3]) * .5, b[0]));
        }
    }

    private void rescueNose() {
        // Reuse the original five rounded slices as the two removable covers.
        // With the covers off, only the short tight-lock head protrudes past the lip.
        int id = E5Coupling.COVER;
        double seam = origin.z - 24.44 * scaleXZ;
        Map<BlockPos, Integer> old = new LinkedHashMap<>();
        cells.forEach((pos, cell) -> {
            old.put(pos, cell.palette);
            if (pos.getZ() > seam) return;
            var pieces = cell.fixed.iterator();
            while (pieces.hasNext()) {
                var piece = pieces.next();
                if (pos.getZ() + piece.maxZ > seam + 1e-7) continue;
                cell.door = id;
                cell.closed.add(piece);
                pieces.remove();
            }
        });
        doorClosed.set(id, box(-2.11, .49, -25.96, 2.11, 2.91, -24.44));
        // Three bands follow the curved opening. Avoid a full-height invisible
        // slice across the wider gap at the centre of the two mated cabs.
        moving(id, box(-2.08, .50, -24.73, 2.08, 1.10, -24.44), true);
        moving(id, box(-2.10, 1.10, -24.51, 2.10, 2.06, -24.44), true);
        moving(id, box(-2.00, 2.06, -24.83, 2.00, 2.90, -24.44), true);
        moving(id, box(-.34, 1.33, -E5Coupling.J_FACE, .34, 2.02, -24.51), true);
        target(id, box(-2.06, .59, -24.90, 2.06, 2.87, -24.50));
        cells.forEach((pos, cell) -> {
            if (cell.door != id) return;
            indexCell(pos, cell);
            previousDeckProfiles.put(pos, old.getOrDefault(pos, -1));
        });
    }

    private void e5Nose() {
        // Stepped collision envelope along the swept sections of the E523 / E514 nose.
        double[][] sections = {
            {-24.2, 1.55, .85, 2.86}, {-23.4, 2.06, .35, 3.18}, {-22, 2.21, .23, 3.43},
            {-20, 2.47, .22, 3.72}, {-17, 2.75, .22, 3.91}, {-14, 2.9, .22, 4.11},
            {-13, 2.94, .22, 4.41}, {-12, 2.96, .22, 4.8}, {-11, 2.98, .22, 5.26}, {-10, 2.98, .22, 5.71},
            {-9.72, 2.98, .22, 5.83}
        };
        for (int i = 1; i < sections.length; i++) {
            double[] a = sections[i - 1], b = sections[i];
            double width = (a[1] + b[1]) / 2;
            solid(box(-width, (a[2] + b[2]) / 2, a[0], width, (a[3] + b[3]) / 2, b[0]));
        }
        solid(box(-2.84, 5.61, -9.72, 2.84, 5.90, -9.50));
        solid(box(-2.84, 5.74, -9.50, 2.84, 6.14, -9.30));
        moving(12, box(-1.55, .85, -24.6, 1.55, 2.86, -24.2), false);
        target(12, box(-1.63, .82, -24.34, 1.63, 2.91, -24.18));
    }

    private void seibuBench(int side,double z,int count) {
        double x=side*1.90, pitch=.738, length=count*pitch/2;
        solid(box(x-.43,2.02,z-length,x+.43,2.76,z+length));
        for (int i=0;i<count;i++) seat(x,2.76,z+(i-(count-1)/2.0)*pitch,pitch);
    }

    private void indexCells() {
        doorCells.forEach(List::clear);
        cells.forEach(this::indexCell);
    }

    private void indexCell(BlockPos pos, Cell c) {
        var key = List.of(List.copyOf(c.fixed), List.copyOf(c.closed), List.copyOf(c.open), List.copyOf(c.targets));
        c.palette = paletteIds.computeIfAbsent(key, unused -> {
            VoxelShape base = shape(c.fixed);
            VoxelShape opened = Shapes.or(base, shape(c.open));
            PALETTE.add(new Surfaces(Shapes.or(base, shape(c.closed)), opened, Shapes.or(opened, shape(c.targets))));
            return PALETTE.size() - 1;
        });
        if (c.door >= 0) doorCells.get(c.door).add(pos);
    }

    private void hingedPartition() {
        hingedPartition(box(.805,2,-14.50,.915,5.32,-13.30));
    }

    private void hingedPartition(double hinge,double z,double top) {
        hingedPartition(box(hinge-.055,2,z-1.20,hinge+.055,top,z));
    }

    private void indexPartition() {
        cells.forEach((pos,cell) -> {
            if (cell.overlayDoor != 10) return;
            // The cab partition and crew door can occupy different parts of the same block.
            var base = PALETTE.get(cell.palette);
            var closed = shape(cell.partitionClosed);
            var opened = shape(cell.partitionOpen);
            var target = Shapes.or(opened, shape(cell.partitionTargets));
            cell.palette = PALETTE.size();
            PALETTE.add(addOverlay(base,closed,closed));
            cell.overlayPalette = PALETTE.size();
            PALETTE.add(addOverlay(base,opened,target));
            closedProfiles.put(cell.overlayPalette,cell.palette);
            doorCells.get(10).add(pos);
        });
    }

    private void hingedPartition(AABB leaf) {
        doorOpenTargets.get(10).add(leaf);
        if (separatePartition) {
            slice(leaf,10,Part.OPEN);
            indexCells();
            indexPartition();
            return;
        }
        BlockPos from = BlockPos.containing(leaf.minX,leaf.minY,leaf.minZ);
        BlockPos to = BlockPos.containing(leaf.maxX-1e-8,leaf.maxY-1e-8,leaf.maxZ-1e-8);
        for (BlockPos cursor : BlockPos.betweenClosed(from,to)) {
            var pos=cursor.immutable();
            var cell=cells.get(pos);
            if (cell==null) {
                cell=new Cell();
                cell.palette=PALETTE.size();
                PALETTE.add(new Surfaces(Shapes.empty(),Shapes.empty(),Shapes.empty()));
                cells.put(pos,cell);
            }
            cell.overlayDoor=10;
            var base=PALETTE.get(cell.palette);
            var panel=Shapes.create(leaf.intersect(new AABB(pos)).move(-pos.getX(),-pos.getY(),-pos.getZ()));
            cell.overlayPalette=PALETTE.size();
            PALETTE.add(new Surfaces(Shapes.or(base.closed(),panel),Shapes.or(base.open(),panel),Shapes.or(base.openTarget(),panel)));
            closedProfiles.put(cell.overlayPalette,cell.palette);
            if (!doorCells.get(10).contains(pos)) doorCells.get(10).add(pos);
        }
    }

    private static Surfaces addOverlay(Surfaces base, VoxelShape collision, VoxelShape target) {
        return new Surfaces(Shapes.or(base.closed(),collision), Shapes.or(base.open(),collision),
            Shapes.or(base.openTarget(),target));
    }

    private void sealGangwayDeck(int end) {
        double midpoint = scaleXZ == 1 ? 18 : CAR_PITCH/(2*scaleXZ);
        var deck = box(-.956,1.82,end*17.16,.956,2.044,end*midpoint);
        var first = BlockPos.containing(deck.minX,deck.minY,deck.minZ);
        var last = BlockPos.containing(deck.maxX-1e-8,deck.maxY-1e-8,deck.maxZ-1e-8);
        for (var cursor : BlockPos.betweenClosed(first,last)) {
            var pos = cursor.immutable();
            var cell = cells.get(pos);
            previousDeckProfiles.put(pos,cell.palette);
            var clipped = Shapes.create(deck.intersect(new AABB(pos)).move(-pos.getX(),-pos.getY(),-pos.getZ()));
            var profile = addOverlay(PALETTE.get(cell.palette),clipped,clipped);
            cell.palette = PALETTE.size();
            PALETTE.add(profile);
        }
    }

    private void sealRoof() {
        for (int i=1;i<E235Roof.WIDTHS.length;i++) for (int side : new int[]{-1,1}) {
            // Close the shoulder against the sidewall and follow the curved crown in shallow steps.
            double inner = E235Roof.WIDTHS[i-1];
            double outer = E235Roof.WIDTHS[i];
            var strip = box(side*inner,5.78,-E235Roof.END,side*outer,E235Roof.HEIGHTS[i],E235Roof.END);
            for (var cursor : BlockPos.betweenClosed(BlockPos.containing(strip.minX,strip.minY,strip.minZ),
                    BlockPos.containing(strip.maxX-1e-8,strip.maxY-1e-8,strip.maxZ-1e-8))) {
                var pos = cursor.immutable();
                var clipped = Shapes.create(strip.intersect(new AABB(pos)).move(-pos.getX(),-pos.getY(),-pos.getZ()));
                roofCollisions.merge(pos,clipped,Shapes::or);
            }
        }
    }

    /** Apply the roof to old and new carriages without allocating or renumbering block states. */
    static VoxelShape withRoof(BlockGetter level,BlockPos pos,VoxelShape base) {
        if (pos.getY() < 3 || !(level instanceof ContraptionWorld world)) return base;
        var body = ((E235ContraptionWorldAccess)world).createrealtrain$body();
        if (!isCar(body)) return base;
        var roof = plan(body).roofCollisions.get(pos.offset(0,0,-offset(body)));
        return roof == null ? base : Shapes.or(base,roof);
    }

    public static void updateSavedDeck(Contraption car) {
        var layout = plan(car);
        if (layout.previousDeckProfiles.isEmpty()) return;
        int shift = offset(car);
        boolean changed = false;
        for (var entry : layout.previousDeckProfiles.entrySet()) {
            var key = entry.getKey();
            var pos = key.offset(0,0,shift);
            var info = car.getBlocks().get(pos);
            if (info == null && entry.getValue() == -1) {
                var added = E235Stock.CELL.get().defaultBlockState().setValue(E235CellBlock.PROFILE, layout.cells.get(key).palette);
                car.getBlocks().put(pos, new StructureBlockInfo(pos, added, null));
                changed = true;
                continue;
            }
            if (info == null || !info.state().hasProperty(E235CellBlock.PROFILE)
                    || !entry.getValue().equals(info.state().getValue(E235CellBlock.PROFILE))) continue;
            if (!layout.cells.containsKey(key)) {
                car.getBlocks().remove(pos);
                changed = true;
                continue;
            }
            var state = info.state().setValue(E235CellBlock.PROFILE,layout.cells.get(key).palette);
            car.getBlocks().put(pos,new StructureBlockInfo(pos,state,info.nbt()));
            changed = true;
        }
        // Create.fromNBT builds the collision world and all colliders immediately after readNBT returns.
        if (changed && car.entity != null) car.invalidateColliders();
    }

    private void endWall(double z, int door, double half, double x) {
        solid(box(-2.53, 2, z-.07, x-half, 5.82, z+.07));
        solid(box(x+half, 2, z-.07, 2.53, 5.82, z+.07));
        solid(box(x-half, 5.32, z-.07, x+half, 5.82, z+.07));
        moving(door, box(x-half, 2, z-.055, x+half, 5.32, z+.055), false);
        double jamb = x == 0 ? half : x-half;
        target(door, box(jamb-.09, 2, z-.09, jamb+.13, 5.32, z+.09));
    }

    private void bank(int side, double z, int count) {
        double x = side * 1.95, half = count * .813 / 2;
        solid(box(x - .44, 2, z - half, x + .44, 2.79, z + half));
        for (int i = 0; i < count; i++) seat(x, 2.79, z + (i - (count-1)/2.0)*.813, .813);
    }

    void seat(double x, double y, double z, double pitch) {
        // Logical positions are unique even for 0.813-block seat pitch. Keep the original Z
        // for Create's portal/passenger clipping. E235PassengerMixin applies the exact offset.
        Vec3 cushion = designPoint(x,y,z);
        BlockPos key = BlockPos.containing(cushion).atY(9 + seats.size());
        seats.add(new Seat(key, cushion, box(x-.45, y-.79, z-pitch/2, x+.45, y+(origin.z == 11.5 ? 1.45 : .04), z+pitch/2)));
    }

    private Vec3 designPoint(double x,double y,double z) { return origin.add(x*scaleXZ,y*scaleY,z*scaleXZ); }

    AABB box(double x, double y, double z, double x2, double y2, double z2) {
        return new AABB(designPoint(x,y,z), designPoint(x2,y2,z2));
    }

    private static VoxelShape shape(List<AABB> boxes) {
        VoxelShape result = Shapes.empty();
        for (AABB box : boxes) result = Shapes.or(result, Shapes.create(box));
        return result;
    }

    private enum Part { FIXED, CLOSED, OPEN, TARGET }
    void solid(AABB box) { slice(box, -1, Part.FIXED); }
    private void moving(int id, AABB box, boolean open) {
        if (open) doorOpenTargets.get(id).add(box); else doorClosed.set(id, box);
        slice(box, id, open ? Part.OPEN : Part.CLOSED);
    }
    private void target(int id, AABB box) {
        doorOpenTargets.get(id).add(box);
        slice(box, id, Part.TARGET);
    }

    private void slice(AABB box, int door, Part part) {
        BlockPos lower = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockPos upper = BlockPos.containing(box.maxX-1e-8, box.maxY-1e-8, box.maxZ-1e-8);
        for (BlockPos cursor : BlockPos.betweenClosed(lower, upper)) {
            BlockPos pos = cursor.immutable();
            Cell cell = cells.computeIfAbsent(pos, ignored -> new Cell());
            AABB clipped = box.intersect(new AABB(pos)).move(-pos.getX(), -pos.getY(), -pos.getZ());
            if (separatePartition && door == 10) {
                cell.overlayDoor = 10;
                switch (part) {
                    case CLOSED -> cell.partitionClosed.add(clipped);
                    case OPEN -> cell.partitionOpen.add(clipped);
                    case TARGET -> cell.partitionTargets.add(clipped);
                    default -> throw new IllegalStateException("Cab partition requires a moving surface");
                }
                continue;
            }
            if (door >= 0) {
                if (cell.door >= 0 && cell.door != door) throw new IllegalStateException("Overlapping door controls " + cell.door + "/" + door + " at " + pos);
                cell.door = door;
            }
            switch (part) {
                case FIXED -> cell.fixed.add(clipped);
                case CLOSED -> cell.closed.add(clipped);
                case OPEN -> cell.open.add(clipped);
                case TARGET -> cell.targets.add(clipped);
            }
        }
    }

    private static final BlockPos REVERSE_ORIGIN = ORIGIN.offset(0,0,-OLD_BOGEY_SPACING);
    private static final BlockPos SCALED_REVERSE_ORIGIN = SCALED_ORIGIN.offset(0,0,-BOGEY_SPACING);
    private static final List<BlockPos> MARKER_POSITIONS = List.of(ORIGIN, REVERSE_ORIGIN, SCALED_ORIGIN, SCALED_REVERSE_ORIGIN,
        E5.ORIGIN, E5.ORIGIN.offset(0,0,-E5.BOGEY_SPACING));

    public static StructureBlockInfo bodyInfo(Contraption c) {
        return c == null ? null : findBody(c.getBlocks());
    }

    public static StructureBlockInfo findBody(Map<BlockPos, StructureBlockInfo> blocks) {
        for (var position : MARKER_POSITIONS) {
            var info = blocks.get(position);
            if (info != null && info.state().is(E235Stock.BODY.get())) return info;
        }
        return null;
    }
    public static boolean isCar(Contraption c) { return bodyInfo(c) != null; }
    public static boolean isLegacyCab(Contraption c) { return plan(c) == LEGACY_CAB && isCar(c); }
    public static boolean isCoach(Contraption c) {
        var body = bodyInfo(c);
        return body != null && body.nbt() != null && body.nbt().getBoolean("MotorCoach");
    }
    public static boolean isReversed(Contraption c) {
        var body = bodyInfo(c);
        return body != null && body.pos().getZ() < 0;
    }
    static int offset(Contraption c) { return isReversed(c) ? -(Shinkansen.number(c) != 0 ? E5.BOGEY_SPACING : isUniform(c) ? BOGEY_SPACING : OLD_BOGEY_SPACING) : 0; }
    public static Vec3 center(Contraption c) { return plan(c).origin.add(0,0,offset(c)); }
    public static boolean isUniform(Contraption c) { return horizontalScale(c) != 1; }
    public static double horizontalScale(Contraption c) { return plan(c).scaleXZ; }
    public static double heightScale(Contraption c) { return plan(c).scaleY; }
    public static Vec3 point(Contraption c, double x, double y, double z) {
        return plan(c).designPoint(x,y,z).add(0,0,offset(c));
    }
    public static BlockPos controlPosition(Contraption c) { return plan(c).controls.offset(0,0,offset(c)); }
    static E235Layout plan(Contraption c) {
        var body = bodyInfo(c);
        return layout(body == null ? null : body.nbt());
    }
    static E235Layout layout(net.minecraft.nbt.CompoundTag data) {
        if (data == null) return LEGACY_CAB;
        int e5 = Shinkansen.number(data);
        if (e5 != 0) {
            return e5(e5);
        }
        int seibu=Seibu2071.number(data);
        if (seibu!=0) return seibuLayout(Seibu2071.isMotor(seibu));
        if (isTrailer(data)) return TRAILER;
        return layout(data.getBoolean("MotorCoach"),data.getInt("LayoutVersion"));
    }

    public static boolean isTrailer(net.minecraft.nbt.CompoundTag data) { return data!=null && data.getBoolean(TRAILER_KEY); }

    public static boolean isTrailer(Contraption car) {
        var marker=bodyInfo(car);
        return marker!=null && isTrailer(marker.nbt());
    }
    static E235Layout seibuLayout(boolean motor) { return motor ? SEIBU_MOTOR : SEIBU_CAB; }
    static E235Layout layout(boolean motor, int version) {
        if (version<2) return LEGACY_CAB;
        if (version >= 5) return motor ? MOTOR : CAB;
        if (version == 4) return motor ? LEGACY_COMPACT_MOTOR : LEGACY_COMPACT_CAB;
        if (version == 3) return motor ? SHORT_MOTOR : SHORT_CAB;
        return motor ? TALL_MOTOR : TALL_CAB;
    }

    int posterSlot(Vec3 point) {
        for (int i=0;i<posters.size();i++) if (posters.get(i).inflate(.015).contains(point)) return i;
        return -1;
    }

    void baggageRack(AABB rack) {
        solid(rack);
        // AABB.contains excludes the maximum face, the aisle side on car 9.
        baggageTarget = rack.inflate(.001);
    }

    int baggagePage(Vec3 point) {
        if (baggageTarget == null || !baggageTarget.contains(point)) return -1;
        // Keep one solid rack, including the space between the bars. Split the
        // hit at the shelf tubes in e5_cabin_trim.py, above the sign at 3.114.
        return point.y >= origin.y + 3.189 * scaleY ? 1 : 0;
    }

    public static double passengerDoorZ(Contraption c, int id) {
        double[] doors = plan(c).passengerDoors;
        return doors[Math.floorMod(id, 4) % doors.length];
    }
    public static int doorCount(Contraption c) { return plan(c).doorCells.size(); }
    public static boolean doorOpen(Contraption c, int index) {
        if (c == null || index < 0) return false;
        var layout = plan(c);
        if (index >= layout.doorCells.size()) return false;
        var cells = layout.doorCells.get(index);
        if (cells.isEmpty()) return false;
        var info = c.getBlocks().get(cells.getFirst().offset(0,0,offset(c)));
        if (info != null && layout.separatePartition && index == 10 && info.state().hasProperty(E235CellBlock.PROFILE))
            return info.state().getValue(E235CellBlock.PROFILE) == layout.cells.get(cells.getFirst()).overlayPalette;
        return info != null && info.state().hasProperty(E235CellBlock.OPEN) && info.state().getValue(E235CellBlock.OPEN);
    }
    List<AABB> doorTargets(int id, boolean opened) {
        return opened ? doorOpenTargets.get(id) : List.of(doorClosed.get(id));
    }

    public static Vec3 seatCushion(Contraption c, BlockPos key) {
        if (key == null || !isCar(c)) return null;
        int index = key.getY()-9;
        var layout=plan(c);
        var seats = layout.seats;
        if (index < 0 || index >= seats.size()) return null;
        Seat seat = seats.get(index);
        int shift = offset(c);
        if (!seat.key.offset(0,0,shift).equals(key)) return null;
        boolean driver=!isCoach(c) && index==seats.size()-1;
        return CabinSupport.anchor(layout,seat.cushion,driver,Seibu2071.number(c)!=0).add(0,0,shift);
    }

    public static Vec3 driverSeatExit(Contraption c, BlockPos key) {
        int n = Shinkansen.number(c);
        if (key != null && n != 0) {
            var plan = plan(c);
            int i = key.getY() - 9;
            if (i < 0 || i >= plan.seats.size() || !plan.seats.get(i).key.offset(0,0,offset(c)).equals(key)) {
                return null;
            }
            if (!isCoach(c) && i == plan.seats.size() - 1) {
                return Shinkansen.n700(n) ? point(c,.80,2.27,-14.93) : point(c, 1.25, 2.01, -3.55);
            }
            double z = (plan.seats.get(i).cushion.z - plan.origin.z) / plan.scaleXZ;
            return point(c, Shinkansen.n700(n) ? Shinkansen.aisle(n) : n == 10 ? .55 : n == 9 ? 0 : .45, 2.01, z);
        }
        if (key == null || !isCar(c) || isCoach(c)) return null;
        var driverSeat = plan(c).seats.getLast();
        if (!driverSeat.key.offset(0,0,offset(c)).equals(key)) return null;
        // The aisle to the right of the chair has full standing height and a level floor.
        return point(c,.95,2.01,-15.15);
    }
}
