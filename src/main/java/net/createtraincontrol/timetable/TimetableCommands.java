package net.createtraincontrol.timetable;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.simibubi.create.Create;
import java.nio.charset.StandardCharsets;
import java.util.*;
import net.createtraincontrol.timetable.Timetable.*;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.ChatFormatting;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/** The same records are used by schedule instructions, the station editors and these operator commands. */
final class TimetableCommands {
    private TimetableCommands() {}
    private static final String KEY="create_real_trains.timetable.";
    private static String token(CommandContext<CommandSourceStack> c,String name) {
        return StringArgumentType.getString(c,name).strip();
    }
    private static UUID id(String type,String key){
        return UUID.nameUUIDFromBytes(("crt/"+type+"/"+key).getBytes(StandardCharsets.UTF_8));
    }
    private static UUID train(CommandContext<CommandSourceStack> c){return UuidArgument.getUuid(c,"train");}
    private static int done(CommandContext<CommandSourceStack> c,Object item) {
        Timetable.refresh(c.getSource().getServer());
        c.getSource().sendSuccess(()->Component.translatable(KEY+"saved",String.valueOf(item)),true);
        return 1;
    }
    private static int fail(CommandContext<CommandSourceStack> c,String message) {
        c.getSource().sendFailure(Component.translatable(KEY+"invalid",message));
        return 0;
    }
    static Map<Integer,Times> offsets(String spec) {
        Map<Integer,Times> stops=new TreeMap<>();
        for (var field:spec.strip().split("[, ]+")) {
            String[] pair=field.split(":",-1);
            if (pair.length!=3) throw new IllegalArgumentException(field);
            int entry=Integer.parseInt(pair[0]);
            Times times=new Times(Integer.parseInt(pair[1])*20L,Integer.parseInt(pair[2])*20L);
            if(entry<0 || !times.isKnown() || stops.put(entry,times)!=null) throw new IllegalArgumentException(field);
        }
        return stops;
    }
    static void register(RegisterCommandsEvent event) {
        var root=Commands.literal("crttime").requires(s->s.hasPermission(2));
        root.then(Commands.literal("list").executes(c->{
            for (var line:Timetable.lines()) show(c,line.name()+"  "+line.id()+"  ×"+line.trainIds().size());
            for (var type:Timetable.categories()) show(c,type.name()+"  "+type.id());
            for (var train:Timetable.trains()) {
                var id=train.trainId();
                var row=Component.literal(train.trainName()+"  "+train.line().name()+"  ")
                    .append(Component.literal(id.toString()).withStyle(style->style.withColor(ChatFormatting.GRAY)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD,id.toString()))))
                    .append(link("show",ClickEvent.Action.RUN_COMMAND,"/crttime show "+id))
                    .append(link("assign",ClickEvent.Action.SUGGEST_COMMAND,"/crttime assign "+id+" "));
                c.getSource().sendSuccess(()->row,false);
            }
            return 1;
        }));
        root.then(Commands.literal("import").executes(c->{
            LegacyTimetable.importInto(c.getSource().getServer());
            return done(c,Timetable.lines().size());
        }));
        for (String type:List.of("line","category")) {
            root.then(Commands.literal(type).then(Commands.argument("name",StringArgumentType.string())
                .then(Commands.argument("rgb",StringArgumentType.word()).executes(c->{
                    String name=token(c,"name"), color=token(c,"rgb");
                    if (name.isBlank() || !color.matches("[a-fA-F0-9]{6}")) return fail(c,name+" / "+color);
                    int argb=0xff000000|Integer.parseInt(color,16);
                    UUID key;
                    if(type.equals("line")){
                        key=Timetable.lines().stream().filter(l->l.name().equals(name)).map(Line::id).findFirst().orElse(id(type,name));
                        Timetable.putLine(new Line(key,name,argb,List.of()));
                    } else {
                        key=Timetable.categories().stream().filter(l->l.name().equals(name)).map(Category::id).findFirst().orElse(id(type,name));
                        Timetable.putCategory(new Category(key,name,argb));
                    }
                    return done(c,key);
                }))));
        }
        root.then(Commands.literal("platform").then(Commands.argument("group",StringArgumentType.string())
            .then(Commands.argument("station",StringArgumentType.string()).then(Commands.argument("number",StringArgumentType.string())
            .executes(c->{
                String group=token(c,"group"),raw=token(c,"station"),platform=token(c,"number");
                if(group.isBlank() || raw.isBlank()) return fail(c,raw);
                var tag=Timetable.stationTags().stream().filter(t->t.name().equals(group)).findFirst()
                    .orElse(new Tag(id("group",group),group,Map.of(),false));
                var map=new LinkedHashMap<>(tag.platforms());
                map.put(raw,platform.equals("-")?"":platform);
                Timetable.putTag(new Tag(tag.id(),group,map,tag.hidden()));
                return done(c,group+" "+raw+" "+platform);
            })))));
        root.then(Commands.literal("assign").then(Commands.argument("train",UuidArgument.uuid())
            .then(Commands.argument("line",StringArgumentType.string()).then(Commands.argument("type",StringArgumentType.string())
            .then(Commands.argument("destination",StringArgumentType.string()).executes(c->{
                String ln=token(c,"line"),ct=token(c,"type"),dest=token(c,"destination");
                UUID line=Timetable.lines().stream().filter(l->l.name().equals(ln)).map(Line::id).findFirst().orElse(null);
                UUID category=Timetable.categories().stream().filter(l->l.name().equals(ct)).map(Category::id).findFirst().orElse(null);
                if (line==null && !ln.equals("-")) return fail(c,ln);
                if (category==null && !ct.equals("-")) return fail(c,ct);
                if(!Create.RAILWAYS.trains.containsKey(train(c))) return fail(c,train(c).toString());
                Timetable.assign(train(c),line,category,dest.equals("-")?"":dest);
                return done(c,train(c));
            }))))));
        root.then(Commands.literal("show").then(Commands.argument("train",UuidArgument.uuid()).executes(c->{
            var trip=Timetable.journey(train(c));
            if (trip.isEmpty()) return fail(c,train(c).toString());
            var id=train(c);
            var help=Component.translatable(KEY+"columns").withStyle(ChatFormatting.GRAY)
                .append(link("plan",ClickEvent.Action.SUGGEST_COMMAND,"/crttime plan "+id+" 0 0 "))
                .append(link("clear",ClickEvent.Action.SUGGEST_COMMAND,"/crttime clear "+id));
            c.getSource().sendSuccess(()->help,false);
            for (var stop:trip.get().stops()) {
                show(c,stop.entryIndex()+"  "+stop.station().name()+"  "+Timetable.clock(stop.scheduled().arrival())+
                    " → "+Timetable.clock(stop.scheduled().departure())+"  ETA "+Timetable.clock(stop.realtime().arrival())
                    +"  "+Math.round((stop.realtime().arrival()-Timetable.now())/20d)+"s");
            }
            return 1;
        })));
        root.then(Commands.literal("plan").then(Commands.argument("train",UuidArgument.uuid())
            .then(Commands.argument("startInSeconds",IntegerArgumentType.integer(0,86400))
            .then(Commands.argument("periodSeconds",IntegerArgumentType.integer(0,86400))
            .then(Commands.argument("entry:arrival:departure",StringArgumentType.greedyString()).executes(c->{
                try {
                    Timetable.setTimes(train(c),c.getSource().getLevel().getGameTime()+20L*IntegerArgumentType.getInteger(c,"startInSeconds"),
                        20*IntegerArgumentType.getInteger(c,"periodSeconds"),offsets(token(c,"entry:arrival:departure")));
                    return done(c,train(c));
                } catch(IllegalArgumentException error){return fail(c,error.getMessage());}
            }))))));
        root.then(Commands.literal("clear").then(Commands.argument("train",UuidArgument.uuid()).executes(c->{
            Timetable.clearTimes(train(c));return done(c,train(c));
        })));
        event.getDispatcher().register(root);
    }
    private static Component link(String key,ClickEvent.Action action,String value) {
        return Component.translatable(KEY+key).withStyle(style->style.withColor(ChatFormatting.AQUA)
            .withClickEvent(new ClickEvent(action,value)));
    }
    private static void show(CommandContext<CommandSourceStack> c,String message) {
        c.getSource().sendSuccess(()->Component.literal(message),false);
    }
}
