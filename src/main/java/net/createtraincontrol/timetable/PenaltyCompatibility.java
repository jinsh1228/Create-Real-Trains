package net.createtraincontrol.timetable;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Only the optional route-weight hook needs Create's named locals. Never guess their slots. */
public final class PenaltyCompatibility implements IMixinConfigPlugin {
    private static final String SEARCH = "(DDZLjava/util/ArrayList;Lcom/simibubi/create/content/trains/entity/Navigation$StationTest;)V";
    private static final String POINT = "com/simibubi/create/content/trains/signal/TrackEdgePoint";

    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        if (!mixin.endsWith(".timetable.LegacyPenaltyMixin")) return true;
        try {
            // ModLauncher exposes only its transformed view. Inspect the same LVT that Mixin will see.
            var node = MixinService.getService().getBytecodeProvider().getClassNode(target, true);
            if (compatible(node)) return true;
        } catch (ClassNotFoundException | IOException | RuntimeException | LinkageError unavailable) {
            System.getLogger("create_real_trains").log(System.Logger.Level.WARNING,
                "Unable to inspect Create route costs. Keeping default pathfinding.", unavailable);
            return false;
        }
        System.getLogger("create_real_trains").log(System.Logger.Level.WARNING,
            "Create navigation layout changed. Skipping legacy penalty weights and keeping default pathfinding.");
        return false;
    }

    static boolean compatible(ClassNode node) {
        for (var method : node.methods) {
            if (!"search".equals(method.name) || !SEARCH.equals(method.desc)) continue;
            int site = 0;
            for (var instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call) || !POINT.equals(call.owner)
                        || !"canNavigateVia".equals(call.name)
                        || !"(Lcom/simibubi/create/content/trains/graph/TrackNode;)Z".equals(call.desc)) continue;
                int index = method.instructions.indexOf(call);
                if (!local(method, index, "costRelevant", "Z") || !local(method, index, "point", "L" + POINT + ";")
                        || !local(method, index, site == 0 ? "initialPenalty" : "newPenalty", "I")) return false;
                site++;
            }
            return site == 2;
        }
        return false;
    }

    private static boolean local(MethodNode method, int index, String name, String type) {
        if (method.localVariables == null) return false;
        int matches = 0;
        for (var v : method.localVariables) {
            if (name.equals(v.name) && type.equals(v.desc) && method.instructions.indexOf(v.start) <= index
                    && method.instructions.indexOf(v.end) > index) matches++;
        }
        return matches == 1;
    }

    @Override public void onLoad(String pkg) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> targets, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
