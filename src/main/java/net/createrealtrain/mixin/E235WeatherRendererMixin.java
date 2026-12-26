package net.createrealtrain.mixin;

import net.createrealtrain.E235Roof;
import net.createrealtrain.client.CarriageWeather;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
abstract class E235WeatherRendererMixin {
    @Shadow private ClientLevel level;
    @Shadow @Final private float[] rainSizeX;
    @Shadow @Final private float[] rainSizeZ;
    @Unique private E235Roof.Roof createrealtrain$roof;
    @Unique private Vec3 createrealtrain$observer;

    @Inject(method="renderSnowAndRain",at=@At("HEAD"))
    private void createrealtrain$collectRoofs(LightTexture light,float partial,double x,double y,double z,CallbackInfo ci) {
        createrealtrain$observer = new Vec3(x,y,z);
        createrealtrain$roof = level == null || level.getRainLevel(partial) <= 0 ? null
            : CarriageWeather.near(level,createrealtrain$observer,partial);
    }

    @Redirect(method="renderSnowAndRain",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/Level;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int createrealtrain$cutWeatherColumns(Level world,Heightmap.Types type,int x,int z) {
        int ground = world.getHeight(type,x,z);
        var roof = createrealtrain$roof;
        if (roof == null || roof.isEmpty()) return ground;
        var eye = createrealtrain$observer;
        int i = (z-Mth.floor(eye.z)+16)*32+x-Mth.floor(eye.x)+16;
        // The entire visible strip can intersect a roof corner even when its centre and both edges miss.
        double y = roof.heightAlong(x+.5,z+.5,rainSizeX[i]*.5,rainSizeZ[i]*.5);
        return y > ground ? Mth.ceil(y) : ground;
    }

    @Inject(method="tickRain",at=@At("HEAD"))
    private void createrealtrain$collectSplashRoofs(Camera camera,CallbackInfo ci) {
        createrealtrain$observer = camera.getPosition();
        createrealtrain$roof = level == null || level.getRainLevel(1) <= 0 ? null
            : CarriageWeather.near(level,createrealtrain$observer,1);
    }

    @Redirect(method="tickRain",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/multiplayer/ClientLevel;addParticle(Lnet/minecraft/core/particles/ParticleOptions;DDDDDD)V"))
    private void createrealtrain$skipShelteredSplashes(ClientLevel world,ParticleOptions type,
            double x,double y,double z,double vx,double vy,double vz) {
        var roof = createrealtrain$roof;
        // The vanilla splash falls back to terrain and would descend through a moving roof.
        if (roof == null || roof.heightAt(x,z) <= y) world.addParticle(type,x,y,z,vx,vy,vz);
    }

    @Redirect(method="tickRain",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/multiplayer/ClientLevel;playLocalSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V"))
    private void createrealtrain$muffleRainUnderRoof(ClientLevel world,BlockPos pos,SoundEvent sound,SoundSource source,
            float volume,float pitch,boolean delayed) {
        var roof = createrealtrain$roof;
        var eye = createrealtrain$observer;
        double top = roof == null ? Double.NEGATIVE_INFINITY : roof.heightAt(eye.x,eye.z);
        if (top > eye.y) world.playLocalSound(BlockPos.containing(eye.x,top,eye.z),SoundEvents.WEATHER_RAIN_ABOVE,
            source,.10f,.50f,delayed);
        else world.playLocalSound(pos,sound,source,volume,pitch,delayed);
    }
}
