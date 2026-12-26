package net.createtraincontrol.ponder;

import net.createtraincontrol.CreateTrainControl;
import net.createtraincontrol.registry.CTBlocks;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.minecraft.resources.ResourceLocation;

public class RailwayPonderPlugin implements PonderPlugin {
    @Override
    public String getModId() {
        return CreateTrainControl.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        // Create adds its generic track tutorials to every TrackMaterial. Keep
        // this track's own lesson first regardless of plugin registration order.
        helper.forComponents(ids("shinkansen_slab_track"))
                .addStoryBoard("shinkansen_slab_track", RailwayEquipmentScenes::slabTrack,
                    entry -> entry.orderBefore("create", "track_placement").orderBefore("e5_formation"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::e5)
                .addStoryBoard("traction_substation", RailwayEquipmentScenes::feed);
        helper.forComponents(ids("n700s_cab", "n700s_motor", "n700s_green", "n700s_rear", "shinkansen_catenary", "shinkansen_slab_track"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::n700s);
        helper.forComponents(ids("e5_cab", "e5_motor", "e5_green", "e5_granclass", "shinkansen_catenary"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::e5);
        helper.forComponents(ids("electrified_track", "high_capacity_wire_spool", "catenary_mast"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::wiring);
        helper.forComponents(ids("railway_substation", "relay_substation", "feeder_wire", "pantograph", "traction_motor", "e235_motor"))
                .addStoryBoard("traction_substation", RailwayEquipmentScenes::feed);
        helper.forComponents(ids("station_cable", "railway_substation", "relay_substation"))
                .addStoryBoard("microcomputer", RailwayEquipmentScenes::cable);
        helper.forComponents(ids("route_controller", "signal_3", "signal_4", "signal_5", "shunting_signal"))
                .addStoryBoard("rail_gantry", RailwayEquipmentScenes::interlocking);
        helper.forComponents(ids("signal_bridge", "signal_mast", "signal_3", "signal_4", "signal_5", "shunting_signal", "signal_name", "ats_p_confirmation"))
                .addStoryBoard("rail_gantry", RailwayEquipmentScenes::gantry);
        helper.forComponents(ids("route_indicator", "route_departure", "route_home", "route_matrix", "route_shunt", "signal_3", "signal_4", "signal_5", "shunting_signal"))
                .addStoryBoard("rail_routes", RailwayEquipmentScenes::routes);
        helper.forComponents(ids("platform_sign"))
                .addStoryBoard("platform_indicator", RailwayEquipmentScenes::platform);
        helper.forComponents(ids("e235_0", "e235_motor", "e235_saha_4611"))
                .addStoryBoard("control_computer", RailwayEquipmentScenes::video);
        helper.forComponents(ResourceLocation.fromNamespaceAndPath("create", "controls"), CreateTrainControl.location("train_monitor"))
                .addStoryBoard("zuiki_mascon", ZuikiPonderScenes::connection);
        helper.forComponents(ids("electrified_track", "high_capacity_wire", "high_capacity_wire_spool", "catenary_mast"))
                .addStoryBoard("train_high_capacity", RailwayPowerPonderScenes::capacity);
        if (CTBlocks.MONORAIL_FEED != null) {
            helper.forComponents(ids("monorail_feed")).addStoryBoard("monorail_feed", RailwayPowerPonderScenes::monorail);
        }
        helper.forComponents(ids("underfloor_diesel_engine", "underfloor_gto_vvvf", "underfloor_igbt_vvvf", "underfloor_sic_vvvf"))
                .addStoryBoard("train_dynamics", RailwayPowerPonderScenes::dynamics);
        helper.forComponents(ids("underfloor_gto_vvvf", "underfloor_igbt_vvvf", "underfloor_sic_vvvf"))
                .addStoryBoard("train_power_flow", RailwayPowerPonderScenes::flow)
                .addStoryBoard("train_power_budget", RailwayPowerPonderScenes::budget)
                .addStoryBoard("train_grid_sag", RailwayPowerPonderScenes::sag);
        helper.forComponents(ids("underfloor_accumulator"))
                .addStoryBoard("train_accumulator", TrainInstrumentsPonderScenes::battery);
        helper.forComponents(ids("speed_limit_sign"))
                .addStoryBoard("speed_limit_sign", TrainProtectionPonderScenes::signs)
                .addStoryBoard("train_ats", TrainProtectionPonderScenes::ats);
        helper.forComponents(ids("train_detector"))
                .addStoryBoard(com.simibubi.create.Create.asResource("train_observer"), AnnouncePonderScenes::detector);
        helper.forComponents(ids("platform_speaker", "train_speaker", "train_disc_reader", "broadcast_console"))
                .addStoryBoard(com.simibubi.create.Create.asResource("train_controls"), AnnouncePonderScenes::broadcast);
        helper.forComponents(ids("underfloor_compressor")).addStoryBoard("train_compressor", TrainProtectionPonderScenes::compressor);
        helper.forComponents(ids("underfloor_resistance_controller")).addStoryBoard("train_resistance_controller", TrainProtectionPonderScenes::resistance);
        helper.forComponents(ids("underfloor_ats"))
                .addStoryBoard("train_ats", TrainProtectionPonderScenes::ats)
                .addStoryBoard("speed_limit_sign", TrainProtectionPonderScenes::signs);
        helper.forComponents(ids("journey_guide"))
                .addStoryBoard("rail_dispatch_computer", RailDispatchPonderScenes::guide);
        helper.forComponents(ids("rail_dispatch_computer", "lcd_display_board"))
                .addStoryBoard("rail_dispatch_computer", RailDispatchPonderScenes::control);
        helper.forComponents(ids("lcd_display_board", "lcd_power_board", "micro_lcd_power_board"))
                .addStoryBoard("lcd_display_board", DisplayBoardPonderScenes::board);
        helper.forComponents(ids("lcd_power_board", "micro_lcd_power_board"))
                .addStoryBoard("lcd_power_board", DisplayBoardPonderScenes::powerBoard);
        helper.forComponents(ids("micro_lcd_power_board"))
                .addStoryBoard("micro_lcd_power_board", DisplayBoardPonderScenes::microPowerBoard);
        helper.forComponents(ids("microcomputer", "simple_gpu", "info_link_tool", "lcd_display_board", "micro_lcd_power_board"))
                .addStoryBoard("microcomputer", MicrocomputerPonderScenes::micro);
        helper.forComponents(ids("server_rack", "cpu_cluster", "info_link_tool", "lcd_display_board"))
                .addStoryBoard("control_computer", ControlComputerPonderScenes::computer);
        helper.forComponents(ids("gpu_card", "server_rack"))
                .addStoryBoard("gpu_card", ControlComputerPonderScenes::gpu);
        helper.forComponents(ids("server_rack", "optical_fiber"))
                .addStoryBoard("computer_platform", ControlComputerPonderScenes::platform);
        helper.forComponents(ids("server_rack"))
                .addStoryBoard("rack_cooling", ControlComputerPonderScenes::cooling);
        helper.forComponents(ids("station_sign"))
                .addStoryBoard("station_sign", TrainLcdPonderScenes::stationSign);
        helper.forComponents(ids("train_lcd", "train_lcd_base", "train_lcd_screen"))
                .addStoryBoard("train_lcd", TrainLcdPonderScenes::display);
        helper.forComponents(ids("train_monitor"))
                .addStoryBoard("train_monitor", TrainInstrumentsPonderScenes::monitor)
                .addStoryBoard("train_accumulator", TrainInstrumentsPonderScenes::battery);
        helper.forComponents(ids("traction_motor", "pantograph", "catenary_mast", "railway_substation"))
                .addStoryBoard("train_power_flow", RailwayPowerPonderScenes::flow)
                .addStoryBoard("train_power_budget", RailwayPowerPonderScenes::budget)
                .addStoryBoard("train_grid_sag", RailwayPowerPonderScenes::sag);
        helper.forComponents(ids("underfloor_gto_vvvf", "underfloor_igbt_vvvf", "underfloor_sic_vvvf"))
                .addStoryBoard("traction_substation", TrainPonderScenes::substation);
        helper.forComponents(ids("railway_substation", "relay_substation", "catenary_mast"))
                .addStoryBoard("traction_substation", TrainPonderScenes::substation);
        helper.forComponents(ids("underfloor_diesel_engine", "underfloor_gto_vvvf", "underfloor_igbt_vvvf", "underfloor_sic_vvvf",
                        "underfloor_fuel_tank", "underfloor_motor"))
                .addStoryBoard("underfloor_traction", TrainPonderScenes::traction);

        helper.forComponents(ids("shinkansen_catenary"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::wiring)
                .addStoryBoard("traction_substation", RailwayEquipmentScenes::feed);
        helper.forComponents(ids("shinkansen_catenary", "e5_cab"))
                .addStoryBoard("shinkansen_slab_track", RailwayEquipmentScenes::slabTrack);

        // Preserve the original tutorial indices used by the computer and rolling stock guides.
        helper.forComponents(ids("high_capacity_wire"))
                .addStoryBoard("overhead_line", RailwayEquipmentScenes::wiring);
        helper.forComponents(ids("microcomputer", "server_rack", "lcd_power_board", "micro_lcd_power_board"))
                .addStoryBoard("microcomputer", RailwayEquipmentScenes::cable);
        helper.forComponents(ids("lcd_display_board", "lcd_power_board", "micro_lcd_power_board",
                        "server_rack", "microcomputer", "info_link_tool"))
                .addStoryBoard("control_computer", RailwayEquipmentScenes::video);
    }

    private static ResourceLocation[] ids(String... names) {
        return java.util.Arrays.stream(names).distinct().map(CreateTrainControl::location).toArray(ResourceLocation[]::new);
    }
}
