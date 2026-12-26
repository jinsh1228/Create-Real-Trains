"""Create schedule menu translations for CRT passenger services."""

TEXT = {
    "create_real_trains.schedule.instruction.travel_section": ("Change passenger service", "運行区間の変更"),
    "create_real_trains.schedule.instruction.travel_section.line": ("Line name or UUID", "路線名またはUUID"),
    "create_real_trains.schedule.instruction.travel_section.category": ("Service category or UUID", "列車種別名またはUUID"),
    "create_real_trains.schedule.instruction.reset_timings": ("Reset service delay", "遅延時間のリセット"),
    "create_real_trains.schedule.instruction.prioritized_destination_instruction": ("Prefer platforms in order", "優先順位で停車駅を選択"),
    "create_real_trains.schedule.instruction.prioritized_destination_instruction.hint": ("Enter preferred platforms in order, separated by |", "優先する順に駅名を | で区切って入力"),
    "create_real_trains.schedule.condition.dynamic_delay": ("Adjust dwell to timetable", "ダイヤに合わせて停車時間を調整"),
    "create_real_trains.schedule.condition.dynamic_delay.summary": ("Scheduled dwell %s", "標準停車時間 %s"),
    "create_real_trains.schedule.condition.dynamic_delay.remaining": ("Departure in %s ticks", "発車まであと %s ティック"),
    "create_real_trains.schedule.condition.dynamic_delay.min": ("Minimum dwell", "最短停車時間"),
    "create_real_trains.schedule.condition.train_separation": ("Space departures", "発車間隔を確保"),
    "create_real_trains.schedule.condition.train_separation.summary": ("Headway %s ticks", "発車間隔 %s ティック"),
    "create_real_trains.schedule.condition.train_separation.ticks": ("Minimum headway in ticks", "最小発車間隔（ティック）"),
    "create_real_trains.schedule.condition.train_separation.any": ("Any train", "全列車"),
    "create_real_trains.schedule.condition.train_separation.line": ("Same line", "同一路線"),
    "create_real_trains.schedule.condition.train_separation.category": ("Same service", "同一種別"),
    "create_real_trains.schedule.condition.train_separation.name": ("Same name", "同じ列車名"),
    "create_real_trains.schedule.condition.train_separation.station": ("Station filter. Leave blank for this stop.", "監視する駅名。空欄でこの停車駅を指定"),
}
