package net.createrealtrain;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import net.createrealtrain.integration.ServiceInformation;
import net.createrealtrain.integration.ServiceInformation.Kind;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import com.simibubi.create.content.trains.entity.Train;
import com.simibubi.create.content.trains.schedule.Schedule;
import com.simibubi.create.content.trains.schedule.ScheduleEntry;
import com.simibubi.create.content.trains.schedule.destination.ChangeThrottleInstruction;
import com.simibubi.create.content.trains.schedule.destination.ChangeTitleInstruction;
import com.simibubi.create.content.trains.schedule.destination.DestinationInstruction;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.createtraincontrol.train.TrainAssembly;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createtraincontrol.train.TrainPerformance;
import net.createtraincontrol.train.TrainMascon;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

public final class E235SpeedCommand {
    private static final String BACKUP = "E235ServiceCurve";
    private static final String TIMETABLE = "E235LocalSchedule";
    private static final List<String> LOCAL = List.of("西日暮里","田端（駒込方面）","駒込","田端（西日暮里方面）");

    private E235SpeedCommand() {}

    private enum Stock {
        E235, E5_SET, J;
        boolean matches(Train train) {
            return this == J ? N700S.is(train) : this == E5_SET ? E5.is(train) : !Shinkansen.is(train);
        }
        String near() { return this == J ? "n700s_near" : this == E5_SET ? "e5_near" : "speed_near"; }
    }

    static void register(RegisterCommandsEvent event) {
        registerStock(event, Stock.E235);
        registerStock(event, Stock.E5_SET);
        registerStock(event, Stock.J);
    }

    private static void registerStock(RegisterCommandsEvent event, Stock stock) {
        var ads=Commands.literal("ad");
        ads.then(Commands.literal("video").then(Commands.argument("address", StringArgumentType.greedyString())
            .executes(ctx -> select(ctx.getSource(), false, net.createrealtrain.integration.MediaLink.VIDEO,
                StringArgumentType.getString(ctx, "address").strip(), Stock.E235))));
        String[] options={"auto","loop","spring","coast","night"};
        for (int i=0;i<options.length;i++) {
            final int selection=i;
            ads.then(Commands.literal(options[i]).executes(context -> select(context.getSource(),false,selection)));
        }
        var delay=Commands.argument("minutes",IntegerArgumentType.integer(1,1440));
        information(delay,Kind.DELAY,stock);
        var suspend=Commands.literal("suspend");
        information(suspend,Kind.SUSPEND,stock);
        var resume=Commands.literal("resume");
        information(resume,Kind.RESUME,stock);
        var layout=Commands.literal("lcd")
            .then(Commands.literal("info")
                .then(Commands.literal("delay").then(delay))
                .then(suspend).then(resume)
                .then(Commands.literal("clear").executes(ctx -> publish(ctx.getSource(),Kind.NORMAL,"",0,stock))))
            .then(Commands.literal("line").executes(ctx->select(ctx.getSource(),false,-3,"",stock)))
            .then(net.createrealtrain.integration.StationTransfers.commands())
            .then(Commands.literal("loop").executes(ctx->select(ctx.getSource(),false,-4,"",stock))
                .then(Commands.argument("route",StringArgumentType.greedyString())
                    .executes(ctx->select(ctx.getSource(),false,-4,StringArgumentType.getString(ctx,"route"),stock))));
        var pantograph = Commands.literal("pantograph")
            .then(Commands.argument("car", IntegerArgumentType.integer(1))
                .then(Commands.literal("up").executes(ctx -> pantograph(ctx.getSource(),
                    IntegerArgumentType.getInteger(ctx, "car"), true, stock)))
                .then(Commands.literal("down").executes(ctx -> pantograph(ctx.getSource(),
                    IntegerArgumentType.getInteger(ctx, "car"), false, stock))));
        if (stock == Stock.J) {
            event.getDispatcher().register(Commands.literal("n700s").then(pantograph).then(layout)
                .then(N700SCommands.battery(source -> nearby(source, Stock.J)))
                .then(Commands.literal("line")
                    .then(Commands.literal("tokaido").executes(ctx -> section(ctx.getSource(),false)))
                    .then(Commands.literal("sanyo").executes(ctx -> section(ctx.getSource(),true)))));
            return;
        }
        if (stock == Stock.E5_SET) {
            event.getDispatcher().register(Commands.literal("e5").then(pantograph).then(layout));
            return;
        }
        event.getDispatcher().register(Commands.literal("e235").then(ads).then(layout).then(pantograph)
            .then(Commands.literal("battery").executes(context -> select(context.getSource(),false,-2))).then(Commands.literal("speed")
            .then(Commands.literal("160").executes(context -> select(context.getSource(),true,-1)))
            .then(Commands.literal("normal").executes(context -> select(context.getSource(),false,-1)))));
    }

    private static int section(CommandSourceStack source, boolean sanyo) {
        var train = nearby(source, Stock.J);
        if (train == null) return fail(source, Stock.J.near());
        if (!mayEdit(source, train)) return fail(source, "speed_owner");
        if (train.derailed || Math.abs(train.speed) > .00001) return fail(source, "stop_first");
        if (CabProtection.sending(train)) return fail(source, "te_on");
        train.carriages.getFirst().leadingBogey().bogeyData.putBoolean(N700S.SANYO, sanyo);
        E235Formation.refresh(source.getLevel(), train);
        source.sendSuccess(() -> Component.translatable(sanyo ? "message.create_real_trains.n700s_sanyo"
            : "message.create_real_trains.n700s_tokaido", N700S.limit(train)), false);
        return 1;
    }

    private static int pantograph(CommandSourceStack source, int number, boolean up, Stock stock) {
        var train = nearby(source, stock);
        if (train == null) {
            return fail(source, stock.near());
        }
        if (!mayEdit(source, train)) {
            return fail(source, "speed_owner");
        }
        if (train.derailed || Math.abs(train.speed) > .001) {
            return fail(source, "pantograph_stop");
        }
        if (CabProtection.sending(train)) {
            return fail(source, "te_on");
        }
        if (!E235Power.setCar(train, source.getPlayer(), number, up)) {
            return fail(source, "pantograph_missing");
        }
        source.sendSuccess(() -> Component.translatable(up ? "message.create_real_trains.pantograph_up"
            : "message.create_real_trains.pantograph_down", number), false);
        return 1;
    }

    private static void information(ArgumentBuilder<CommandSourceStack,?> node, Kind kind, Stock stock) {
        node.executes(ctx -> publish(ctx.getSource(),kind,"",
            kind==Kind.DELAY ? IntegerArgumentType.getInteger(ctx,"minutes") : 0, stock));
        node.then(Commands.argument("line",StringArgumentType.greedyString())
            .executes(ctx -> publish(ctx.getSource(),kind,StringArgumentType.getString(ctx,"line").strip(),
                kind==Kind.DELAY ? IntegerArgumentType.getInteger(ctx,"minutes") : 0, stock)));
    }

    private static int publish(CommandSourceStack source, Kind kind, String line, int minutes, Stock stock) {
        var train=nearby(source, stock);
        if (train==null) return fail(source, stock.near());
        if (!mayEdit(source,train)) return fail(source,"speed_owner");
        if (line.length()>96 || line.chars().anyMatch(Character::isISOControl) ||
                line.contains("|") && !line.matches("[^|]+[|][^|]+"))
            return fail(source,"lcd_info_invalid");
        ServiceInformation.publish(train,kind,line,minutes);
        source.sendSuccess(()->Component.translatable("message.create_real_trains.lcd_info"),false);
        return 1;
    }

    private static boolean mayEdit(CommandSourceStack source,Train train) {
        var player=source.getPlayer();
        return player!=null && (player.isCreative() || player.hasPermissions(2) || player.getUUID().equals(train.owner));
    }

    private static Train nearby(CommandSourceStack source, Stock stock) {
        var player = source.getPlayer();
        if (player == null) return null;
        var world = player.serverLevel();
        var car = player.getVehicle() instanceof CarriageContraptionEntity riding ? riding
            : world.getEntitiesOfClass(CarriageContraptionEntity.class,player.getBoundingBox().inflate(16),
                c -> c.getCarriage() != null && E235Layout.isCar(c.getContraption())
                    && stock.matches(c.getCarriage().train) && Seibu2071.number(c.getContraption()) == 0).stream()
                .min(Comparator.comparingDouble(c -> c.getBoundingBox().distanceToSqr(player.position()))).orElse(null);
        if (car == null || car.getCarriage() == null || !E235Layout.isCar(car.getContraption())
                || Seibu2071.number(car.getContraption())!=0 || !stock.matches(car.getCarriage().train))
            return null;
        return car.getCarriage().train;
    }

    private static int select(CommandSourceStack source, boolean high, int selection) {
        return select(source,high,selection,"",Stock.E235);
    }

    private static int select(CommandSourceStack source, boolean high, int selection, String route, Stock stock) {
        var train=nearby(source, stock);
        if (train==null) return fail(source, stock.near());
        if (selection==-2) {
            if (E235Variant.rapid(train)) source.sendSuccess(()->Component.translatable(
                E235Variant.running(train)?"message.create_real_trains.eps_on":"message.create_real_trains.eps_off",
                E235Variant.percent(train),E235Variant.EPS_KMH),false);
            int percent=(int)Math.ceil(E235Auxiliary.charge(train)*100d/E235Auxiliary.CAPACITY);
            source.sendSuccess(() -> Component.translatable("message.create_real_trains.battery",percent,
                Component.translatable("message.create_real_trains.supply_"+E235Auxiliary.supply(train).name().toLowerCase(java.util.Locale.ROOT))),false);
            return 1;
        }
        if (!mayEdit(source,train))
            return fail(source,"speed_owner");
        if (Math.abs(train.speed) > .00001) return fail(source,"stop_first");
        if (selection==-3 || selection==-4) {
            boolean ring=selection==-4;
            if (!net.createrealtrain.integration.PassengerInfo.configureLoop(
                train.carriages.getFirst().leadingBogey().bogeyData,ring,route)) return fail(source,"lcd_loop_error");
            com.simibubi.create.Create.RAILWAYS.markTracksDirty();
            source.sendSuccess(() -> Component.translatable(ring ? "message.create_real_trains.lcd_loop" :
                "message.create_real_trains.lcd_line"),false);
            return 1;
        }
        if (selection>=0) {
            var settings = train.carriages.getFirst().leadingBogey().bogeyData;
            boolean video = selection == net.createrealtrain.integration.MediaLink.VIDEO;
            if (video && !net.createtraincontrol.displayboard.BoardMedia.allowed(route)) {
                source.sendFailure(Component.translatable("machine.create_real_trains.board.rejected"));
                return 0;
            }
            net.createrealtrain.integration.MediaLink.set(settings, video ? route : "");
            settings.putInt(net.createrealtrain.integration.PassengerInfo.AD, selection);
            com.simibubi.create.Create.RAILWAYS.markTracksDirty();
            source.sendSuccess(() -> Component.translatable("message.create_real_trains.ad_changed"),false);
            return 1;
        }
        var result = set(source.getLevel(),train,high);
        if (result == null) return fail(source,"speed_motor");
        source.sendSuccess(() -> Component.translatable("message.create_real_trains." + result),false);
        return 1;
    }

    private static int fail(CommandSourceStack source, String key) {
        source.sendFailure(Component.translatable("message.create_real_trains." + key));
        return 0;
    }

    public static String set(ServerLevel world, Train train, boolean high) {
        if (high && E235Variant.rapid(train)) return "rapid_limit";
        if (TrainMascon.session(train) != null) return "speed_manual";
        var data = train.carriages.getFirst().leadingBogey().bogeyData;
        if (!high && !data.contains(BACKUP,Tag.TAG_COMPOUND)) return "speed_normal";
        if (high && data.contains(BACKUP,Tag.TAG_COMPOUND))
            return data.contains(TIMETABLE) ? "speed_express" : "speed_160";
        var stock = TrainAssemblyData.get(world).getOrCapture(world,train);
        if (!stock.valid() || stock.ratedElectric() <= 0) return null;
        var current = train.runtime.getSchedule();
        var registries = world.registryAccess();
        if (high) {
            if (stock.performance().ratedWatts() <= 0) return null;
            var fast = E235Drive.highSpeedTrial(stock);
            var express = train.runtime.paused ? null : express(current,train);
            data.put(BACKUP,stock.performance().save());
            if (express != null) {
                data.put(TIMETABLE,current.write(registries));
                train.runtime.setSchedule(express,train.runtime.isAutoSchedule);
            }
            E235Drive.install(world,train,fast);
            return express == null ? "speed_160" : "speed_express";
        }
        var original = TrainPerformance.load(data.getCompound(BACKUP));
        if (data.contains(TIMETABLE) && destinations(current).equals(List.of(LOCAL.get(0),LOCAL.get(2)))) {
            var local = Schedule.fromTag(registries,data.getCompound(TIMETABLE));
            var station = train.getCurrentStation();
            int index = station == null ? -1 : LOCAL.indexOf(station.name);
            if (index >= 0) local.savedProgress = index * 3;
            boolean paused = train.runtime.paused;
            train.runtime.setSchedule(local,train.runtime.isAutoSchedule);
            train.runtime.paused = paused;
        }
        data.remove(BACKUP);
        data.remove(TIMETABLE);
        // Recoupling may have changed the actual electric equipment while the trial was active.
        var restored = original.ratedWatts() == stock.ratedElectric()
            && original.kilograms() == stock.performance().kilograms()
            ? new TrainAssembly(stock.cars(),original,stock.ratedElectric(),stock.efficiency(),stock.valid(),stock.massSource())
            : E235Drive.rated(stock,stock.ratedElectric(),Math.max(1,(int)Math.round(original.nominalSpeed()*72)));
        E235Drive.install(world,train,restored);
        return "speed_normal";
    }

    private static List<String> destinations(Schedule schedule) {
        if (schedule == null) return List.of();
        return schedule.entries.stream().map(e -> e.instruction).filter(DestinationInstruction.class::isInstance)
            .map(instruction -> instruction.getData().getString("Text")).toList();
    }

    private static Schedule express(Schedule local, Train train) {
        if (local == null || !local.cyclic || local.entries.size() != 12 || !destinations(local).equals(LOCAL)) return null;
        var entries = new ArrayList<ScheduleEntry>();
        for (int stop = 0; stop < 4; stop++) {
            var group = local.entries.subList(stop * 3,stop * 3 + 3);
            if (!(group.get(0).instruction instanceof ChangeTitleInstruction)
                || !(group.get(1).instruction instanceof ChangeThrottleInstruction)
                || !(group.get(2).instruction instanceof DestinationInstruction)) return null;
            if (stop == 0 || stop == 2) {
                entries.add(group.get(0));
                var throttle = new ChangeThrottleInstruction();
                throttle.getData().putInt("Value",100);
                entries.add(new ScheduleEntry(throttle,List.of()));
                entries.add(group.get(2));
            }
        }
        var station = train.getCurrentStation();
        boolean towardsKomagome = station != null && (station.name.equals(LOCAL.get(2)) || station.name.equals(LOCAL.get(1)));
        return new Schedule(entries,true,towardsKomagome ? 3 : 0);
    }
}
