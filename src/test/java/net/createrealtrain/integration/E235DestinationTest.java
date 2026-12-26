package net.createrealtrain.integration;

import net.createrealtrain.integration.DestinationNames.Name;
import net.createrealtrain.integration.DestinationNames.Route;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class E235DestinationTest {
    private static final Name NONE = new Name("", "");

    private static E235Destination sign(String line, String next, Name destination) {
        return E235Destination.resolve(new Route(NONE, new Name(next, ""), destination),
            DestinationNames.line(null, line), "", false, NONE);
    }

    @Test void unassignedAndSpecialServicesNeverShowAnEmptyPanel() {
        assertEquals("回送", E235Destination.of(null).text(0));
        assertEquals("OUT OF SERVICE", sign("", "", NONE).text(2));
        assertEquals("試運転", sign("山手線", "駒込", new Name("試運転", "TEST RUN")).text(0));
        assertEquals("横須賀線", sign("横須賀線", "", NONE).text(1));
        assertEquals("星見台", sign("", "星見台", NONE).text(2));
    }

    @Test void sixTrainWorldHidesTheFleetAndPlatformKeys() {
        for (int set = 12; set < 18; set++) {
            boolean rapid = set >= 14;
            var sign = sign("山手線 " + (rapid ? "快速" : "E235系") + " トウ" + set + "編成",
                rapid ? "駒込（快速" + (set-11) + "）" : "田端（駒込方面）",
                rapid ? new Name("快速 駒込行", "") : new Name("駒込行", "Komagome"));
            assertEquals("山手線", sign.text(0));
            assertEquals("Yamanote Line", sign.line().en());
            assertEquals(rapid ? "快速 駒込行" : "駒込行", sign.text(1));
            assertEquals("Komagome", sign.text(2));
            assertEquals(rapid ? "" : "Tabata", sign.next().en());
        }
        var reverse = sign("", "西日暮里（快速6）", NONE);
        assertEquals("快速 西日暮里", reverse.text(1));
        assertEquals("Nishi-Nippori", reverse.text(2));
    }

    @Test void explicitDirectionAndLoopArePreserved() {
        var direction = new Name("上野・東京方面", "Ueno & Tōkyō");
        var sign = sign("海浜線|Seaside Line", "神田", direction);
        assertEquals("Seaside Line", sign.line().en());
        assertEquals(direction.ja(), sign.text(1));
        assertEquals(direction.en(), sign.text(2));
        var heading = new Name("外回り", "Outer Loop");
        var ring = E235Destination.resolve(new Route(NONE, direction, direction), NONE, "", true, heading);
        assertTrue(ring.heading());
        assertEquals("Outer Loop", ring.text(2));
    }

    @Test void routeColorIsIndependentOfTheBodyLivery() {
        assertEquals(0x80c241,PassengerInfo.routeColor(-1,"",null,"山手線",0x1956ac));
        assertEquals(0xab0088,PassengerInfo.routeColor(-1,"",0xffab0088,"空港線",0x1956ac));
        assertEquals(0x445566,PassengerInfo.routeColor(-1,"#445566ff",0x80c241,"山手線",0x1956ac));
        assertEquals(0x001122,PassengerInfo.routeColor(0x001122,"#445566",0x80c241,"環状線",0x1956ac));
        assertEquals(0x1956ac,PassengerInfo.routeColor(-1,"",null,"",0x1956ac));
    }

    @Test void seasonalPanelFollowsTheTailInBothDirections() {
        for (boolean backwards : new boolean[]{true,false}) {
            CabLights first=CabLights.forCab(false,false,true,false,backwards);
            CabLights last=CabLights.forCab(false,true,false,true,backwards);
            double threshold=(backwards ? -5.0 : 5.0)/72;
            assertEquals(backwards,OnboardSystems.floweringEnd(threshold,first));
            assertEquals(!backwards,OnboardSystems.floweringEnd(threshold,last));
            assertTrue(!OnboardSystems.floweringEnd(threshold*.99,CabLights.TAIL));
            assertTrue(!OnboardSystems.floweringEnd(threshold,CabLights.OFF));
        }
        assertEquals(0,OnboardDisplay.flowerFrame(59));
        assertEquals(1,OnboardDisplay.flowerFrame(60));
        assertEquals(0,OnboardDisplay.flowerFrame(120));
    }

    @Test void lcdCanTypesetStationsWithoutAnInstalledJapaneseFont() {
        var face=TrainVision.bundledFont();
        assertTrue(face.getName().startsWith("Noto Sans JP"));
        assertEquals(-1,face.canDisplayUpTo("駅 まもなく田端 西日暮里 ゆき ドアが開きます"));
    }
}
