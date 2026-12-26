package net.createtraincontrol.gametest;

import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercise all CRT registrars in both the standalone and optional-mod GameTest profiles. */
@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SurvivalRecipeGameTests {
    private static final String MOD = CreateTrainControl.MOD_ID;

    private static boolean own(ResourceLocation id) {
        return id.getNamespace().equals(MOD);
    }

    private static ResourceLocation id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    /** External inputs are actual survival materials, never arbitrary objects in a loaded mod's registry. */
    private static final Set<String> CREATE_MATERIALS = Set.of(
        "andesite_alloy", "andesite_casing", "brass_casing", "brass_sheet", "cogwheel", "controls",
        "copper_nugget", "copper_sheet", "display_board", "electron_tube", "fluid_pipe", "fluid_tank",
        "golden_sheet", "iron_sheet", "lime_seat", "blue_seat", "brown_seat", "white_seat",
        "mechanical_pump", "precision_mechanism", "railway_casing",
        "redstone_link", "shaft", "steam_engine", "track", "track_observer");
    private static final Set<String> VANILLA_MATERIALS = Set.of(
        "black_dye", "blue_dye", "brown_dye", "coal", "charcoal", "copper_ingot", "glass", "glass_pane",
        "glow_ink_sac", "gold_nugget", "green_dye", "iron_bars", "iron_block", "iron_ingot", "iron_nugget", "jukebox",
        "light_blue_wool", "light_gray_concrete", "lime_dye", "lime_wool", "note_block", "paper", "piston", "quartz", "red_dye",
        "redstone", "redstone_block", "redstone_lamp", "redstone_torch", "smooth_stone", "stone_button",
        "white_concrete", "white_terracotta", "yellow_concrete", "yellow_dye");

    private static boolean available(ItemStack stack, Set<Item> made) {
        if (stack.isEmpty()) return false;
        ResourceLocation key = id(stack.getItem());
        return switch (key.getNamespace()) {
            case "minecraft" -> VANILLA_MATERIALS.contains(key.getPath());
            case "create" -> CREATE_MATERIALS.contains(key.getPath());
            case "railways" -> key.getPath().equals("track_monorail");
            case "createdieselgenerators" -> key.getPath().equals("diesel_engine");
            default -> made.contains(stack.getItem());
        };
    }

    private record Step(ResourceLocation recipe, Item output, List<Ingredient> inputs, Item intermediate) {
        boolean accessible(Set<Item> made) {
            return inputs.stream().allMatch(input -> Arrays.stream(input.getItems()).anyMatch(s -> available(s, made)));
        }
    }

    private static Step readStep(GameTestHelper h, ResourceLocation key, Recipe<?> recipe) {
        ItemStack result = recipe.getResultItem(h.getLevel().registryAccess());
        h.assertTrue(!result.isEmpty() && own(id(result.getItem())), "Invalid CRT result for " + key);
        List<Ingredient> inputs = new ArrayList<>();
        Item intermediate = null;
        if (recipe instanceof SequencedAssemblyRecipe seq) {
            // The placeholder is produced inside the sequence. Treat only the starting item
            // and the other materials on each pass as external prerequisites.
            inputs.add(seq.getIngredient());
            var state = seq.getTransitionalItem();
            h.assertTrue(!state.isEmpty() && own(id(state.getItem())) && seq.getLoops() > 0
                && !seq.getSequence().isEmpty() && seq.getOutputChance() > 0, "Broken assembly in " + key);
            intermediate = state.getItem();
            for (var stage : seq.getSequence()) {
                var operation = stage.getRecipe();
                var slots = operation.getIngredients();
                h.assertTrue(!slots.isEmpty() && slots.get(0).test(state)
                    && operation.getResultItem(h.getLevel().registryAccess()).is(intermediate),
                    "A stage does not accept and return the same in-process item in " + key);
                inputs.addAll(slots.subList(1, slots.size()));
            }
        } else {
            for (Ingredient ingredient : recipe.getIngredients())
                if (!ingredient.isEmpty()) inputs.add(ingredient);
        }
        h.assertTrue(!inputs.isEmpty(), "No ingredients in " + key);
        for (var input : inputs)
            h.assertTrue(!input.hasNoItems() && !input.isEmpty(), "Missing ingredient or empty tag in " + key);
        return new Step(key, result.getItem(), inputs, intermediate);
    }

    @GameTest(template = "test_empty")
    public static void everyRegisteredItemHasSurvivalPath(GameTestHelper h) {
        Set<Item> made = new HashSet<>();
        // Both blocks generate naturally in the Overworld and are obtainable with Silk Touch.
        // Raw silicon is also produced by crushing. It must not need to be seeded here.
        for (String ore : List.of("silicon_ore", "deepslate_silicon_ore")) {
            var block = BuiltInRegistries.ITEM.get(CreateTrainControl.location(ore));
            h.assertTrue(block != Items.AIR, "Missing ore " + ore);
            made.add(block);
        }
        List<Step> pending = new ArrayList<>();
        for (var holder : h.getLevel().getRecipeManager().getRecipes())
            if (own(holder.id())) pending.add(readStep(h, holder.id(), holder.value()));

        // An unseeded cycle never advances. Check every recipe, including alternative paths.
        int oldSize;
        do {
            oldSize = pending.size();
            pending.removeIf(step -> {
                if (!step.accessible(made)) return false;
                if (step.intermediate() != null) made.add(step.intermediate());
                made.add(step.output());
                return true;
            });
        } while (!pending.isEmpty() && pending.size() < oldSize);
        h.assertTrue(pending.isEmpty(), "Unreachable recipes " + pending.stream().map(Step::recipe).toList());
        var missing = BuiltInRegistries.ITEM.stream().filter(item -> own(id(item)) && !made.contains(item)
            && !net.createtraincontrol.timetable.LegacyFixtures.isRecoveryItem(item))
            .map(SurvivalRecipeGameTests::id).sorted().toList();
        h.assertTrue(missing.isEmpty(), "Registered items with no survival path " + missing);
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void shinkansenGateDyeComesFromCactus(GameTestHelper h) {
        var level = h.getLevel();
        var smelting = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING,
            new net.minecraft.world.item.crafting.SingleRecipeInput(new ItemStack(Items.CACTUS)), level);
        h.assertTrue(smelting.isPresent() && smelting.get().value()
            .getResultItem(level.registryAccess()).is(Items.GREEN_DYE), "Missing cactus to green dye recipe");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void concreteSlabTrackKeepsTrackCount(GameTestHelper h) {
        var world = h.getLevel();
        var manager = world.getRecipeManager();
        var key = CreateTrainControl.location("shinkansen_slab_track");
        var track = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "track"));
        var alloy = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("create", "andesite_alloy"));
        var slots = new ArrayList<ItemStack>();
        for (int i = 0; i < 9; i++) {
            slots.add(new ItemStack(switch (i) {
                case 3, 5 -> Items.LIGHT_GRAY_CONCRETE;
                case 4 -> alloy;
                default -> track;
            }));
        }
        var grid = CraftingInput.of(3, 3, slots);
        var match = manager.getRecipeFor(RecipeType.CRAFTING, grid, world).orElseThrow();
        var stack = match.value().assemble(grid, world.registryAccess());
        h.assertTrue(match.id().equals(key) && stack.is(BuiltInRegistries.ITEM.get(key)) && stack.getCount() == 6,
            "Six Create tracks, two concrete blocks and one alloy must make six slab tracks");
        slots.set(3, new ItemStack(Items.LIGHT_GRAY_CONCRETE_POWDER));
        var powder = CraftingInput.of(3, 3, slots);
        h.assertTrue(manager.getRecipesFor(RecipeType.CRAFTING, powder, world).stream()
            .noneMatch(recipe -> recipe.id().equals(key)), "Slab track requires hardened concrete");
        h.succeed();
    }

    @GameTest(template = "test_empty")
    public static void workbenchProducesEveryCrtRecipe(GameTestHelper h) {
        ServerLevel world = h.getLevel();
        var manager = world.getRecipeManager();
        for (var holder : manager.getRecipes()) {
            if (!own(holder.id()) || !(holder.value() instanceof CraftingRecipe recipe)) continue;
            var slots = new ArrayList<ItemStack>();
            for (var part : recipe.getIngredients()) {
                if (part.isEmpty()) slots.add(ItemStack.EMPTY);
                else {
                    var variants = part.getItems();
                    h.assertTrue(variants.length > 0 && !variants[0].isEmpty(), "Empty ingredient in " + holder.id());
                    slots.add(variants[0].copyWithCount(1));
                }
            }
            int width = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : Math.min(3, slots.size());
            h.assertTrue(width > 0 && width <= 3 && slots.size() <= width * 3, "Not a workbench recipe " + holder.id());
            while (slots.size() % width != 0) slots.add(ItemStack.EMPTY);
            var grid = CraftingInput.of(width, slots.size() / width, slots);
            var matches = manager.getRecipesFor(RecipeType.CRAFTING, grid, world);
            h.assertTrue(matches.size() == 1 && matches.getFirst().id().equals(holder.id()),
                "Missing or ambiguous " + holder.id() + " matched " + matches.stream().map(m -> m.id()).toList());
            var selected = manager.getRecipeFor(RecipeType.CRAFTING, grid, world).orElseThrow();
            var made = selected.value().assemble(grid, world.registryAccess());
            var expected = recipe.getResultItem(world.registryAccess());
            h.assertTrue(!made.isEmpty() && made.is(expected.getItem()) && made.getCount() == expected.getCount(),
                "Unexpected workbench output for " + holder.id() + " got " + made);
        }
        var vanilla = CraftingInput.of(3, 1, List.of(new ItemStack(Items.SMOOTH_STONE),
            new ItemStack(Items.SMOOTH_STONE), new ItemStack(Items.SMOOTH_STONE)));
        var slab = manager.getRecipeFor(RecipeType.CRAFTING, vanilla, world).orElseThrow();
        h.assertTrue(slab.value().assemble(vanilla, world.registryAccess()).is(Items.SMOOTH_STONE_SLAB),
            "Platform edging must not take over the vanilla slab recipe");
        h.succeed();
    }
}
