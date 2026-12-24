package net.createrealtrain;

import com.simibubi.create.content.trains.entity.Carriage;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

/** The door leaves make contact before the interlock proves that they are locked. */
public final class CabDoors {
    public static final int CLOSED=0, LOCKING=1, OPEN=2;
    static final String MASK="E235OpenDoors";
    private CabDoors() {}

    public static int state(Carriage unit,long now) {
        var entity=unit.anyAvailableEntity();
        var data=unit.leadingBogey().bogeyData;
        boolean loaded=entity!=null && entity.getContraption()!=null;
        boolean known=loaded || data.contains(MASK);
        int mask=loaded ? E235Interaction.passengerMask(entity) : data.getInt(MASK);
        if ((mask&255)!=0) return OPEN;
        int result=CLOSED;
        for (int d=0;d<8;d++) {
            if (!data.contains("E235Door"+d)) continue;
            var cmd=E235DoorCycle.motion(unit,d);
            if (cmd.getBoolean("Open")) {
                if (!known) return OPEN;
                continue;
            }
            if (!cmd.contains("At")) continue;
            long age=now-cmd.getLong("At");
            if (age<0 || age>=E235DoorCycle.lockTicks(unit)) continue;
            boolean air=Seibu2071.number(unit)!=0;
            if (E235DoorCycle.value(d,false,cmd.getFloat("From"),age,air)>.0001f) return OPEN;
            result=LOCKING;
        }
        return result;
    }

    // A saved, unloaded carriage has no entity on which to issue the usual closing command.
    static void secureStored(CompoundTag data) {
        var server=ServerLifecycleHooks.getCurrentServer();
        for (int d=0;d<8;d++) {
            var cmd=data.getCompound("E235Door"+d);
            if (!cmd.getBoolean("Open")) continue;
            cmd.putBoolean("Open",false);
            cmd.putFloat("From",1);
            if (server!=null) cmd.putLong("At",server.overworld().getGameTime());
            else cmd.remove("At");
        }
    }
}
