package net.createrealtrain.client;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;

@EventBusSubscriber(modid = "create_real_trains", value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class E235Glazing {
    public static final RenderType LAYER = RenderType.entityTranslucent(
            ResourceLocation.fromNamespaceAndPath("create_real_trains", "textures/car/glazing.png"));
    public static final float WHITE_U = 212.5f / 256, WHITE_V = 2.5f / 128;

    @SubscribeEvent
    public static void register(RegisterRenderBuffersEvent event) {
        // Keep car and platform glass in one distance-sorted batch until their opaque interiors are drawn.
        event.registerRenderBuffer(LAYER);
    }

    private E235Glazing() {}
}
