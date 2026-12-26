package net.createrealtrain;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.trains.entity.Carriage;
import com.simibubi.create.content.trains.entity.CarriageBogey;
import java.util.List;
import net.createrealtrain.mixin.E235CarriageAccess;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class E235BogeyMigrationGameTests {
    private static Carriage saved(GameTestHelper h, Item item, String style, boolean reverse) {
        var tag = new CompoundTag();
        tag.putString("BogeyStyle", style);
        tag.putInt("E235AuxiliaryCharge", 29100);
        var car = new Carriage(new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false, tag),
            new CarriageBogey(AllBlocks.SMALL_BOGEY.get(), false, tag.copy()), E235Layout.BOGEY_SPACING);
        var stack = new ItemStack(item);
        var prefab = new E235Prefab(h.getLevel(), stack, E235CarItem.isIntermediate(stack), reverse,
            item == E235Stock.SEIBU_CAB.get() ? 2071 : 0);
        var saved = ((E235CarriageAccess) car).createrealtrain$savedEntity();
        saved.putString("id", "create:carriage_contraption");
        var body = prefab.writeNBT(h.getLevel().registryAccess(), false);
        if (style.startsWith("createrealtrain:")) {
            for (var raw : body.getCompound("Blocks").getList("Palette", Tag.TAG_COMPOUND)) {
                var state = (CompoundTag) raw;
                state.putString("Name", state.getString("Name").replace("create_real_trains:", "createrealtrain:"));
            }
        }
        saved.put("Contraption", body);
        return car;
    }

    @GameTest(template = "test_empty")
    public static void recoverE235BogeysBeforeClientSync(GameTestHelper h) {
        var cars = List.of(saved(h, E235Stock.CAR.get(), "createrealtrain:tr264", false),
            saved(h, E235Stock.MOTOR.get(), "create:standard", false),
            saved(h, E235Stock.TRAILER.get(), "createrealtrain:tr255a", false),
            saved(h, E235Stock.CAR.get(), "create:standard", true));
        h.assertTrue(E235BogeyMigration.restore(cars) == 8, "Recover both bogeys of all four saved cars");
        var expected = List.of(E235Stock.BOGEY, E235Stock.MOTOR_BOGEY, E235Stock.TRAILER_BOGEY, E235Stock.BOGEY);
        for (int i = 0; i < cars.size(); i++) {
            var car = cars.get(i);
            for (var bogey : List.of(car.leadingBogey(), car.trailingBogey())) {
                h.assertTrue(bogey.getStyle().id.equals(expected.get(i)), "Create resolves the native car style");
                h.assertTrue(bogey.bogeyData.getInt("E235AuxiliaryCharge") == 29100, "Keep unrelated train data");
            }
        }
        h.assertTrue(E235BogeyMigration.restore(cars) == 0, "No change on the next load");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void leaveUnrelatedBogeysAlone(GameTestHelper h) {
        var cab = saved(h, E235Stock.CAR.get(), "create:standard", false);
        var seibu = saved(h, E235Stock.SEIBU_CAB.get(), "create:standard", true);
        var custom = saved(h, E235Stock.MOTOR.get(), "example:custom", false);
        var e5 = saved(h, E235Stock.CAR.get(), "create:standard", true);
        e5.trailingBogey().bogeyData.putInt(E5.CAR, 10);
        var ordinary = saved(h, E235Stock.CAR.get(), "create:standard", true);
        ((E235CarriageAccess) ordinary).createrealtrain$savedEntity().remove("Contraption");
        for (var other : List.of(seibu, custom, e5, ordinary)) {
            var before = other.leadingBogey().bogeyData.copy();
            h.assertTrue(E235BogeyMigration.restore(List.of(cab, other)) == 0 &&
                before.equals(other.leadingBogey().bogeyData) &&
                "create:standard".equals(cab.leadingBogey().bogeyData.getString("BogeyStyle")),
                "Mixed or unrecognized trains must remain entirely unchanged");
        }
        h.succeed();
    }
}
