package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import com.simibubi.create.content.trains.entity.Train;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.train.TrainElectric;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class N700SBatteryGameTests {
    private static Train rig() {
        var cars = new ArrayList<Carriage>();
        for (int n = 1; n <= 2; n++) {
            var tag = new CompoundTag();
            tag.putInt(N700S.CAR, n);
            cars.add(new Carriage(new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false, tag), null, 0));
        }
        return new Train(UUID.randomUUID(), UUID.randomUUID(), null, cars, new ArrayList<>(List.of(4)), false, 0);
    }

    @GameTest(template = "test_empty")
    public static void n700sBackupSupply(GameTestHelper h) {
        Train train = rig();
        var bus = TrainElectric.get(train);
        h.assertTrue(N700S.batteryCharge(train) == 1 && bus.accumulators == 0, "Reserve starts isolated");
        N700S.batterySwitch(train, true);
        h.assertTrue(N700S.batteryRunning(train) && !E235Variant.running(train)
            && bus.accumulatorCharge == 8 && bus.accumulators == 8, "J reserve is separate from E235 EPS");
        h.assertTrue(N700S.batteryCap(1) == 30d / 72 && N700S.batteryCap(-1) == -30d / 72
            && N700S.batteryCap(.1) == .1, "Battery movement must respect both directions");
        N700S.saveBattery(train, .375);
        N700S.batteryTick(train, true);
        h.assertTrue(!N700S.batteryRunning(train) && bus.accumulators == 0
            && N700S.batteryCharge(train) == .375, "Line return must remove reserve without refilling it");
        var item = new ItemStack(N700S.item(1));
        N700S.packBattery(train, item);
        Train placed = rig();
        N700S.restoreBattery(item, placed.carriages.getFirst().leadingBogey().bogeyData);
        h.assertTrue(!N700S.batteryRunning(placed) && N700S.batteryCharge(placed) == .375,
            "Cab must retain battery charge but not the switch");
        N700S.batterySwitch(placed, true);
        h.assertTrue(TrainElectric.get(placed).accumulatorCharge == 3, "Re-arming must use the saved charge");
        N700S.saveBattery(placed, 0);
        N700S.batteryTick(placed, false);
        h.assertTrue(!N700S.batteryRunning(placed) && TrainElectric.get(placed).accumulators == 0,
            "Exhausted reserve must disconnect");
        N700S.batteryTick(placed, true);
        h.assertTrue(N700S.batteryCharge(placed) > 0 && !N700S.batteryRunning(placed), "Recharge with line only");
        h.succeed();
    }
}
