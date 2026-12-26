package net.createtraincontrol.power;

import net.createtraincontrol.CreateTrainControl;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder(CreateTrainControl.MOD_ID)
@PrefixGameTestTemplate(false)
public class HighCapacityWireGameTests {
    private static BlockPos pos(int i) { return new BlockPos(0,0,i); }

    private static LineGrid line() {
        LineGrid g = new LineGrid();
        LineGrid.Contact prev = null;
        for (int i = 0; i <= 100; i++) {
            var n = g.put(pos(i), Vec3.atBottomCenterOf(pos(i)), 6, i>=48 && i<=52, i%24==0);
            g.join(prev,n);
            prev=n;
        }
        g.publish(pos(0).east(3),1500,false,4000);
        g.rebuild();
        return g;
    }

    @GameTest(template="test_empty")
    public static void arcingRequiresLoadAndContactLoss(GameTestHelper h) {
        for (var weather:ContactArc.Weather.values()) {
            h.assertTrue(ContactArc.chance(0,900,weather,true)==0 && ContactArc.chance(1,0,weather,true)==0,
                "Weather alone never causes an arc");
        }
        double dry=ContactArc.chance(1,400,ContactArc.Weather.DRY,false);
        double rain=ContactArc.chance(1,400,ContactArc.Weather.RAIN,false);
        double snow=ContactArc.chance(1,400,ContactArc.Weather.SNOW,false);
        double frost=ContactArc.chance(1,400,ContactArc.Weather.FROST,false);
        h.assertTrue(ContactArc.soundKind(ContactArc.Weather.SNOW,true,.8f)==5 &&
            ContactArc.soundKind(ContactArc.Weather.FROST,false,.5f)==5 &&
            ContactArc.soundKind(ContactArc.Weather.DRY,true,.8f)==4 &&
            ContactArc.soundKind(ContactArc.Weather.RAIN,false,.8f)==1 &&
            ContactArc.soundKind(ContactArc.Weather.DRY,false,.25f)==0,"Arc effects use separate envelopes");
        h.assertTrue(dry<rain && rain<snow && snow<frost && frost<ContactArc.chance(1,400,ContactArc.Weather.DRY,true),
            "Low adhesion and a change of contact must influence the risk separately");
        h.assertTrue(ContactArc.chance(1,1200,ContactArc.Weather.SNOW,false)>snow,"Current matters");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void liveContactRequiresBareWireAndPower(GameTestHelper h) {
        var g=line();
        var n=g.wires.get(pos(20));
        var p=n.wire.lerp(g.wires.get(pos(21)).wire,.4);
        var body=net.minecraft.world.phys.AABB.ofSize(p,.35,.6,.35);
        h.assertTrue(g.hazard.contact(g,body,0)!=null,"Live lower contact span");
        h.assertTrue(g.hazard.contact(g,body.move(0, n.lift*.01, 0),0)!=null,"Live messenger span");
        h.assertTrue(g.hazard.contact(g,body.move(0,-2,0),0)==null,"Being below a live span is harmless");
        h.assertTrue(g.hazard.contact(g,body.move(1,0,0),0)==null,"No shock beside a live span");
        h.assertTrue(g.hazard.swept(g,body.move(1,0,0),2,0,0,0)!=null,"Fast crossing intersects the conductor");
        h.assertTrue(g.hazard.swept(g,body.move(1,0,0),30,0,0,0)==null,"Teleporting avoids the span");
        n.tripped=100;
        h.assertTrue(g.hazard.contact(g,body,30)==null,"Tripped section must be safe");
        h.assertTrue(g.hazard.contact(g,body,101)!=null,"Re-energizing restores live contact");
        g.feeds.values().iterator().next().capacity=0;
        h.assertTrue(g.hazard.contact(g,body,101)==null,"Loss of supply removes hazard");
        g.feeds.values().iterator().next().capacity=4000;
        n.broken=true;
        g.invalidate();
        g.rebuild();
        h.assertTrue(g.hazard.contact(g,body,105)==null,"Removed wire must not leave a hitbox");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void directContactTriggersShock(GameTestHelper h) {
        var subject=h.spawn(net.minecraft.world.entity.EntityType.PIG,BlockPos.ZERO.above());
        h.assertTrue(ContactHazard.strike(h.getLevel(),subject,subject.position()),"Shock damage must be applied");
        h.assertTrue(!subject.isAlive(),"An unprotected entity dies on contact");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void staggerAndSag(GameTestHelper h) {
        var g=line();
        var left=g.wires.get(pos(0));
        var right=g.wires.get(pos(24));
        var mid=g.wires.get(pos(12));
        h.assertTrue(Math.abs(Math.abs(left.wire.x-right.wire.x)-.4)<1e-6, "Alternating supports");
        h.assertTrue(Math.abs(mid.wire.x-.5)<1e-6 && mid.wire.y==left.wire.y, "Level contact wire");
        h.assertTrue(mid.lift==73 && left.lift==119 && mid.dropper, "Parabolic messenger with a physical hanger");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void feederDrop(GameTestHelper h) {
        var g=line();
        var n=g.wires.get(pos(100));
        double unloaded=g.voltage(n,0);
        n.feed.next=3000;
        g.settle();
        h.assertTrue(unloaded < 1500 && unloaded > g.voltage(n,0) && g.voltage(n,0)>1400, "Load and distance must reduce voltage");
        n.feed.next=5000;
        g.settle();
        h.assertTrue(g.voltage(n,0)<1200,"Source capacity must limit voltage");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void relayAndSection(GameTestHelper h) {
        var g=line();
        g.publish(pos(100).east(3),1500,true,0);
        g.rebuild();
        var end=g.wires.get(pos(100));
        h.assertTrue(end.feed.relay && g.voltage(end,0)==1500,"Relay resets distance");
        h.assertTrue(g.wires.values().stream().filter(n -> n.boundary).count()==1 &&
            g.wires.values().stream().noneMatch(n -> n.clear && n.boundary),"Avoid station");
        end.feed.next=500;
        g.settle();
        h.assertTrue(end.feed.parent.local==500,"Count relay demand once");
        g.cut(pos(12));
        g.rebuild();
        h.assertTrue(g.voltage(end,0)==0,"Isolated relay cannot generate power");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void wirePersistence(GameTestHelper h) {
        var g=line();
        var registry=h.getLevel().registryAccess();
        var copy=LineGrid.load(g.save(new CompoundTag(),registry),registry);
        copy.rebuild();
        var n=copy.wires.get(pos(24));
        h.assertTrue(n.support && n.height==6 && n.links.size()==2 && copy.voltage(n,0)>0,"Reload connected wire and cached supply");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void breakerAndRepair(GameTestHelper h) {
        var g=line();
        var n=g.wires.get(pos(18));
        n.tripped=100;
        h.assertTrue(g.voltage(n,99)==0 && g.voltage(n,100)>0,"Timed breaker");
        n.broken=true;
        g.invalidate();
        g.rebuild();
        h.assertTrue(g.voltage(g.wires.get(pos(19)),101)==0,"Damaged wire interrupts span");
        g.put(n.pos,n.point,6,false,false);
        g.rebuild();
        h.assertTrue(g.voltage(g.wires.get(pos(19)),102)>0,"Repair restores feed");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void incompatibleRelay(GameTestHelper h) {
        var g=line();
        var pos=pos(100).east(3);
        g.publish(pos,20000,true,0);
        g.rebuild();
        h.assertTrue(!g.feeds.get(pos).on(),"A DC supply cannot drive an AC relay");
        h.succeed();
    }

    @GameTest(template="test_empty")
    public static void energyPort(GameTestHelper h) {
        var pos=new BlockPos(1,1,1);
        h.setBlock(pos,RailBlocks.SUBSTATION.get());
        var energy=h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK,h.absolutePos(pos),null);
        h.assertTrue(energy!=null && energy.receiveEnergy(5000,false)==5000 && !energy.canExtract(),"Parent FE input");
        h.setBlock(pos,RailBlocks.RELAY.get());
        h.assertTrue(h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK,h.absolutePos(pos),null)==null,"No relay generator");
        h.succeed();
    }
}
