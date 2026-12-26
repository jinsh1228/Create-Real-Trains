package net.createrealtrain;

import com.simibubi.create.content.contraptions.Contraption;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class N700SGameTests {
    @GameTest(template = "test_empty")
    public static void n700sJ13LayoutAndReload(GameTestHelper h) {
        int[] seats = {0,65,100,85,100,90,100,70,68,64,68,56,100,90,100,80,75};
        int capacity = 0, racks = 0, collectors = 0, powered = 0;
        var world = h.getLevel();
        for (int n = 1; n <= 16; n++) {
            int key = Shinkansen.J + n;
            boolean motor = N700S.motor(n);
            var item = new ItemStack(N700S.item(n));
            h.assertTrue(N700S.accepts(n,item) && !E5.stock(item) && E235CarItem.isMotor(item) == motor,
                    "Separate J series kit and drive type " + n);
            var prefab = new E235Prefab(world,item,motor,n==16,0,key);
            var read = Contraption.fromNBT(world,prefab.writeNBT(world.registryAccess(),false),false);
            h.assertTrue(E5.number(read) == 0 && N700S.number(read) == n && Shinkansen.number(read) == key
                    && E235Layout.isReversed(read) == (n == 16), "Stock and orientation " + n);
            int passengers = read.getSeats().size() - (motor ? 0 : 1);
            h.assertTrue(passengers == seats[n], "Passenger capacity " + n + " = " + passengers);
            for (var seat : read.getSeats())
                h.assertTrue(E235Layout.seatCushion(read,seat) != null, "Seat anchor on " + n);
            capacity += passengers;
            if (Shinkansen.collector(key)) collectors++;
            if (motor) powered++;
            if (Shinkansen.hasRack(key)) racks++;
            var layout = E235Layout.e5(key);
            h.assertTrue(Shinkansen.mask(key) == (N700S.green(n) ? 0x11 : 0x33),
                    "Passenger door mask " + n);
            for (int id = 0; id < 8; id++) {
                if ((Shinkansen.mask(key) & 1 << id) == 0) continue;
                double z = E235Layout.passengerDoorZ(read,id), half = N700S.doorHalf(n);
                double direction = motor && z < 0 ? -1 : 1;
                h.assertTrue(N700S.doorTravel(n,id,.05f) == 0
                        && Math.abs(N700S.doorTravel(n,id,1)-direction*2*half) < 1e-6, "Pocket " + n + "/" + id);
                for (int step = 0; step <= 20; step++) {
                    double dz = N700S.doorTravel(n,id,step/20f);
                    h.assertTrue(direction*dz >= 0 && Math.abs(dz) <= 2*half
                            && (motor || z + dz - half > N700S.CREW + .55), "Crew clearance " + n + "/" + id);
                }
            }
            for (int id : new int[]{13,14}) {
                double z = Shinkansen.divider(key,id);
                h.assertTrue(!layout.doorCells.get(id).isEmpty()
                        && E5AutomaticDoors.senses(key,id,Shinkansen.aisle(key),2,z+1)
                        && !E5AutomaticDoors.senses(key,id,Shinkansen.aisle(key)+2,2,z+1), "Partition " + id);
            }
            h.assertTrue(E235Layout.isCoach(read) == motor && (motor || layout.cells.containsKey(layout.controls)),
                    "Controls survive read " + n);
        }
        h.assertTrue(capacity == 1311 && powered == 14 && collectors == 2 && racks == 6,
                "J13 conversion, 14M2T, six luggage compartments");
        h.assertTrue(!N700S.accepts(17,new ItemStack(N700S.item(1)))
                && !N700S.accepts(8,new ItemStack(N700S.item(2)))
                && !N700S.accepts(2,new ItemStack(E5.item(2))), "Reject wrong stock, class or length");
        h.succeed();
    }
}
