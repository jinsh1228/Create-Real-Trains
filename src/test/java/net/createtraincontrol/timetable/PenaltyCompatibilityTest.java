package net.createtraincontrol.timetable;

import java.io.IOException;
import java.util.jar.JarFile;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;

import static org.junit.jupiter.api.Assertions.*;

class PenaltyCompatibilityTest {
    @Test
    void keepNormalNavigationWhenTheDebugTableIsUnavailable() throws IOException {
        var path = "com/simibubi/create/content/trains/entity/Navigation.class";
        try (var jar = new JarFile(System.getProperty("crt.test.createJar"));
                var input = jar.getInputStream(jar.getJarEntry(path))) {
            var reader = new ClassReader(input);
            var current = new ClassNode();
            reader.accept(current, 0);
            assertTrue(PenaltyCompatibility.compatible(current));
            var stripped = new ClassNode();
            reader.accept(stripped, ClassReader.SKIP_DEBUG);
            assertFalse(PenaltyCompatibility.compatible(stripped));
            for (var method : current.methods) {
                if (method.localVariables != null) {
                    method.localVariables.removeIf(v -> v.name.equals("newPenalty"));
                }
            }
            assertFalse(PenaltyCompatibility.compatible(current));
            assertTrue(new PenaltyCompatibility().shouldApplyMixin("example.Target", "other.Mixin"));
        }
    }
}
