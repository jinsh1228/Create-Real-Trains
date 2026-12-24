package net.createrealtrain;

import com.simibubi.create.content.trains.entity.Train;
import java.util.Map;
import java.util.WeakHashMap;
import net.createtraincontrol.train.TrainMascon;
import net.createtraincontrol.train.TrainTraction;

/** One display override and one bilingual announcement per braking event, across the whole consist. */
public final class E235Emergency {
    private static final Map<Train,E235Emergency> EVENTS=new WeakHashMap<>();
    private static final int MINIMUM=180;
    private double previous;
    private boolean active;
    private int remaining;

    public static boolean shown(Train train) {
        var event=EVENTS.get(train);
        return event!=null && event.remaining>0;
    }

    static void tick(Train train) {
        var event=EVENTS.computeIfAbsent(train,t -> new E235Emergency());
        var state=TrainTraction.state(train);
        boolean manual=TrainMascon.emergency(train);
        boolean protection=state!=null && state.protection.braking();
        if (event.advance(Math.abs(train.speed),manual,protection,train.derailed)
                && E235Auxiliary.supply(train)!=E235Auxiliary.Supply.DARK) announce(train);
    }

    boolean advance(double speed,boolean emergency,boolean protection,boolean derailed) {
        double drop=previous-speed;
        boolean moving=Math.max(previous,speed)>.006;
        // A normal ATS pattern reduction and a gentle station stop are not emergencies.
        boolean abrupt=drop>.09 || protection && drop>4.2/(72*20);
        boolean braking=moving && (emergency || derailed || abrupt);
        boolean start=braking && !active && remaining==0;
        if (start) remaining=MINIMUM;
        else if (remaining>0 && (!braking || remaining>1)) remaining--;
        previous=speed;
        active=braking;
        return start;
    }

    static void announce(Train train) {
        E235Sounds.playInside(train,E235Sounds.E235_EMERGENCY,.88f);
    }
}
