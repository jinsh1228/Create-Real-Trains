package net.createrealtrain;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.simibubi.create.content.trains.entity.Train;
import java.util.function.Function;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

/** Manual selection only. Normal traction always starts on the overhead line. */
final class N700SCommands {
    private N700SCommands() {}

    private enum Action { ON, OFF, STATUS }

    static LiteralArgumentBuilder<CommandSourceStack> battery(Function<CommandSourceStack, Train> nearby) {
        var node = Commands.literal("battery");
        for (var action : Action.values()) {
            node.then(Commands.literal(action.name().toLowerCase(java.util.Locale.ROOT))
                .executes(ctx -> run(ctx.getSource(), nearby.apply(ctx.getSource()), action)));
        }
        return node;
    }

    private static int fail(CommandSourceStack source, String id) {
        source.sendFailure(Component.translatable("message.create_real_trains." + id));
        return 0;
    }

    private static int run(CommandSourceStack source, Train train, Action action) {
        if (!N700S.is(train)) return fail(source, "n700s_near");
        var player = source.getPlayer();
        if (player == null || !player.getUUID().equals(train.owner)) return fail(source, "n700s_battery_owner");
        if (train.derailed || Math.abs(train.speed) > .00001) return fail(source, "n700s_battery_stop");
        if (action == Action.ON) {
            if (CabProtection.sending(train)) return fail(source, "te_on");
            if (E235Power.energized(train)) return fail(source, "n700s_battery_live");
            if (train.carriages.size() < 2 || !N700S.motor(N700S.number(train.carriages.get(1))))
                return fail(source, "n700s_battery_motor");
            if (N700S.batteryCharge(train) <= .001) return fail(source, "n700s_battery_empty");
            N700S.batterySwitch(train, true);
        } else if (action == Action.OFF) {
            N700S.batterySwitch(train, false);
        }
        boolean active = N700S.batteryRunning(train);
        int percent = (int) Math.ceil(100 * N700S.batteryCharge(train));
        source.sendSuccess(() -> Component.translatable("message.create_real_trains.n700s_battery_"
                + (active ? "on" : "off"), percent, N700S.BATTERY_KMH), false);
        return 1;
    }
}
