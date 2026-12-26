package net.createrealtrain.client;

import com.simibubi.create.content.trains.entity.CarriageContraptionEntity;
import net.createrealtrain.E235Roof;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Use the same E5 alignment as CarRenderer, without loading renderer classes on a server. */
public final class CarriageWeather {
    private CarriageWeather() {}

    public static E235Roof.Roof near(ClientLevel level, Vec3 eye, float partialTick) {
        return E235Roof.near(level,eye,11,partialTick,CarriageWeather::offset);
    }

    private static E235Roof.Offset offset(CarriageContraptionEntity car, float tick) {
        if (!E5Renderer.aligned(car)) return null;
        var alignment = E5Renderer.alignment(car,tick);
        return alignment == E5Renderer.Alignment.NONE ? E235Roof.Offset.NONE
            : new E235Roof.Offset(alignment.shift(),alignment.yaw());
    }
}
