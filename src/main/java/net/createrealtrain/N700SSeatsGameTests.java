package net.createrealtrain;

import com.mojang.authlib.GameProfile;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.UUID;
import net.createtraincontrol.gametest.TrainTractionGameTests;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public class N700SSeatsGameTests {
    private static CarriageContraptionEntity coach(GameTestHelper h, int number, ItemStack recovered) {
        var car = TrainTractionGameTests.rig(h, 1).entities().getFirst();
        var tag = new CompoundTag();
        Shinkansen.write(tag, Shinkansen.J + number);
        if (!recovered.isEmpty()) N700SSeats.restore(recovered, tag);
        car.getCarriage().leadingBogey().bogeyData = tag;
        var seats = car.getContraption().getSeats();
        for (var seat : E235Layout.e5(Shinkansen.J + number).seats) seats.add(seat.key());
        return car;
    }

    @GameTest(template = "test_empty")
    public static void n700sIndependentSeatTravel(GameTestHelper h) {
        var rider = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "seat-test"));
        var car = coach(h, 2, ItemStack.EMPTY);
        h.assertTrue(!N700SSeats.active(car), "Stock seats use static rendering");
        for (int step = 1; step <= 3; step++) {
            N700SSeats.adjust(car, 99, rider);
            h.assertTrue(N700SSeats.active(car) && Math.abs(N700SSeats.recline(car, 99, 80) - step / 3f) < .0001f,
                "Last seat step " + step);
        }
        car.tickCount += 40;
        N700SSeats.adjust(car, 0, rider);
        h.assertTrue(N700SSeats.recline(car, 99, 0) == .5f && N700SSeats.recline(car, 0, 0) == 0,
            "Adjusting the first seat must not restart the last seat");
        N700SSeats.adjust(car, -1, rider);
        N700SSeats.adjust(car, 100, rider);
        car.tickCount += 40;
        var item = new ItemStack(N700S.item(2));
        N700SSeats.pack(car.getCarriage(), item);
        var restored = coach(h, 2, item);
        for (int i = 0; i < 100; i++) {
            float expected = i == 0 ? 1 / 3f : i == 99 ? 1 : 0;
            h.assertTrue(N700SSeats.recline(restored, i, 0) == expected, "Recovered seat " + i);
        }
        var shorter = coach(h, 3, item);
        h.assertTrue(N700SSeats.recline(shorter, 0, 0) > 0 && N700SSeats.recline(shorter, 99, 0) == 0,
            "A reused motor car must not keep nonexistent seats");
        var cab = coach(h, 1, ItemStack.EMPTY);
        N700SSeats.adjust(cab, cab.getContraption().getSeats().size() - 1, rider);
        h.assertTrue(!N700SSeats.active(cab), "Driver seat must stay fixed");
        N700SSeats.adjust(restored, 99, rider);
        for (int i = 0; i < 3; i++) N700SSeats.adjust(restored, 0, rider);
        restored.tickCount += 79;
        h.assertTrue(N700SSeats.active(restored) && N700SSeats.recline(restored, 99, .5f) > 0,
            "Do not switch to static rendering before return is complete");
        restored.tickCount++;
        h.assertTrue(!N700SSeats.active(restored) && N700SSeats.recline(restored, 99, 0) == 0
            && N700SSeats.recline(car, 99, 0) == 1, "Independent cars and static rendering after reset");
        h.succeed();
    }
}
