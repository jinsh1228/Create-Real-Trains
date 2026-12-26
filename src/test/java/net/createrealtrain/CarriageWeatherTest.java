package net.createrealtrain;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CarriageWeatherTest {
    private static final double SCALE = 5.0/7;

    private static E235Roof.Frame frame(Vec3 at,double yaw,double grade) {
        double c = Math.cos(yaw), s = Math.sin(yaw), y = Math.sin(grade), d = Math.cos(grade);
        return new E235Roof.Frame(at,new Vec3(c,0,-s).scale(SCALE),
            new Vec3(-s*y,d,-c*y).scale(SCALE),new Vec3(s*d,y,c*d).scale(SCALE));
    }

    private static void sheltered(E235Roof.Roof roof,Vec3 point) {
        assertTrue(roof.heightAt(point.x,point.z)>point.y, () -> "exposed at "+point);
    }

    private static void exposed(E235Roof.Roof roof,Vec3 point) {
        assertFalse(Double.isFinite(roof.heightAt(point.x,point.z)), () -> "unexpected shadow at "+point);
    }

    @Test void shinkansenCabDeckAndAllPassengerCars() {
        for (int i=1;i<=10;i++) {
            boolean cab = i==1 || i==10;
            var car = frame(new Vec3(550.25,-24.5,i*32.0),i==10 ? Math.PI : -.71,.027);
            var builder = new E235Roof.Builder();
            builder.shinkansen(car,cab);
            var roof = builder.build();
            if (cab) {
                sheltered(roof,car.point(-.55,4.32,-7.35));
                sheltered(roof,car.point(0,3,-22));
                exposed(roof,car.point(2.65,2,-22));
                exposed(roof,car.point(0,2,-25));
            }
            for (double z : new double[]{-21.25,-19.45,-1.55,0,17.2,19.45,21.25}) {
                if (cab && z < -9) continue;
                for (double x : new double[]{-2.82,0,2.82}) sheltered(roof,car.point(x,4.45,z));
                exposed(roof,car.point(3.4,4.45,z));
            }
        }
    }

    @Test void gangwayFollowsCurveAndReversedEndButDoesNotCoverTrackAfterDetachment() {
        var a = frame(Vec3.ZERO,0,0);
        var b = frame(new Vec3(.96,.1,32),Math.PI+.06,0);
        var builder = new E235Roof.Builder();
        builder.bridge(a,1,true,b,1,true);
        var roof = builder.build();
        for (double x : new double[]{-2.65,-.6,0,.6,2.65})
            sheltered(roof,a.point(x,4,21.77).lerp(b.point(-x,4,21.77),.5));
        exposed(roof,new Vec3(2.55,3,16));
        var detached = new E235Roof.Builder();
        detached.bridge(a,1,true,frame(new Vec3(0,0,43),0,0),-1,true);
        assertTrue(detached.build().isEmpty());
    }

    @Test void onlyColumnsIntersectingTheMovingRoofAreCut() {
        var frame = frame(new Vec3(-16.817,62.175,-21.33),.314,-.051);
        var builder = new E235Roof.Builder();
        builder.shinkansen(frame,false);
        var roof = builder.build();
        var edge = frame.point(3,3,19.45);
        var outward = frame.across().normalize();
        var near = edge.add(outward.scale(.34));
        var far = edge.add(outward.scale(.65));
        assertTrue(roof.heightAlong(near.x,near.z,outward.x*.5,outward.z*.5) > edge.y);
        assertFalse(Double.isFinite(roof.heightAlong(far.x,far.z,outward.x*.5,outward.z*.5)));
        assertTrue(roof.heightAlong(edge.x,edge.z,Double.NaN,Double.NaN) > edge.y);
    }

    @Test void cameraCullingDoesNotLeaveGapsAtTheCanopySeam() {
        for (double grade : new double[]{-.11,.11}) {
            var frame = frame(new Vec3(.33,88.0,-.74),.63,grade);
            var point = frame.point(2.85,4.2,-2.1);
            var builder = new E235Roof.Builder(point,1);
            builder.shinkansen(frame,true);
            var roof = builder.build();
            for (int j=-50;j<=50;j++) sheltered(roof,frame.point(2.85,4.2,-2.1+j*.01));
            exposed(roof,frame.point(0,3,-20));
        }
    }

    @Test void windshieldAndProjectorHoodStopTheBottomOfTheVanillaRainQuad() {
        for (double grade : new double[]{-.026,0,.026}) {
            var car = frame(new Vec3(8.5,-60.53,.5),0,grade);
            var builder = new E235Roof.Builder();
            builder.shinkansen(car,true);
            var roof = builder.build();
            // Final mesh coordinates after section() shifts the driver's windscreen 4.5 units forward.
            for (var p : new Vec3[]{car.point(0,4.697,-13.2),car.point(0,5.211,-11.9),
                    car.point(.95,5.324,-11.30),car.point(0,5.628,-11.437),car.point(0,5.728,-9.78),
                    car.point(0,5.652,-8.216),car.point(0,6.162,-4.721)}) {
                sheltered(roof,p);
                double floor = Math.ceil(roof.heightAlong(p.x,p.z,.5,0));
                assertTrue(floor >= p.y);
            }
            exposed(roof,car.point(3.25,4.5,-11.90));
        }
    }

    @Test void commuterRetainsItsCurvedEaveAndNarrowGangway() {
        var a = frame(Vec3.ZERO,0,0);
        var builder = new E235Roof.Builder();
        builder.commuter(a);
        builder.bridge(a,1,false,frame(new Vec3(0,0,26),0,0),-1,false);
        var roof = builder.build();
        sheltered(roof,a.point(2.52,5.87,.8));
        sheltered(roof,new Vec3(0,3,13));
        exposed(roof,new Vec3(1.6,3,13));
        exposed(roof,a.point(2.75,3,.8));
        var p = a.point(-3,5.9,17.10);
        var q = a.point(-1,5.9,17.65);
        var middle = p.lerp(q,.5);
        exposed(roof,middle);
        assertTrue(roof.heightAlong(middle.x,middle.z,q.x-middle.x,q.z-middle.z) > middle.y);
    }
}
