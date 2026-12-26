package net.createtraincontrol.ponder;

import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createrealtrain.E235Stock;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.displayboard.DisplayBoardBlockEntity;
import net.createtraincontrol.platformsign.PlatformSigns;
import net.createtraincontrol.power.RailBlocks;
import net.createtraincontrol.registry.CTItems;
import net.createtraincontrol.wayside.SignalPanel;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

final class RailwayEquipmentScenes {
    private RailwayEquipmentScenes() {}

    private static void base(SceneBuilder s, int size, float scale) {
        s.configureBasePlate(0, 0, size);
        s.scaleSceneView(scale);
        s.showBasePlate();
        s.idle(8);
    }

    private static void explain(SceneBuilder s, Vec3 target, String caption) {
        s.overlay().showText(112).text(caption).pointAt(target).placeNearTarget().attachKeyFrame();
        s.idle(122);
    }

    private static void click(SceneBuilder s, Vec3 point, ItemStack item) {
        s.overlay().showControls(point, Pointing.DOWN, 36).rightClick().withItem(item);
    }

    private static void bridge(SceneBuilder s, SceneBuildingUtil u) {
        s.world().showSection(u.select().fromTo(3, 1, 0, 7, 1, 10), Direction.DOWN);
        for (int x : new int[] {0, 10}) {
            s.world().showSection(u.select().fromTo(x, 1, 5, x, 6, 5), Direction.DOWN);
        }
        s.idle(14);
        s.world().showSection(u.select().fromTo(0, 7, 5, 10, 7, 5), Direction.DOWN);
        s.idle(12);
    }

    static void n700s(SceneBuilder s, SceneBuildingUtil u) {
        s.title("n700s_formation", "Assembling a 16-car N700S");
        base(s, 11, .60f);
        s.world().showSection(u.select().fromTo(0, 1, 4, 10, 1, 4), Direction.DOWN);
        s.world().showSection(u.select().fromTo(1, 1, 6, 9, 8, 6), Direction.DOWN);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().of(1.5, 7, 4.5), u.vector().of(9.5, 7, 4.5), 850);
        click(s, u.vector().topOf(5, 1, 4), new ItemStack(CTItems.SHINKANSEN_SPOOL.get()));
        explain(s, u.vector().centerOf(5, 1, 4),
            "Install Shinkansen catenary. Cycle the substation four times from its default to 25 kV AC, 60 Hz.");
        click(s, u.vector().topOf(1, 1, 4), new ItemStack(E235Stock.N700S_CAB.get()));
        explain(s, u.vector().centerOf(1, 1, 4),
            "Place car 1 facing Hakata on straight track. Leave at least 500 blocks behind it.");
        click(s, u.vector().topOf(4, 1, 4), new ItemStack(E235Stock.N700S_MOTOR.get()));
        explain(s, u.vector().centerOf(4, 1, 4),
            "Add six ordinary cars. Car 5 carries the first pantograph and car 7 has S Work P seats.");
        click(s, u.vector().topOf(7, 1, 4), new ItemStack(E235Stock.N700S_GREEN.get()));
        explain(s, u.vector().centerOf(7, 1, 4),
            "Fit three Green Cars in positions 8, 9 and 10.");
        click(s, u.vector().topOf(8, 1, 4), new ItemStack(E235Stock.N700S_MOTOR.get()));
        explain(s, u.vector().centerOf(8, 1, 4),
            "Add five ordinary cars, then car 16. The second pantograph is on car 12.");
        click(s, u.vector().topOf(9, 1, 4), new ItemStack(E235Stock.N700S_REAR.get()));
        explain(s, u.vector().centerOf(9, 1, 4),
            "The Tokaido limit is 285 km/h. While stopped, use /n700s line sanyo for 300 km/h or /n700s line tokaido to switch back.");
        s.markAsFinished();
    }

    static void e5(SceneBuilder s, SceneBuildingUtil u) {
        s.title("e5_formation", "Assembling and powering the E5 Shinkansen");
        base(s, 11, .60f);
        s.world().showSection(u.select().fromTo(0, 1, 4, 10, 1, 4), Direction.DOWN);
        s.world().showSection(u.select().fromTo(1, 1, 6, 9, 8, 6), Direction.DOWN);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().of(1.5, 7, 4.5), u.vector().of(9.5, 7, 4.5), 850);
        click(s, u.vector().topOf(5, 1, 4), new ItemStack(CTItems.SHINKANSEN_SPOOL.get()));
        explain(s, u.vector().centerOf(5, 1, 4),
            "Wire both ends with the Shinkansen kit. Set the substation to 25 kV AC, 50 Hz.");
        click(s, u.vector().topOf(1, 1, 4), new ItemStack(E235Stock.E5_CAB.get()));
        explain(s, u.vector().centerOf(1, 1, 4),
            "Place the E523 cab on straight track. Leave room behind the cab for nine cars.");
        click(s, u.vector().topOf(4, 1, 4), new ItemStack(E235Stock.E5_MOTOR.get()));
        explain(s, u.vector().centerOf(4, 1, 4),
            "Add seven standard cars in order. Cars 3 and 7 carry the pantographs.");
        click(s, u.vector().topOf(7, 1, 4), new ItemStack(E235Stock.E5_GREEN.get()));
        explain(s, u.vector().centerOf(7, 1, 4),
            "Add the E515 Green Car as car 9.");
        click(s, u.vector().topOf(8, 1, 4), new ItemStack(E235Stock.E5_GRAN.get()));
        explain(s, u.vector().centerOf(8, 1, 4),
            "Finish with the E514 GranClass cab. Close the doors and check the overhead voltage before driving.");
        click(s, u.vector().topOf(9, 1, 4), new ItemStack(E235Stock.E5_CAB.get()));
        explain(s, u.vector().centerOf(9, 1, 4),
            "For a second set, stop and open the nose on car 10. Attach another E523 cab.");
        s.markAsFinished();
    }

    static void slabTrack(SceneBuilder s, SceneBuildingUtil u) {
        s.title("shinkansen_slab_track", "Laying slab track on a Shinkansen viaduct");
        base(s, 11, .55f);
        s.world().showSection(u.select().fromTo(0, 1, 2, 10, 3, 7), Direction.UP);
        var track = BuiltInRegistries.ITEM.get(CreateTrainControl.location("shinkansen_slab_track")).getDefaultInstance();
        s.idle(12);
        s.overlay().showControls(u.vector().topOf(5, 3, 4), Pointing.DOWN, 64).withItem(track);
        explain(s, u.vector().centerOf(5, 3, 4),
            "Put three Create tracks in each outer row. Two light gray concrete blocks flanking an andesite alloy make six slab tracks.");

        click(s, u.vector().topOf(0, 3, 4), track);
        s.world().showSection(u.select().position(0, 4, 4), Direction.DOWN);
        s.idle(20);
        click(s, u.vector().topOf(0, 4, 4), track);
        s.idle(36);
        click(s, u.vector().topOf(10, 3, 4), track);
        for (int x = 1; x <= 10; x++) {
            s.world().showSection(u.select().position(x, 4, 4), Direction.DOWN);
            s.idle(3);
        }
        explain(s, u.vector().centerOf(5, 4, 4),
            "Place the first slab track. Right-click its end, then the destination, just like Create track.");
        s.overlay().showOutline(PonderPalette.GREEN, "slab", u.select().fromTo(3, 4, 4, 7, 4, 4), 112);
        explain(s, u.vector().centerOf(5, 4, 4),
            "Each track includes a concrete slab. Leave space for the car body on both sides, especially on bends.");

        var kit = CTItems.SHINKANSEN_SPOOL.get().getDefaultInstance();
        click(s, u.vector().topOf(1, 4, 4), kit);
        s.idle(38);
        click(s, u.vector().topOf(9, 4, 4), kit);
        for (int x : new int[]{1, 9}) {
            s.world().showSection(u.select().fromTo(x, 4, 7, x, 11, 7), Direction.DOWN);
        }
        s.idle(12);
        // Show the two messenger wires above the contact wire. The middle
        // hanger uses the same auxiliary height fraction as WireRenderer.
        for (int i = 0; i < 3; i++) {
            double lift = i == 0 ? 0 : i == 1 ? .38 : 1;
            var paint = i == 0 ? PonderPalette.GREEN : PonderPalette.WHITE;
            var middle = u.vector().of(5.5, 10 + 1.14 * lift, 4.5);
            for (int sign : new int[]{-1, 1}) {
                var end = u.vector().of(5.5 + sign * 4, 10 + 1.19 * lift, 4.5 + .2 * sign);
                s.overlay().showLine(paint, end, middle, 260);
                if (i == 2) {
                    s.overlay().showLine(paint, end, u.vector().of(end.x, end.y, 7.5), 260);
                }
            }
        }
        s.overlay().showLine(PonderPalette.WHITE, u.vector().of(5.5, 10, 4.5), u.vector().of(5.5, 11.14, 4.5), 260);
        explain(s, u.vector().centerOf(9, 4, 4),
            "The track starts unpowered. Right-click the start and end of the line with the Shinkansen catenary kit.");
        explain(s, u.vector().of(5.5, 10, 4.5),
            "For the E5, supply 25 kV AC at 50 Hz from a substation. The pantograph touches the lowest wire.");
        s.markAsFinished();
    }

    static void wiring(SceneBuilder s, SceneBuildingUtil u) {
        s.title("overhead_line", "Wiring a new or existing line");
        base(s, 11, .60f);
        s.world().showSection(u.select().fromTo(0, 1, 4, 10, 1, 4), Direction.DOWN);
        var spool = CTItems.HIGH_CAPACITY_SPOOL.get().getDefaultInstance();
        click(s, u.vector().topOf(5, 1, 4), new ItemStack(BuiltInRegistries.ITEM.get(CreateTrainControl.location("electrified_track"))));
        explain(s, u.vector().centerOf(5, 1, 4),
            "Right-click the air with electrified track or the kit. Set the mast spacing to 8–64 blocks and press Done.");

        s.world().showSection(u.select().fromTo(1, 1, 6, 1, 8, 6), Direction.DOWN);
        s.world().showSection(u.select().fromTo(9, 1, 6, 9, 8, 6), Direction.DOWN);
        for (int x : new int[] {1, 9}) {
            s.overlay().showLine(PonderPalette.WHITE, u.vector().centerOf(x, 8, 6), u.vector().centerOf(x, 8, 4), 680);
        }
        s.overlay().showLine(PonderPalette.GREEN, u.vector().of(1.5, 7, 4.5), u.vector().of(9.5, 7, 4.5), 120);
        explain(s, u.vector().centerOf(1, 7, 4),
            "With automatic placement on, new electrified track adds masts and wire. A server can disable this option.");

        click(s, u.vector().topOf(1, 1, 4), spool);
        s.idle(38);
        click(s, u.vector().topOf(9, 1, 4), spool);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().of(1.5, 7, 4.5), u.vector().of(9.5, 7, 4.5), 230);
        explain(s, u.vector().centerOf(9, 1, 4),
            "For existing track, right-click the start and end with the kit. Work in loaded sections of up to 512 blocks along the rails.");

        s.overlay().showLine(PonderPalette.WHITE, u.vector().of(1.5, 8, 4.5), u.vector().of(5.5, 7.7, 4.5), 115);
        s.overlay().showLine(PonderPalette.WHITE, u.vector().of(5.5, 7.7, 4.5), u.vector().of(9.5, 8, 4.5), 115);
        s.overlay().showLine(PonderPalette.WHITE, u.vector().of(5.5, 7.7, 4.5), u.vector().of(5.5, 7, 4.5), 115);
        explain(s, u.vector().centerOf(5, 7, 4),
            "The upper messenger supports the contact wire. The pantograph follows the lower wire through curves and grades.");

        var shinkansen = new ItemStack(BuiltInRegistries.ITEM.get(CreateTrainControl.location("shinkansen_catenary")));
        click(s, u.vector().topOf(1, 1, 4), shinkansen);
        s.idle(38);
        click(s, u.vector().topOf(9, 1, 4), shinkansen);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().of(1.5, 7, 4.5), u.vector().of(9.5, 7, 4.5), 130);
        explain(s, u.vector().centerOf(5, 7, 4),
            "For the E5, right-click both ends with the Shinkansen kit. This replaces conventional wire. Supply 25 kV AC at 50 Hz.");

        s.overlay().showControls(u.vector().topOf(9, 1, 4), Pointing.DOWN, 52).rightClick().whileSneaking().withItem(shinkansen);
        explain(s, u.vector().centerOf(9, 1, 4),
            "Sneak-right-click the end to remove a span. To repair broken wire, right-click the damaged track with the kit.");

        s.markAsFinished();
    }

    static void feed(SceneBuilder s, SceneBuildingUtil u) {
        s.title("rail_feeders", "Choosing a feeder and isolating a section");
        base(s, 9, .86f);
        s.world().showSection(u.select().fromTo(6, 1, 2, 6, 1, 6), Direction.DOWN);
        s.world().showSection(u.select().fromTo(3, 1, 3, 5, 4, 5).substract(u.select().position(3, 1, 4)), Direction.DOWN);
        s.overlay().showOutline(PonderPalette.GREEN, "plant", u.select().fromTo(3, 1, 3, 5, 4, 5), 95);
        explain(s, u.vector().centerOf(4, 1, 4),
            "Place the parent substation by its bottom centre, within 32 blocks of the track. Leave a clear 3 × 3 footprint and four blocks of height.");

        s.world().showSection(u.select().fromTo(2, 1, 4, 3, 1, 4), Direction.EAST);
        s.overlay().showControls(u.vector().topOf(4, 2, 4), Pointing.DOWN, 45).rightClick().whileSneaking();
        explain(s, u.vector().centerOf(3, 1, 4),
            "Supply FE or turn an X-axis shaft. Sneak-right-click with an empty hand to select the supply.");

        s.overlay().showOutline(PonderPalette.GREEN, "supply_mode", u.select().fromTo(3, 1, 3, 5, 4, 5), 100);
        explain(s, u.vector().centerOf(4, 2, 4),
            "Use 1500 V DC for the E235 and Seibu 2071. For E5 Shinkansen wire, cycle three times to 25 kV AC at 50 Hz.");

        var wire = RailBlocks.FEEDER_WIRE.get().getDefaultInstance();
        click(s, u.vector().topOf(4, 2, 4), wire);
        s.idle(38);
        click(s, u.vector().topOf(6, 1, 3), wire);
        s.overlay().showLine(PonderPalette.RED, u.vector().centerOf(4, 3, 4), u.vector().centerOf(6, 1, 3), 130);
        explain(s, u.vector().centerOf(6, 1, 3),
            "To select a particular line, use feeder wire on the substation, then on electrified track within 48 blocks.");

        s.world().showSection(u.select().position(7, 1, 6), Direction.DOWN);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().centerOf(7, 1, 6), u.vector().centerOf(6, 1, 6), 130);
        explain(s, u.vector().centerOf(7, 1, 6),
            "Match the relay to the powered parent to reduce voltage drop. The feeds meet at an automatic section boundary.");

        s.overlay().showOutline(PonderPalette.RED, "section", u.select().position(6, 1, 4), 115);
        explain(s, u.vector().centerOf(6, 1, 4),
            "Starting manually with a pantograph on the boundary can trip the supply. At rest, lower that car’s collector with /e235 pantograph <car> down.");

        s.markAsFinished();
    }

    static void cable(SceneBuilder s, SceneBuildingUtil u) {
        s.title("station_supply", "Connecting station equipment");
        base(s, 8, .9f);
        s.world().showSection(u.select().fromTo(5, 1, 5, 7, 4, 7), Direction.DOWN);
        s.world().showSection(u.select().position(2, 1, 1), Direction.DOWN);
        s.world().showSection(u.select().fromTo(2, 2, 4, 4, 3, 4), Direction.DOWN);
        var cable = RailBlocks.STATION_CABLE.get().getDefaultInstance();
        click(s, u.vector().topOf(6, 2, 6), cable);
        explain(s, u.vector().centerOf(6, 2, 6),
            "To use a specific supply, right-click the parent or relay substation with insulated station cable.");

        click(s, u.vector().centerOf(2, 2, 4), cable);
        s.overlay().showLine(PonderPalette.RED, u.vector().centerOf(6, 2, 6), u.vector().centerOf(2, 2, 4), 255);
        explain(s, u.vector().centerOf(2, 2, 4),
            "Select the LCD power panel within 48 blocks. Ordinary screen tiles cannot take the cable.");

        click(s, u.vector().topOf(6, 2, 6), cable);
        s.idle(34);
        click(s, u.vector().topOf(2, 1, 1), cable);
        s.overlay().showLine(PonderPalette.GREEN, u.vector().centerOf(6, 2, 6), u.vector().centerOf(2, 1, 1), 110);
        explain(s, u.vector().centerOf(2, 1, 1),
            "Repeat for the computer’s power port. Connect its display separately with the Info Link Tool.");

        s.overlay().showControls(u.vector().topOf(2, 1, 1), Pointing.DOWN, 50).rightClick().whileSneaking().withItem(cable);
        explain(s, u.vector().centerOf(2, 1, 1),
            "Sneak-right-click the device with the cable to clear the connection. It can use a nearby substation again.");

        s.markAsFinished();
    }

    static void interlocking(SceneBuilder s, SceneBuildingUtil u) {
        s.title("route_controller", "Controlling entry to a block");
        base(s, 11, .68f);
        bridge(s, u);
        var box = net.createtraincontrol.wayside.Wayside.CONTROLLER.get();
        click(s, u.vector().topOf(3, 1, 4), new ItemStack(box));
        explain(s, u.vector().centerOf(3, 1, 4), "Right-click the rail with a controller. Aim the arrow in the direction of approach.");
        s.world().showSection(u.select().position(4, 5, 5), Direction.DOWN);
        s.rotateCameraY(155);
        s.idle(28);
        s.world().setBlock(u.grid().at(4, 5, 6), box.defaultBlockState(), false);
        s.world().showSection(u.select().position(4, 5, 6), Direction.DOWN);
        explain(s, u.vector().centerOf(4, 5, 6), "Place the controller directly behind a signal head. The next controller ends the block. A redstone input holds this entrance at stop.");
        s.rotateCameraY(-155);
        s.idle(28);
        var head = u.select().position(4, 5, 5);
        s.world().modifyBlockEntityNBT(head, SignalPanel.class, tag -> tag.putInt("AspectPower", 0));
        explain(s, u.vector().centerOf(4, 5, 5), "The first approaching train reserves the block. Conflicting entrances stay red until the last wheel clears.");
        s.world().modifyBlockEntityNBT(head, SignalPanel.class, tag -> tag.putInt("AspectPower", 15));
        s.idle(32);
        s.markAsFinished();
    }

    static void gantry(SceneBuilder s, SceneBuildingUtil u) {
        s.title("rail_gantry", "Building a signal gantry");
        base(s, 11, .68f);
        bridge(s, u);
        explain(s, u.vector().centerOf(0, 5, 5),
            "Stand the masts clear of both tracks. Join the tops with gantry spans and leave room for rolling stock and the contact wire.");

        s.world().showSection(u.select().fromTo(1, 5, 5, 9, 5, 5), Direction.DOWN);
        explain(s, u.vector().centerOf(4, 5, 5),
            "Face the lamps toward approaching trains. From left to right these are three-, four-, five-aspect and shunting signals.");

        s.world().showSection(u.select().fromTo(1, 6, 5, 9, 6, 5), Direction.DOWN);
        s.world().showSection(u.select().fromTo(1, 4, 5, 9, 4, 5), Direction.UP);
        click(s, u.vector().centerOf(4, 6, 5), new ItemStack(Items.NAME_TAG));
        explain(s, u.vector().centerOf(4, 6, 5),
            "Mount the nameplate above the head and ATS-P sign below. Right-click the nameplate with a renamed name tag.");

        s.world().showSection(u.select().position(8, 5, 6), Direction.DOWN);
        s.rotateCameraY(155);
        s.idle(25);
        explain(s, u.vector().centerOf(8, 5, 6),
            "Place a Create signal directly behind the head to mirror its aspect. Otherwise, adjacent redstone controls the lamps.");

        s.rotateCameraY(-155);
        s.idle(24);
        for (int power : new int[] {0, 2, 6, 9, 15}) {
            s.world().modifyBlockEntityNBT(u.select().position(6, 5, 5), SignalPanel.class, tag -> tag.putInt("AspectPower", power));
            s.idle(17);
        }
        explain(s, u.vector().centerOf(6, 5, 5),
            "On the five-aspect head, 0 gives red, 1–3 double yellow, 4–7 yellow, 8–11 yellow-green and 12–15 green.");

        s.markAsFinished();
    }

    static void routes(SceneBuilder s, SceneBuildingUtil u) {
        s.title("rail_routes", "Selecting and interlocking route displays");
        base(s, 11, .68f);
        bridge(s, u);
        s.world().showSection(u.select().fromTo(1, 6, 5, 9, 6, 5), Direction.DOWN);
        s.world().showSection(u.select().fromTo(1, 5, 5, 9, 5, 5), Direction.DOWN);
        explain(s, u.vector().centerOf(1, 5, 5),
            "Fit each indicator directly below a signal facing the same way. The T-shaped departure and nine-lamp home indicators show directions.");

        click(s, u.vector().centerOf(3, 5, 5), new ItemStack(Items.NAME_TAG));
        for (int power = 1; power <= 3; power++) {
            int input = power;
            s.world().modifyBlockEntityNBT(u.select().position(3, 5, 5), SignalPanel.class, tag -> {
                tag.putInt("AspectPower", input);
                tag.putBoolean("RouteOpen", true);
            });
            s.idle(23);
        }
        explain(s, u.vector().centerOf(3, 5, 5),
            "Apply a name tag labelled ←|↑|→. Feed the indicator redstone strength 1, 2 or 3 to select left, straight or right.");

        s.overlay().showOutline(PonderPalette.GREEN, "numbers", u.select().fromTo(5, 5, 5, 7, 5, 5), 95);
        explain(s, u.vector().centerOf(7, 5, 5),
            "For the standard and LED indicators, enter route names or numbers in order. For example, 1|2|14 displays 14 at strength 3.");

        click(s, u.vector().centerOf(9, 5, 5), new ItemStack(Items.NAME_TAG));
        explain(s, u.vector().centerOf(9, 5, 5),
            "The shunting display also accepts an identifier. In 33LK:1|2|3 the fixed identifier is 33LK.");

        s.world().modifyBlockEntityNBT(u.select().fromTo(1, 5, 5, 9, 6, 5), SignalPanel.class, tag -> {
            tag.putInt("AspectPower", 0);
            tag.putBoolean("RouteOpen", false);
        });
        explain(s, u.vector().centerOf(5, 5, 5),
            "A stop aspect blanks the route below it. A standalone indicator lights when its own input is positive.");

        s.markAsFinished();
    }

    static void platform(SceneBuilder s, SceneBuildingUtil u) {
        s.title("platform_indicator", "A bilingual platform indicator");
        base(s, 7, 1f);
        s.world().showSection(u.select().fromTo(0, 1, 2, 6, 4, 3).substract(u.select().position(3, 3, 3)), Direction.DOWN);
        s.world().showSection(u.select().position(3, 3, 3), Direction.DOWN);
        explain(s, u.vector().centerOf(3, 3, 3),
            "Hang the sign by its centre above the platform. Leave room at both ends of the panel.");

        var sign = u.grid().at(3, 3, 3);
        s.overlay().showControls(u.vector().centerOf(sign), Pointing.DOWN, 55).rightClick();
        explain(s, u.vector().centerOf(3, 3, 3),
            "Right-click the centre with an empty hand. Enter the platform and six-digit RGB line colour, such as 80C241.");

        s.rotateCameraY(180);
        s.idle(24);
        explain(s, u.vector().centerOf(3, 3, 3),
            "Enter the line and direction in Japanese and English. Both sides share the same settings.");

        for (var style : PlatformSigns.Design.values()) {
            s.world().modifyBlock(sign, state -> state.setValue(PlatformSigns.DESIGN, style), false);
            s.idle(18);
        }
        explain(s, u.vector().centerOf(3, 3, 3),
            "Choose a housing style for the station. Press Done to apply your edits.");

        s.markAsFinished();
    }

    static void video(SceneBuilder s, SceneBuildingUtil u) {
        s.title("station_video", "Playing a video at the station and on board");
        base(s, 8, .85f);
        s.world().showSection(u.select().fromTo(1, 1, 2, 2, 3, 4), Direction.DOWN);
        s.world().showSection(u.select().fromTo(3, 2, 4, 6, 3, 4), Direction.DOWN);
        s.world().showSection(u.select().fromTo(5, 1, 5, 7, 4, 7), Direction.DOWN);
        var screen = u.grid().at(6, 2, 4);
        s.world().modifyBlockEntity(screen, DisplayBoardBlockEntity.class, board -> board.previewComputerForPonder(4, 2));
        click(s, u.vector().centerOf(3, 2, 4), CTItems.INFO_LINK_TOOL.get().getDefaultInstance());
        explain(s, u.vector().centerOf(3, 2, 4),
            "Power the computer and LCD. Link the computer and opposite screen corners with the Info Link Tool. Open the video player.");

        s.world().modifyBlockEntity(screen, DisplayBoardBlockEntity.class, board ->
            board.previewMediaForPonder(4, 2, DisplayBoardBlockEntity.VIDEO, "crt://media/demo.avi"));
        s.overlay().showControls(u.vector().centerOf(5, 3, 4), Pointing.DOWN, 55).rightClick();
        explain(s, u.vector().centerOf(5, 3, 4),
            "Copy crt://media/demo.avi and right-click the address bar to loop the bundled sample.");

        s.overlay().showOutline(PonderPalette.GREEN, "screen", u.select().fromTo(3, 2, 4, 6, 3, 4), 110);
        explain(s, u.vector().centerOf(4, 2, 4),
            "Each client loads its own video. External links require an allowed origin. Conversion tools download on first use on supported systems.");

        s.overlay().showControls(u.vector().centerOf(5, 2, 4), Pointing.DOWN, 58)
            .rightClick().whileSneaking().withItem(E235Stock.CAR.get().getDefaultInstance());
        explain(s, u.vector().centerOf(5, 2, 4),
            "Sneak-right-click the powered player with an E235 car item before placing it. The car copies the address for silent ads.");

        explain(s, u.vector().centerOf(6, 3, 4),
            "Near your stopped train, use /e235 ad video crt://media/demo.avi for the whole train. Use /e235 ad auto to restore per-car settings.");

        s.markAsFinished();
    }
}
