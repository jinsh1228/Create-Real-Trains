package net.createrealtrain.integration;

import com.simibubi.create.content.trains.entity.Train;
import net.createtraincontrol.train.TrainAssemblyData;
import net.createrealtrain.E235Drive;
import net.minecraft.server.level.ServerLevel;

final class YamanoteTractionQa {
    private YamanoteTractionQa() {}

    static void limit(ServerLevel level, Train train) {
        var assembly = TrainAssemblyData.get(level).getOrCapture(level,train);
        E235Drive.install(level,train,E235Drive.rated(assembly,6 * 4 * 140_000,90));
    }
}
