package net.createrealtrain.diy;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import java.util.Arrays;
import java.util.List;

@GameTestHolder("create_real_trains")
@PrefixGameTestTemplate(false)
public final class DiyAssemblyGameTests {
    @GameTest(template="rail_yard", batch="diy_bearing", timeoutTicks=170)
    public static void fittingsOnTurningMechanicalBearing(GameTestHelper h) {
        var world = h.getLevel();
        var pivot = h.absolutePos(new BlockPos(5, 5, 21));
        var passenger = block("e235_passenger_door");
        var platform = block("yamanote_platform_gate");
        var seat = block("e235_seat");
        var rail = block("e235_seat_handrail");
        var pole = block("e235_seat_pole");
        Player player = h.makeMockPlayer(GameType.SURVIVAL);
        class Fixture {
            MechanicalBearingBlockEntity bearing;
            ControlledContraptionEntity entity;
            float angle;

            void install() {
                world.setBlockAndUpdate(pivot, AllBlocks.MECHANICAL_BEARING.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
                var first = pivot.above().west(5);
                for (int i=0; i<11; i++) world.setBlockAndUpdate(first.east(i), Blocks.OAK_PLANKS.defaultBlockState());
                player.setYRot(Direction.NORTH.toYRot());
                player.setPos(Vec3.atBottomCenterOf(first.south(3).above()));
                place(first, passenger);
                place(first.east(3), platform);
                place(first.east(8), seat);
                place(first.east(9), rail);
                place(first.east(10), pole);
                // Glue the floor together and glue each fitting's foot. Its upper pieces
                // must be collected by normal Create assembly without a second glue area.
                world.addFreshEntity(new SuperGlueEntity(world, SuperGlueEntity.span(first, first.east(10).above())));
                bearing = (MechanicalBearingBlockEntity)world.getBlockEntity(pivot);
                world.setBlockAndUpdate(pivot.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(BlockStateProperties.FACING, Direction.UP));
            }

            void place(BlockPos floor, Block block) {
                player.setPos(Vec3.atBottomCenterOf(floor.south(2).above()));
                ItemStack stack = new ItemStack(block);
                player.setItemInHand(InteractionHand.MAIN_HAND, stack);
                var hit = new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false);
                h.assertTrue(stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction()
                    && stack.isEmpty(), "The DIY fitting must place in survival with one item: " + block);
            }

            List<BlockPos> cells(Block block) {
                return entity.getContraption().getBlocks().entrySet().stream()
                    .filter(e -> e.getValue().state().is(block)).map(e -> e.getKey()).toList();
            }

            void click(BlockPos local) {
                var at = entity.toGlobalVector(Vec3.atCenterOf(local), 1);
                player.setPos(at.add(0, 0, 1.5));
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                h.assertTrue(entity.handlePlayerInteraction(player, local, Direction.SOUTH, InteractionHand.MAIN_HAND),
                    "A reachable DIY fitting on a mechanical bearing must accept Create interaction: " + local);
            }

            void boardAndOpen() {
                if (!bearing.isRunning()) bearing.assemble();
                entity = bearing.getMovedContraption();
                h.assertTrue(entity != null, "Create must assemble the fittings");
                h.assertTrue(cells(passenger).size()==6 && cells(platform).size()==8
                        && cells(seat).size()==1 && cells(rail).size()==2 && !cells(pole).isEmpty(),
                    "The bearing must pick up both whole doorways, the seat, its end screen and its grab pole");
                angle = entity.getAngle(1);
                click(cells(passenger).getLast());
                click(cells(platform).getLast());
                var seatPos = cells(seat).getFirst();
                h.assertTrue(entity.getContraption().getSeats().contains(seatPos), "Create must collect the DIY seat");
                click(seatPos);
                h.assertTrue(player.getVehicle()==entity && seatPos.equals(entity.getContraption().getSeatOf(player.getUUID())),
                    "The player must occupy the selected seat on the assembled bearing");
            }

            void checkOpened() {
                h.assertTrue(Math.abs(entity.getAngle(1)-angle)>.1, "The bearing must really turn while the doors open");
                player.stopRiding();
                for (Block door : List.of(passenger, platform)) {
                    for (var pos : cells(door)) {
                        var state = entity.getContraption().getBlocks().get(pos).state();
                        h.assertTrue(state.getValue(BlockStateProperties.OPEN) && step(state)==8,
                            "Every section must finish opening while assembled: " + state);
                    }
                    click(cells(door).getFirst());
                }
            }

            void checkOpeningBetweenTicks() {
                for (Block door : List.of(passenger,platform)) {
                    var anchor = cells(door).stream().filter(pos ->
                        PassengerDoorBlock.isAnchor(entity.getContraption().getBlocks().get(pos).state())).findFirst().orElseThrow();
                    var drive = PassengerDoorDrive.moving(entity,anchor);
                    long tick = world.getGameTime();
                    float a = PassengerDoorDrive.fraction(drive.state(),drive.motion(),tick);
                    float b = PassengerDoorDrive.fraction(drive.state(),drive.motion(),tick+.5);
                    float c = PassengerDoorDrive.fraction(drive.state(),drive.motion(),tick+1);
                    h.assertTrue(0 < a && a < b && b < c && c < 1,"Both mounted door models must interpolate between collision steps");
                }
            }

            void disassembleDuringClose() {
                for (Block door : List.of(passenger, platform)) {
                    BlockState state = entity.getContraption().getBlocks().get(cells(door).getFirst()).state();
                    h.assertTrue(!state.getValue(BlockStateProperties.OPEN) && step(state)<8 && step(state)>0,
                        "Before disassembly both moving doorways should be part-way closed: " + state);
                }
                bearing.disassemble();
                world.removeBlock(pivot.below(), false);
            }

            void checkRestored() {
                for (Block door : List.of(passenger, platform)) {
                    int count=0;
                    for (var pos : BlockPos.betweenClosed(pivot.offset(-7,1,-7),pivot.offset(7,5,7))) {
                        var state=world.getBlockState(pos);
                        if (!state.is(door)) continue;
                        count++;
                        h.assertTrue(!state.getValue(BlockStateProperties.OPEN) && step(state)==0,
                            "The re-placed doorway must finish closing: " + state);
                    }
                    h.assertTrue(count==(door==passenger?6:8), "Disassembly lost door sections: " + door + " " + count);
                }
                h.succeed();
            }
        }
        var fixture = new Fixture();
        fixture.install();
        h.runAtTickTime(12, fixture::boardAndOpen);
        h.runAtTickTime(34, fixture::checkOpeningBetweenTicks);
        h.runAtTickTime(76, fixture::checkOpened);
        h.runAtTickTime(98, fixture::disassembleDuringClose);
        h.runAtTickTime(165, fixture::checkRestored);
    }

    private static int step(BlockState state) {
        return (Integer)state.getValue(state.getBlock().getStateDefinition().getProperty("step"));
    }

    private static Block block(String path) {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("create_real_trains",path));
    }

    @GameTest(template="rail_yard", batch="diy_crafting")
    public static void fittingsCraftOnVanillaTable(GameTestHelper h) {
        var world=h.getLevel();
        for (String name : List.of("e235_passenger_door","yamanote_platform_gate","e235_seat","e235_seat_handrail","e235_seat_pole")) {
            var key=ResourceLocation.fromNamespaceAndPath("create_real_trains",name);
            var recipe=world.getRecipeManager().byKey(key).orElseThrow().value();
            var slots=recipe.getIngredients().stream().map(i -> Arrays.stream(i.getItems()).findFirst().orElse(ItemStack.EMPTY)).toList();
            var width=recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : Math.min(3,slots.size());
            var input=CraftingInput.of(width,(slots.size()+width-1)/width,slots);
            var result=world.getRecipeManager().getRecipeFor(RecipeType.CRAFTING,input,world).orElseThrow();
            h.assertTrue(result.id().equals(key) && result.value().assemble(input,world.registryAccess()).is(block(name).asItem()),
                "The crafting table must select the matching DIY recipe: " + name);
        }
        h.succeed();
    }
}
