package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import java.util.List;
import net.createrealtrain.E235Auxiliary;
import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.PassengerInfo.Stop;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;

/** -PvehicleQa -PvisionQa runClient. A real car in an isolated flat world, with a simulated left-side arrival. */
final class TrainVisionQa {
    static final boolean ENABLED=Boolean.getBoolean("createrealtrain.visionQa");
    private static final Name NISHI=new Name("西日暮里","Nishi-Nippori");
    private static final Name TABATA=new Name("田端","Tabata");
    private static final Name DEST=new Name("池袋・新宿方面","Ikebukuro & Shinjuku");
    private static final List<Stop> STOPS=List.of(new Stop(NISHI,1,"JY08"),new Stop(TABATA,3,"JY09"),
        new Stop(new Name("駒込","Komagome"),5,"JY10"),new Stop(new Name("巣鴨","Sugamo"),7,"JY11"),
        new Stop(new Name("大塚","Otsuka"),9,"JY12"),new Stop(new Name("池袋","Ikebukuro"),12,"JY13"));
    private static final List<Name> CONNECTIONS=List.of(new Name("京浜東北線","Keihin-Tohoku Line"),
        new Name("千代田線","Chiyoda Line"),new Name("日暮里・舎人ライナー","Nippori-Toneri Liner"));
    private static long start=-1;

    static PassengerInfo info(boolean arriving,long since) {
        return new PassengerInfo(new Name("山手線","Yamanote Line"),0x82bb22,"",0,14*60+16,false,
            arriving,since,false,true,ServiceInformation.OFF,"left","にしにっぽり",STOPS,CONNECTIONS,
            CONNECTIONS.stream().map(n->new StationTransfers.Entry(n,"",-1)).toList(),PassengerInfo.EMPTY,2,
            E235Auxiliary.Supply.NORMAL,0);
    }

    static DestinationNames.Route route(boolean stopped) {
        return new DestinationNames.Route(stopped?NISHI:new Name("",""),stopped?TABATA:NISHI,DEST);
    }

    static OnboardSystems.State arrival(OnboardSystems.State s,long tick) {
        if (start<0) start=tick;
        return new OnboardSystems.State(s.vehicle(),5,route(false),s.collectorHeight(),s.posters(),
            s.flowerMonth(),s.flowerSince(),s.cabLights(),info(true,start),s.cab(),s.snow());
    }

    static boolean visit(Minecraft mc,CarriageContraptionEntity car,int tick) {
        switch (tick) {
            case 1 -> {
                mc.options.fov().set(53);
                VehicleQa.camera(mc,car,new Vec3(-4.96,4.10,-10.66),new Vec3(-2.5,4.10,-10.66));
            }
            case 28 -> {
                mc.options.fov().set(36);
                VehicleQa.camera(mc,car,new Vec3(-4.64,4.106,-10.66),new Vec3(-2.50,4.106,-10.66));
            }
            case 42 -> {
                VehicleQa.shoot(mc,"door-left");
                mc.options.fov().set(47);
                VehicleQa.camera(mc,car,new Vec3(4.96,4.10,-10.66),new Vec3(2.5,4.10,-10.66));
            }
            case 75 -> {
                VehicleQa.shoot(mc,"door-right");
                mc.options.fov().set(32);
                start=mc.level.getGameTime();
                VehicleQa.camera(mc,car,new Vec3(-1.25,5.34,-10.842),new Vec3(-2.24,5.60,-10.842));
            }
            case 104 -> VehicleQa.shoot(mc,"lcd-here");
            case 121 -> VehicleQa.shoot(mc,"lcd-parting");
            case 146 -> {
                VehicleQa.shoot(mc,"lcd-english");
                VehicleQa.camera(mc,car,new Vec3(1.25,5.34,-10.478),new Vec3(2.24,5.60,-10.478));
            }
            case 180 -> VehicleQa.shoot(mc,"lcd-opposite");
            case 206 -> {
                VehicleQa.shoot(mc,"lcd-opposite-ja");
                start=mc.level.getGameTime()-240;
            }
            case 230 -> VehicleQa.shoot(mc,"lcd-transfer");
            case 244 -> {
                mc.options.fov().set(62);
                VehicleQa.camera(mc,car,new Vec3(-4.73,4.10,-10.66),new Vec3(-2.5,4.10,-10.66));
            }
            case 270 -> VehicleQa.setDoor(mc,car.getId(),0,true);
            case 289 -> VehicleQa.shoot(mc,"door-partly-open");
            case 330 -> VehicleQa.shoot(mc,"door-open");
        }
        return tick>=354;
    }
}
