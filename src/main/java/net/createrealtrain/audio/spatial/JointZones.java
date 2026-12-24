package net.createrealtrain.audio.spatial;

import java.util.*;
import net.createrealtrain.E235Sounds;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import org.lwjgl.glfw.GLFW;

/** Substitute one impact per CTCS wheel event. No second odometer and no timer. */
public final class JointZones {
    static final JointZones INSTANCE = new JointZones();
    private static final String[] MODES={"balanced","smooth","shibuya","shinjuku","tokyo","native"};
    private final CabKey select=new CabKey("rail",GLFW.GLFW_KEY_KP_3),mark=new CabKey("mark",GLFW.GLFW_KEY_KP_4),
            undo=new CabKey("undo",GLFW.GLFW_KEY_KP_5);
    private record Zone(AABB bounds,int type){}
    private final List<Zone> zones=new ArrayList<>();
    private int override;
    private Vec3 corner;
    private int marked;
    private boolean enabled=true;
    void register(RegisterKeyMappingsEvent e){e.register(select);e.register(mark);e.register(undo);}
    void reset(){zones.clear();corner=null;override=0;}
    private static Component title(int type){return Component.translatable("createrealtrain.audio.rail."+MODES[type]);}
    private static void message(Minecraft mc,String text,Object...args){
        mc.player.displayClientMessage(Component.translatable("createrealtrain.audio."+text,args),true);
    }
    void tick(Minecraft mc,boolean on){
        enabled=on;
        while(select.clicked()){
            override=(override+1)%MODES.length;
            message(mc,"mode",title(override));
        }
        while(mark.clicked()){
            Vec3 place=mc.player.position();
            if(corner==null) {
                corner=place;marked=override;
                message(mc,"first",title(marked));
            } else {
                zones.add(new Zone(new AABB(corner,place).inflate(3.4,3.2,3.4),marked));
                message(mc,"marked",title(marked),zones.size());
                corner=null;override=0;
            }
        }
        while(undo.clicked()){
            if(corner!=null)corner=null;
            else if(!zones.isEmpty())zones.removeLast();
            override=0;message(mc,"remaining",zones.size());
        }
    }
    private int at(Vec3 pos){
        if(override!=0)return override;
        for(int i=zones.size()-1;i>=0;i--)if(zones.get(i).bounds.contains(pos))return zones.get(i).type;
        return 0;
    }
    public static boolean useStockTiming(Vec3 at) {
        return !INSTANCE.enabled || INSTANCE.at(at)==5;
    }

    /** Keep the near double beat distinct from other cars at the same 25-block CTCS joint. */
    public static float gain(Vec3 at, SoundEvent sample, SoundEvent original, boolean inside, float gain) {
        if (sample == original) return gain;
        var listener = Minecraft.getInstance().cameraEntity;
        if (listener == null) return 0;
        double d = listener.getEyePosition().distanceTo(at);
        double trim = sample == E235Sounds.clip("joint_balanced") ? .68 : .48;
        return (float)(gain * trim * (inside ? .9 : 1) * Propagation.ramp(d,inside ? 25 : 32,inside ? 10 : 8));
    }

    public static SoundEvent sample(Vec3 pos, SoundEvent original) {
        if (!INSTANCE.enabled) return original;
        int type = INSTANCE.at(pos);
        if (type == 0) return E235Sounds.clip("joint_balanced");
        if (type == 5) return original;
        if (type == 1) return null;
        return E235Sounds.clip("joint_" + MODES[type] + "_" + java.util.concurrent.ThreadLocalRandom.current().nextInt(1,4));
    }
}
