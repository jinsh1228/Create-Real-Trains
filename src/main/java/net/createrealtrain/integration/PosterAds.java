package net.createrealtrain.integration;

import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PosterAds {
    static final int SLOTS = 6;
    static final int TEXT_LIMIT = 80;
    record Card(String text, int map) {}

    private PosterAds() {}

    public static void copyToItem(CompoundTag saved, ItemStack stack) {
        for (int i=0;i<SLOTS;i++) {
            String key = "E235Poster"+i;
            var card = saved.get(key);
            if (card != null) CustomData.update(DataComponents.CUSTOM_DATA,stack,data -> data.put(key, card.copy()));
        }
    }

    public static void copyToBogey(ItemStack stack, CompoundTag saved) {
        var data = stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        for (int i=0;i<SLOTS;i++) {
            String key = "E235Poster"+i;
            if (data.contains(key,3) || data.contains(key,8) && data.getString(key).length() <= TEXT_LIMIT)
                saved.put(key,data.get(key).copy());
        }
    }

    public static void apply(Player player, CarriageContraptionEntity car, int slot, ItemStack stack) {
        if (slot < 0 || slot >= SLOTS || car.getCarriage() == null || !(car.level() instanceof ServerLevel level)) return;
        var member = car.getCarriage();
        if (!player.mayBuild() || (!player.isCreative() && !player.getUUID().equals(member.train.owner))) return;
        var saved = member.leadingBogey().bogeyData;
        var key = "E235Poster" + slot;
        var map = stack.get(DataComponents.MAP_ID);
        var name = stack.get(DataComponents.CUSTOM_NAME);
        if (stack.isEmpty()) {
            saved.remove(key);
        } else if (map != null && level.getMapData(map) != null) {
            saved.putInt(key,map.id());
        } else if (name != null) {
            var text = name.getString().strip();
            int end = Math.min(text.length(),TEXT_LIMIT);
            if (end > 0 && Character.isHighSurrogate(text.charAt(end-1))) end--;
            saved.putString(key,text.substring(0,end));
        } else {
            player.displayClientMessage(Component.translatable("message.create_real_trains.poster_template"), true);
            return;
        }
        Create.RAILWAYS.markTracksDirty();
        player.displayClientMessage(Component.translatable("message.create_real_trains.poster_updated"),true);
    }

    static List<Card> read(CarriageContraptionEntity car) {
        var data = car.getCarriage().leadingBogey().bogeyData;
        var cards = new ArrayList<Card>(SLOTS);
        for (int slot=0;slot<SLOTS;slot++) {
            var key = "E235Poster"+slot;
            String text = data.getString(key);
            if (text.length() > TEXT_LIMIT) text = "";
            cards.add(new Card(text,data.contains(key,3) ? data.getInt(key) : -1));
        }
        return cards;
    }

    static void share(ServerLevel level, CarriageContraptionEntity car, List<Card> cards, Map<UUID,Set<Integer>> knownMaps) {
        var maps = new HashSet<Integer>();
        for (var card : cards) if (card.map >= 0) maps.add(card.map);
        if (maps.isEmpty()) {
            knownMaps.clear();
            return;
        }
        knownMaps.entrySet().removeIf(entry -> level.getPlayerByUUID(entry.getKey()) == null);
        for (var player : level.players()) {
            if (car.distanceToSqr(player) > 80*80) continue;
            var seen = knownMaps.computeIfAbsent(player.getUUID(),unused -> new HashSet<>());
            seen.retainAll(maps);
            for (int map : maps) {
                if (seen.contains(map)) continue;
                var id = new MapId(map);
                var data = level.getMapData(id);
                if (data == null) continue;
                var patch = new MapItemSavedData.MapPatch(0,0,128,128,data.colors.clone());
                player.connection.send(new ClientboundMapItemDataPacket(id,data.scale,data.locked,List.of(),patch));
                seen.add(map);
            }
        }
    }
}
