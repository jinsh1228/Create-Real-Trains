package net.createrealtrain.integration;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.createrealtrain.integration.DestinationNames.Name;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/** World-wide display overrides. Never change the scheduled connections used for audio or delay detection. */
public final class StationTransfers extends SavedData {
    static final int LIMIT=12;
    record Entry(Name name,String mark,int color) {
        static Entry parse(String raw) {
            var fields=raw.split("\\|",-1);
            if (fields.length>4) throw new IllegalArgumentException();
            var name=field(fields,0);
            var en=field(fields,1);
            var mark=field(fields,2).toUpperCase(Locale.ROOT);
            if (name.isEmpty() || !mark.matches("[A-Z0-9]{0,3}")) throw new IllegalArgumentException();
            return new Entry(new Name(name,en),mark,rgb(field(fields,3)));
        }
        void write(FriendlyByteBuf b) { name.write(b); b.writeUtf(mark,3); b.writeInt(color); }
        static Entry read(FriendlyByteBuf b) { return new Entry(Name.read(b),b.readUtf(3),b.readInt()); }
        String spec() {
            return name.ja()+"|"+name.en()+"|"+mark+"|"+(color<0?"":String.format(Locale.ROOT,"#%06X",color));
        }
    }

    static String field(String[] fields,int i) {
        String s=i<fields.length ? fields[i].strip() : "";
        if (s.length()>60 || s.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException();
        return s;
    }

    static int rgb(String raw) {
        if (raw.isEmpty()) return -1;
        if (!raw.matches("#[0-9A-Fa-f]{6}")) throw new IllegalArgumentException();
        return Integer.parseInt(raw.substring(1),16);
    }

    record Rule(boolean append,List<Entry> entries) {
        Rule { entries=List.copyOf(entries); }
        List<Entry> resolve(List<Entry> automatic,Name own) {
            var lines=new LinkedHashMap<String,Entry>();
            if (append) for (Entry e:automatic) lines.putIfAbsent(e.name.ja(),e);
            for (Entry e:entries) lines.put(e.name.ja(),e);
            lines.remove(own.ja());
            // Preserve a manually added line even when automatic detection filled the board.
            while (lines.size()>LIMIT) {
                var first=lines.keySet().stream().filter(key->entries.stream()
                    .noneMatch(e->e.name.ja().equals(key))).findFirst().orElseThrow();
                lines.remove(first);
            }
            return List.copyOf(lines.values());
        }
    }

    static final Rule AUTO=new Rule(true,List.of());
    private final Map<String,Rule> stations=new HashMap<>();

    static StationTransfers get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
            new Factory<>(StationTransfers::new,StationTransfers::load),"createrealtrain_lcd_transfers");
    }

    Rule rule(String key,String displayName) {
        return stations.getOrDefault(key,stations.getOrDefault(displayName,AUTO));
    }

    Rule change(String station,String action,String value) {
        if (station.isBlank() || station.length()>160) throw new IllegalArgumentException();
        var rule=stations.getOrDefault(station,AUTO);
        if (action.equals("list")) return rule;
        var lines=new ArrayList<>(rule.entries());
        switch (action) {
            case "auto" -> rule=AUTO;
            case "hide" -> rule=new Rule(false,List.of());
            case "set","add" -> {
                var entry=Entry.parse(value);
                if (action.equals("set")) lines.clear();
                lines.removeIf(e->e.name.ja().equals(entry.name.ja()));
                if (lines.size()>=LIMIT) throw new IllegalArgumentException();
                lines.add(entry);
                rule=new Rule(action.equals("add") && rule.append,lines);
            }
            case "remove" -> {
                if (!lines.removeIf(e->e.name.ja().equals(value.strip()))) throw new IllegalArgumentException();
                rule=new Rule(rule.append,lines);
            }
            default -> throw new IllegalArgumentException();
        }
        if (rule.equals(AUTO)) stations.remove(station);
        else stations.put(station,rule);
        setDirty();
        return rule;
    }

    public static LiteralArgumentBuilder<CommandSourceStack> commands() {
        var station=Commands.argument("station",StringArgumentType.string());
        for (String action:List.of("add","set","remove","hide","auto","list")) {
            var node=Commands.literal(action);
            if (!action.equals("list")) node.requires(s->s.hasPermission(2) || s.getPlayer()!=null && s.getPlayer().isCreative());
            com.mojang.brigadier.Command<CommandSourceStack> edit=ctx-> {
                var src=ctx.getSource();
                String key=StringArgumentType.getString(ctx,"station").strip();
                try {
                    String value=switch (action) {
                        case "set","add","remove" -> StringArgumentType.getString(ctx,"line");
                        default -> "";
                    };
                    var rule=get(src.getServer()).change(key,action,value);
                    String result=String.join(" / ",rule.entries.stream().map(Entry::spec).toList());
                    src.sendSuccess(()->Component.translatable("message.create_real_trains.lcd_transfers",key,
                        Component.translatable("message.create_real_trains.lcd_"+(rule.append?"auto":"manual")),result),false);
                    return 1;
                } catch (IllegalArgumentException e) {
                    src.sendFailure(Component.translatable("message.create_real_trains.lcd_transfer_error"));
                    return 0;
                }
            };
            if (action.equals("set") || action.equals("add") || action.equals("remove"))
                node.then(Commands.argument("line",StringArgumentType.greedyString()).executes(edit));
            else node.executes(edit);
            station.then(node);
        }
        return Commands.literal("transfer").then(station);
    }

    static StationTransfers load(CompoundTag root,HolderLookup.Provider access) {
        var data=new StationTransfers();
        for (var row:root.getList("Stations",Tag.TAG_COMPOUND)) {
            var tag=(CompoundTag)row;
            String station=tag.getString("Station");
            if (station.isBlank()) continue;
            try {
                var lines=new ArrayList<Entry>();
                for (var raw:tag.getList("Lines",Tag.TAG_STRING)) {
                    if (lines.size()==LIMIT) break;
                    lines.add(Entry.parse(raw.getAsString()));
                }
                data.stations.put(station,new Rule(tag.getBoolean("Append"),lines));
            } catch (IllegalArgumentException e) {
                com.mojang.logging.LogUtils.getLogger().warn("Invalid LCD transfer settings at {}",station);
            }
        }
        return data;
    }

    @Override public CompoundTag save(CompoundTag root,HolderLookup.Provider access) {
        var rows=new ListTag();
        stations.forEach((station,rule)->{
            var tag=new CompoundTag();
            tag.putString("Station",station);
            tag.putBoolean("Append",rule.append);
            var lines=new ListTag();
            for (var e:rule.entries) lines.add(net.minecraft.nbt.StringTag.valueOf(e.spec()));
            tag.put("Lines",lines);
            rows.add(tag);
        });
        root.put("Stations",rows);
        return root;
    }
}
