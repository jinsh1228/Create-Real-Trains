package net.createtraincontrol.power;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.nbt.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

/** One-shot, per-dimension import. The old files are only opened for reading. */
final class LegacyElectrification {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String KEY = "LegacyElectrification";
    private final Deque<LegacySource> pending = new ArrayDeque<>();
    private boolean checked, imported;
    private int spans, skipped, unsupported, installed, blocked;
    private long retryAfter;

    boolean eligible(LineGrid grid) {
        return !checked && grid.wires.isEmpty() && grid.feeds.isEmpty() && grid.cables.isEmpty();
    }

    void tick(ServerLevel level, LineGrid grid) {
        if (!checked) {
            boolean fresh = eligible(grid);
            checked = true;
            if (!fresh || ModList.get().isLoaded("electroenergetics")) return;
            var root = level.getServer().getWorldPath(LevelResource.ROOT);
            var data = DimensionType.getStorageFolder(level.dimension(), root).resolve("data");
            var legacy = data.resolve("electroenergetics_infrastructure.dat");
            // A saved native grid is authoritative even if empty or unreadable.
            if (Files.exists(data.resolve("crt_catenary.dat")) || !Files.isRegularFile(legacy)) return;
            try {
                var network = readData(legacy);
                var devices = data.resolve("simulated_devices.dat");
                var sources = Files.isRegularFile(devices) ? readData(devices) : new CompoundTag();
                var wires = new LegacyWires(network);
                wires.resolve(level);
                plan(grid, wires, network, sources);
                LOG.info("[CRT legacy power] {} imported {} spans / {} contacts, {} skipped, {} pending plants, {} unsupported devices. Original files retained.",
                    level.dimension().location(), spans, grid.wires.size(), skipped, pending.size(), unsupported);
                if (!Files.isRegularFile(devices)) wires.warnings.add("missing simulated_devices.dat");
                if (!wires.warnings.isEmpty() || unsupported > 0 || skipped > 0)
                    LOG.warn("[CRT legacy power] {} partial import. Review the original save and docs/legacy-electrification.md. Examples: {}",
                        level.dimension().location(), wires.warnings);
            } catch (IOException | RuntimeException failure) {
                LOG.warn("[CRT legacy power] Cannot import {}. Original files retained.", legacy, failure);
                return;
            }
        }
        if (pending.isEmpty() || level.getGameTime() < retryAfter) return;
        retryAfter = level.getGameTime() + 10;
        if (ModList.get().isLoaded("electroenergetics")) return;
        // Bounded work. Never request a ticket or visit an unloaded chunk.
        int count = Math.min(32, pending.size());
        for (int i = 0, changes = 0; i < count && changes < 4; i++) {
            var source = pending.removeFirst();
            LegacySource.Result result;
            try {
                result = source.install(level, grid);
            } catch (RuntimeException failure) {
                LOG.warn("[CRT legacy power] Error installing plant at {}", source.root(), failure);
                result = LegacySource.Result.FAILED;
            }
            if (result == LegacySource.Result.WAIT) {
                pending.addLast(source);
                continue;
            }
            if (result == LegacySource.Result.INSTALLED) {
                installed++;
                var actual = grid.feeds.containsKey(source.root()) ? source.root() : source.root().above();
                LOG.info("[CRT legacy power] {} installed {} at {}. {} targets, real shaft supply.",
                    level.dimension().location(), source.station() ? "station supply" : "DC 1500 V plant",
                    actual.toShortString(), source.terminals().size());
            } else {
                blocked++;
                LOG.warn("[CRT legacy power] {} plant at {} skipped ({}). Reconnect manually if needed.",
                    level.dimension().location(), source.root().toShortString(), result);
            }
            grid.setDirty();
            changes++;
        }
    }

    private static CompoundTag readData(Path path) throws IOException {
        return NbtIo.readCompressed(path, NbtAccounter.create(64L << 20)).getCompound("data");
    }

    void plan(LineGrid grid, LegacyWires wires, CompoundTag network, CompoundTag devices) {
        if (imported || !grid.wires.isEmpty() || !grid.feeds.isEmpty() || !grid.cables.isEmpty()) return;
        // Build off-grid so invalid input cannot commit half a set of spans.
        LineGrid staging = new LineGrid();
        var taps = wires.install(staging);
        var jobs = new ArrayDeque<LegacySource>();
        unsupported = LegacySource.plan(network, devices, taps, jobs, wires.warnings);
        grid.wires.putAll(staging.wires);
        pending.addAll(jobs);
        spans = wires.converted;
        skipped = wires.skipped;
        imported = true;
        checked = true;
        grid.invalidate();
    }

    void write(CompoundTag grid) {
        if (!imported) return;
        var state = new CompoundTag();
        state.putInt("Version", 1);
        state.putInt("Spans", spans);
        state.putInt("Skipped", skipped);
        state.putInt("Unsupported", unsupported);
        state.putInt("Installed", installed);
        state.putInt("Blocked", blocked);
        var jobs = new ListTag();
        for (var job : pending) jobs.add(job.write());
        state.put("Pending", jobs);
        grid.put(KEY, state);
    }

    void read(CompoundTag grid) {
        // Older native saves had no marker and still must not be imported over.
        checked = true;
        var state = grid.getCompound(KEY);
        if (state.getInt("Version") != 1) return;
        imported = true;
        spans = state.getInt("Spans");
        skipped = state.getInt("Skipped");
        unsupported = state.getInt("Unsupported");
        installed = state.getInt("Installed");
        blocked = state.getInt("Blocked");
        for (Tag entry : state.getList("Pending", Tag.TAG_COMPOUND)) {
            var source = LegacySource.read((CompoundTag) entry);
            if (source != null && pending.size() < 4096) pending.addLast(source);
        }
    }
}
