package net.createtraincontrol.train;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class N700SPerformanceTest {
    @Test void fullPowerCurveOnBothLines() {
        for (int limit : new int[]{285, 300}) {
            double power = 56 * 305000d;
            var table = TrainPerformance.assemble(700000, power, 16, limit, 2.6/3.6);
            assertEquals(2.6,table.accelerationAt(power,0)*1440,.0001);
            assertEquals(limit,table.nominalSpeed()*72,.001);
            double v = 0, distance = 0;
            int ticks = 0;
            while (v*72 < limit-.001 && ticks < 10000) {
                v = Math.min(table.nominalSpeed(), v+table.accelerationAt(power,v));
                distance += v;
                ++ticks;
            }
            assertTrue(ticks < 10000 && distance > 4000);
            assertEquals(limit,v*72,.001);
            if (limit == 300) assertEquals(1000,240*v,.01);
            System.out.printf("N700S model 0-%d in %.2f s / %.2f m%n",limit,ticks/20d,distance);
        }
    }
}
