package net.createrealtrain.integration;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import org.slf4j.LoggerFactory;

final class CraftingQa {
    private static final String IRON = "create:iron_sheet", CASING = "create:railway_casing";

    static void verify(ServerLevel level) {
        for (String car : List.of("e235_0", "e235_motor")) {
            check(level, car, List.of(IRON, "create:display_board", IRON, CASING,
                    car.equals("e235_0") ? "create:controls" : "create:lime_seat", CASING,
                    "minecraft:iron_block", "create_train_controlling_systems:underfloor_sic_vvvf", "minecraft:iron_block"));
        }
        check(level, "yamanote_platform_doors", List.of(IRON, "minecraft:glass_pane", IRON,
                "create:electron_tube", "minecraft:piston", "create:electron_tube",
                CASING, "minecraft:redstone", CASING));
    }

    private static void check(ServerLevel level, String output, List<String> slots) {
        var result = ResourceLocation.fromNamespaceAndPath("createrealtrain", output);
        var stacks = slots.stream().map(id ->
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)))).toList();
        if (stacks.stream().anyMatch(ItemStack::isEmpty)) throw new IllegalStateException("Missing ingredient for " + result);
        CraftingInput grid = CraftingInput.of(3, 3, stacks);
        var recipe = level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, level).orElseThrow();
        var made = recipe.value().assemble(grid, level.registryAccess());
        if (!recipe.id().equals(result) || !made.is(BuiltInRegistries.ITEM.get(result)) || made.getCount() != 1)
            throw new IllegalStateException("Craft produced " + made + " instead of " + result);
        LoggerFactory.getLogger("E235-QA").info("Crafted {} on vanilla 3x3 crafting table using registered recipe {}", made, result);
    }
    private CraftingQa() {}
}
