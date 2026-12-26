package net.createtraincontrol.power;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Spatial index of bare overhead conductors, rebuilt only with wire geometry. */
final class ContactHazard {
    static final ResourceKey<DamageType> TYPE=ResourceKey.create(Registries.DAMAGE_TYPE,
        CreateTrainControl.location("overhead_contact"));

    record Shock(int id, Vec3 feet, float width, float height, int seed) implements CustomPacketPayload {
        static final Type<Shock> ID=new Type<>(CreateTrainControl.location("contact_shock"));
        static final StreamCodec<RegistryFriendlyByteBuf,Shock> CODEC=StreamCodec.of((b,s)->{
            b.writeVarInt(s.id);
            b.writeVec3(s.feet);
            b.writeFloat(s.width);
            b.writeFloat(s.height);
            b.writeInt(s.seed);
        },b->new Shock(b.readVarInt(),b.readVec3(),b.readFloat(),b.readFloat(),b.readInt()));
        @Override public Type<Shock> type() { return ID; }
    }

    static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("18").playToClient(Shock.ID,Shock.CODEC,(s,ctx)->ShockRenderer.play(s));
    }

    private record Segment(LineGrid.Contact first,LineGrid.Contact last,Vec3 a,Vec3 b) {}
    private final Long2ObjectOpenHashMap<List<Segment>> cells=new Long2ObjectOpenHashMap<>();
    private static int cell(double n) { return net.minecraft.util.Mth.floor(n) >> 2; }

    private void index(LineGrid.Contact a, LineGrid.Contact b, Vec3 start, Vec3 end) {
        var span=new Segment(a,b,start,end);
        int pieces=Math.max(1,(int)Math.ceil(start.distanceTo(end)/3));
        Vec3 from=start;
        for (int i=1;i<=pieces;i++) {
            Vec3 to=i==pieces ? end : start.lerp(end,(double)i/pieces);
            for (int x=cell(Math.min(from.x,to.x));x<=cell(Math.max(from.x,to.x));x++)
                for (int y=cell(Math.min(from.y,to.y));y<=cell(Math.max(from.y,to.y));y++)
                    for (int z=cell(Math.min(from.z,to.z));z<=cell(Math.max(from.z,to.z));z++) {
                        long key=BlockPos.asLong(x,y,z);
                        var list=cells.get(key);
                        if (list==null) cells.put(key,list=new ArrayList<>());
                        if (list.isEmpty() || list.getLast()!=span) list.add(span);
                    }
            from=to;
        }
    }

    void rebuild(LineGrid grid) {
        cells.clear();
        for (var a:grid.wires.values()) {
            if (a.broken) continue;
            var top=a.wire.add(0,a.lift*.01,0);
            if (a.dropper) index(a,a,a.wire,top);
            for (var next:a.links) {
                if (a.pos.compareTo(next)>=0) continue;
                var b=grid.wires.get(next);
                if (b==null || b.broken) continue;
                int count = AirOverlap.paired(a, b) ? 2 : 1;
                for (int i = 0; i < count; i++) {
                    Vec3 x = AirOverlap.point(a, b, i != 0);
                    Vec3 y = AirOverlap.point(b, a, i != 0);
                    index(a,b,x,y);
                    index(a,b,x.add(0,AirOverlap.lift(a,x)*.01,0),y.add(0,AirOverlap.lift(b,y)*.01,0));
                }
            }
        }
    }

    Vec3 contact(LineGrid grid, AABB bounds, long tick) {
        if (cells.isEmpty()) return null;
        double pad=.022;
        for (int x=cell(bounds.minX-pad);x<=cell(bounds.maxX+pad);x++)
            for (int y=cell(bounds.minY-pad);y<=cell(bounds.maxY+pad);y++)
                for (int z=cell(bounds.minZ-pad);z<=cell(bounds.maxZ+pad);z++) {
                    var list=cells.get(BlockPos.asLong(x,y,z));
                    if (list==null) continue;
                    var box=bounds.inflate(pad);
                    for (int i=0;i<list.size();i++) {
                        Segment line=list.get(i);
                        if (line.first.broken || line.last.broken) continue;
                        Vec3 hit=box.contains(line.a) ? line.a : box.clip(line.a,line.b).orElse(null);
                        if (hit==null) continue;
                        var node=hit.distanceToSqr(line.a)<=hit.distanceToSqr(line.b) ? line.first : line.last;
                        if (grid.voltage(node,tick)>0) return hit;
                    }
                }
        return null;
    }

    Vec3 swept(LineGrid grid,AABB box,double dx,double dy,double dz,long tick) {
        Vec3 end=contact(grid,box,tick);
        if (end!=null) return end;
        double distance=Math.max(Math.abs(dx),Math.max(Math.abs(dy),Math.abs(dz)));
        if (distance>12 || distance<.12) return null; // teleports are not travel along the line
        double step=Math.max(.1,Math.min(box.getXsize(),Math.min(box.getYsize(),box.getZsize()))*.5);
        int slices=(int)Math.ceil(distance/step);
        for (int i=1;i<slices;i++) {
            double t=-(double)i/slices;
            Vec3 hit=contact(grid,box.move(t*dx,t*dy,t*dz),tick);
            if (hit!=null) return hit;
        }
        return null;
    }

    static void tick(EntityTickEvent.Post event) {
        if (!(event.getEntity() instanceof LivingEntity entity) ||
            !(entity.level() instanceof ServerLevel level) || !entity.isAlive() ||
            entity instanceof ArmorStand || entity.isSpectator() ||
            entity instanceof Player player && player.isCreative()) return;
        var grid=RailPower.grid(level);
        if (grid.wires.isEmpty() || grid.feeds.isEmpty()) return;
        // The topology is rebuilt once in RailPower.tick. Avoid doing it once per entity
        // during a build or block update storm. Skip a pending removal immediately.
        if (grid.dirty()) return;
        Vec3 point=grid.hazard.swept(grid,entity.getBoundingBox(),
            entity.getX()-entity.xo,entity.getY()-entity.yo,entity.getZ()-entity.zo,level.getGameTime());
        if (point!=null) strike(level,entity,point);
    }

    static boolean strike(ServerLevel level,LivingEntity target,Vec3 point) {
        var type=level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(TYPE);
        var shock=new Shock(target.getId(),target.position(),target.getBbWidth(),target.getBbHeight(),level.random.nextInt());
        if (!target.hurt(new DamageSource(type),Math.max(120,4*(target.getMaxHealth()+target.getAbsorptionAmount()))))
            return false;
        if (target.isDeadOrDying()) for (var viewer:level.players()) {
            if (viewer.position().distanceToSqr(point)<80*80) PacketDistributor.sendToPlayer(viewer,shock);
        }
        ContactArc.emit(level,point,Vec3.ZERO,3,.92f);
        return true;
    }
}
