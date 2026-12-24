package net.createrealtrain;

import com.george_vi.electroenergetics.config.CEEConfigs;
import com.george_vi.electroenergetics.mixin_interfaces.ICEETrainExtension;
import com.simibubi.create.Create;
import com.simibubi.create.content.trains.entity.Train;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import java.util.List;

/** Consist settings belong to the original cab. Both driving ends see the same state. */
public final class E235Variant {
    private static final String KIT="E235Series1000", PAINT="E235Exterior", CHARGE="E235EpsCharge", ACTIVE="E235EpsActive";
    public static final int RAPID=1<<24, RGB=0xffffff, YAMANOTE=0x80c241, YOKOSUKA=0x1956ac;
    public static final int EPS_KMH=20; // game balance, not a specification of the prototype

    private E235Variant() {}

    public static class Kit extends Item {
        public Kit() { super(new Properties().stacksTo(1)); }
        @Override public void appendHoverText(ItemStack stack,TooltipContext context,List<Component> lines,TooltipFlag flag) {
            lines.add(message("kit_help")); lines.add(message("paint_help"));
        }
    }
    private static Component message(String key,Object... args) {
        return Component.translatable("message.create_real_trains."+key,args);
    }
    private static CompoundTag cab(Train train) { return train.carriages.getFirst().leadingBogey().bogeyData; }

    public static boolean rapid(Train train) { return E235Formation.isE235(train) && cab(train).getBoolean(KIT); }
    public static int finish(Train train) {
        return E235Formation.isE235(train) ? (cab(train).getInt(PAINT)&RGB) | (rapid(train)?RAPID:0) : 0;
    }
    public static int lineColor(int finish) {
        int paint=finish&RGB;
        return paint!=0 ? paint : (finish&RAPID)!=0 ? YOKOSUKA : YAMANOTE;
    }
    static void restore(ItemStack item,CompoundTag cab) {
        var saved=item.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        if (saved.getBoolean(KIT)) cab.putBoolean(KIT,true);
        if (saved.contains(PAINT)) cab.putInt(PAINT,saved.getInt(PAINT)&RGB);
        if (saved.contains(CHARGE)) cab.putDouble(CHARGE,clamp(saved.getDouble(CHARGE)));
    }
    static void pack(Train train,ItemStack item) {
        if (!E235Formation.isE235(train)) return;
        var cab=cab(train);
        if (!cab.contains(CHARGE) && !cab.contains(PAINT) && !rapid(train)) return;
        CustomData.update(DataComponents.CUSTOM_DATA,item,s->{
            if (rapid(train)) s.putBoolean(KIT,true);
            if (cab.contains(PAINT)) s.putInt(PAINT,cab.getInt(PAINT));
            if (cab.contains(CHARGE)) s.putDouble(CHARGE,charge(train));
        });
    }
    static boolean tool(ItemStack held) {
        return held.is(E235Stock.KIT.get()) || held.getItem() instanceof DyeItem || held.is(Items.WET_SPONGE);
    }
    static void apply(Train train,Player player,ItemStack held) {
        if (!E235Formation.isE235(train) || !tool(held)) return;
        if (!player.mayBuild() || !player.isCreative() && !player.hasPermissions(2) && !player.getUUID().equals(train.owner)) {
            player.displayClientMessage(message("speed_owner"),true); return;
        }
        if (train.derailed || Math.abs(train.speed)>.001) {
            player.displayClientMessage(message("variant_stop"),true); return;
        }
        var tag=cab(train);
        String result;
        if (held.getItem() instanceof DyeItem dye) {
            int rgb=dye.getDyeColor().getTextureDiffuseColor()&RGB;
            if (tag.getInt(PAINT)==rgb) return;
            tag.putInt(PAINT,rgb);
            if (!player.isCreative()) held.shrink(1);
            result="painted";
        } else if (held.is(Items.WET_SPONGE)) {
            tag.remove(PAINT);
            result="paint_reset";
        } else if (player.isShiftKeyDown()) {
            if (rapid(train)) stop(train);
            tag.remove(KIT);
            result="stock_0";
        } else if (!rapid(train)) {
            tag.putBoolean(KIT,true);
            if (!tag.contains(CHARGE)) tag.putDouble(CHARGE,1);
            result="stock_1000";
        } else if (tag.getBoolean(ACTIVE)) {
            stop(train);
            result="eps_off";
        } else if (E235Power.energized(train)) {
            result="eps_live";
        } else if (train.carriages.stream().noneMatch(E235Formation::isE235Motor)) {
            result="eps_motor";
        } else if (charge(train)<=.001) {
            result="eps_empty";
        } else {
            var power=((ICEETrainExtension)train).getElectricTrainData();
            power.accumulators=1;
            power.accumulatorCharge=charge(train);
            tag.putBoolean(ACTIVE,true);
            result="eps_on";
        }
        Create.RAILWAYS.markTracksDirty();
        player.displayClientMessage(message(result,percent(train),EPS_KMH),true);
    }

    private static double clamp(double q) { return Double.isFinite(q)?Math.clamp(q,0,1):0; }
    private static double charge(Train train) {
        if (cab(train).getBoolean(ACTIVE)) return clamp(((ICEETrainExtension)train).getElectricTrainData().accumulatorCharge);
        return clamp(cab(train).getDouble(CHARGE));
    }
    static int percent(Train train) { return (int)Math.ceil(100*charge(train)); }
    public static boolean running(Train train) {
        return rapid(train) && cab(train).getBoolean(ACTIVE) && !train.derailed && charge(train)>.001;
    }
    static void stop(Train train) {
        if (rapid(train) && cab(train).getBoolean(ACTIVE)) {
            cab(train).putDouble(CHARGE,charge(train));
            cab(train).remove(ACTIVE);
            var data=((ICEETrainExtension)train).getElectricTrainData();
            data.accumulators=0; data.accumulatorCharge=0;
            Create.RAILWAYS.markTracksDirty();
        }
    }
    // Only expose the battery to the native CEE/CTCS traction circuit during rescue.
    // Normal running cannot spend the reserve on battery assist.
    static void tick(Train train,boolean live) {
        if (!rapid(train)) return;
        var tag=cab(train);
        if (tag.getBoolean(ACTIVE)) {
            if (live || !running(train)) stop(train);
            else tag.putDouble(CHARGE,charge(train));
        } else if (live && charge(train)<1) {
            double step=1d/Math.max(1,CEEConfigs.server().trainValues.ticksPerAccumulatorChargeOnTrain.get());
            int old=percent(train);
            tag.putDouble(CHARGE,clamp(charge(train)+step));
            if (old!=percent(train) || charge(train)==1) Create.RAILWAYS.markTracksDirty();
        }
    }
    public static double cap(Train train,double proposed,double previous) {
        double limit=(running(train)?EPS_KMH:120)/72d;
        double coast=Math.signum(proposed)==Math.signum(previous)?Math.abs(previous):0;
        return Math.copySign(Math.min(Math.abs(proposed),Math.max(limit,coast)),proposed);
    }
}
