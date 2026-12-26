"""Generate docs/survival-recipes.md from the current workbench and assembly recipes."""

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / "src/main/resources"
RECIPES = RES / "data/create_real_trains/recipe"
LANG = json.loads((RES / "assets/create_real_trains/lang/ja_jp.json").read_text(encoding="utf8"))
MATERIALS = {
    "black_dye": "黒色の染料", "blue_dye": "青色の染料", "brown_dye": "茶色の染料",
    "copper_ingot": "銅インゴット", "glass": "ガラス", "glass_pane": "板ガラス",
    "glow_ink_sac": "輝くイカスミ", "gold_nugget": "金塊", "iron_bars": "鉄格子",
    "iron_block": "鉄ブロック", "iron_ingot": "鉄インゴット", "iron_nugget": "鉄塊",
    "jukebox": "ジュークボックス", "light_blue_wool": "空色の羊毛", "lime_dye": "黄緑色の染料",
    "light_gray_concrete": "薄灰色のコンクリート",
    "lime_wool": "黄緑色の羊毛", "note_block": "音符ブロック", "paper": "紙", "piston": "ピストン",
    "quartz": "ネザークォーツ", "red_dye": "赤色の染料", "redstone": "レッドストーンダスト",
    "redstone_block": "レッドストーンブロック", "redstone_lamp": "レッドストーンランプ",
    "redstone_torch": "レッドストーントーチ", "smooth_stone": "滑らかな石", "stone_button": "石のボタン",
    "white_concrete": "白色のコンクリート", "white_terracotta": "白色のテラコッタ", "yellow_concrete": "黄色のコンクリート", "yellow_dye": "黄色の染料",
    "andesite_alloy": "安山岩合金", "andesite_casing": "安山岩ケーシング", "brass_casing": "真鍮ケーシング",
    "brass_sheet": "真鍮の板", "cogwheel": "歯車", "controls": "列車運転台", "copper_nugget": "銅塊",
    "copper_sheet": "銅の板", "display_board": "ディスプレイボード", "electron_tube": "電子管",
    "fluid_pipe": "液体パイプ", "fluid_tank": "液体タンク", "golden_sheet": "金の板", "iron_sheet": "鉄の板",
    "lime_seat": "黄緑色のシート", "blue_seat": "青色のシート", "brown_seat": "茶色のシート",
    "white_seat": "白色のシート", "mechanical_pump": "メカニカルポンプ", "precision_mechanism": "精密機構",
    "railway_casing": "鉄道用ケーシング", "redstone_link": "レッドストーンリンク", "shaft": "シャフト",
    "steam_engine": "蒸気エンジン", "track": "鉄道用線路", "track_observer": "列車検知装置",
    "coals": "石炭または木炭", "diesel_engine": "ディーゼルエンジン", "track_monorail": "モノレール線路",
}
GROUPS = {
    "電化と給電": "high_capacity_wire high_capacity_wire_spool shinkansen_slab_track shinkansen_catenary catenary_mast electrified_track railway_substation relay_substation feeder_wire station_cable pantograph traction_motor",
    "信号機と進路表示機": "signal_mast signal_bridge route_controller signal_name signal_3 signal_4 signal_5 shunting_signal route_indicator route_departure route_home route_matrix route_shunt ats_p_confirmation speed_limit_sign",
    "ホームと放送": "platform_sign platform_edge platform_tactile yamanote_platform_gate yamanote_platform_doors platform_sos_button platform_sos_signal train_speaker platform_speaker broadcast_console atos_console train_detector train_disc_reader",
    "車両と客室": "e235_0 e235_motor e235_saha_4611 e235_1000_kit e235_passenger_door e235_seat e235_seat_handrail e235_seat_pole seibu_2071_cab seibu_2071_motor e5_cab e5_motor e5_green e5_granclass n700s_cab n700s_motor n700s_green n700s_rear",
    "制御装置と床下機器": "train_monitor underfloor_motor underfloor_ats underfloor_accumulator underfloor_compressor underfloor_fuel_tank underfloor_diesel_engine_from_steam_engine underfloor_resistance_controller underfloor_gto_vvvf underfloor_igbt_vvvf underfloor_sic_vvvf",
    "電子部品とコンピューター": "electronic_control_board microcontroller ram_module simple_gpu gpu_card cpu_cluster server_rack microcomputer optical_fiber info_link_tool rail_dispatch_computer",
    "液晶と案内表示": "lcd_display_board lcd_power_board micro_lcd_power_board train_lcd_base train_lcd_screen train_lcd station_sign journey_guide",
    "追加Mod導入時": "underfloor_diesel_engine monorail_feed",
}


def name(part):
    namespace, key = (part.get("item") or part.get("id") or part["tag"]).split(":")
    if namespace == "create_real_trains":
        return LANG.get("block.create_real_trains." + key) or LANG["item.create_real_trains." + key]
    return MATERIALS[key]


def row(recipe):
    result = recipe["result"]
    output = name(result)
    if result.get("count", 1) > 1:
        output += " ×" + str(result["count"])
    if "pattern" in recipe:
        grid = " / ".join(line.replace(" ", "·") for line in recipe["pattern"])
        parts = "、".join(f"{letter} {name(part)}" for letter, part in recipe["key"].items())
        return f"| {output} | `{grid}` | {parts} |"
    return f"| {output} | 順不同 | " + "、".join(map(name, recipe["ingredients"])) + " |"


def main():
    lines = ["# CRT サバイバルレシピ", "",
             "作業台の上段から順に `/` で区切り、空きマスを `·` で示します。同じ文字のマスには同じ材料を1個ずつ置きます。", "",
             "## シリコンと組立ライン", "",
             "オーバーワールドでシリコン鉱石を採掘します。深層岩の鉱石も使えます。シルクタッチで採った鉱石は粉砕して原料を取り出せます。鉱石か原料をかまど・溶鉱炉で精錬するか、原料2個と石炭または木炭1個を加熱混合するとシリコンが得られます。シリコンをメカニカルソーに通すとウェハー2枚になります。", "",
             "下の工程では素材をデプロイヤーで順に取り付け、最後にプレスします。周回中の仕掛品は装置が作るため、事前に用意する必要はありません。", "",
             "| 完成品 | 最初の素材 | 1周の取り付け順 | 周回数 |", "| --- | --- | --- | --- |"]
    for path in sorted((RECIPES / "sequenced_assembly").glob("*.json")):
        data = json.loads(path.read_text(encoding="utf8"))
        items = [name(step["ingredients"][1]) for step in data["sequence"] if step["type"] == "create:deploying"]
        lines.append(f'| {name(data["results"][0])} | {name(data["ingredient"])} | {" → ".join(items)} | {data["loops"]} |')
    todo = {p.stem: p for p in RECIPES.glob("*.json")}
    for heading, recipes in GROUPS.items():
        lines.extend(["", "## " + heading, ""])
        if heading == "追加Mod導入時":
            lines.extend(["Create Diesel Generatorsを導入すると床下ディーゼルエンジンの中央の材料が変わります。モノレール用の給電設備はSteam ’n’ Railsの導入時に登録されます。", ""])
        if heading == "制御装置と床下機器":
            lines.extend(["下表はCreate Diesel Generators未導入時のレシピです。", ""])
        lines.extend(["| 完成品 | 作業台 | 材料 |", "| --- | --- | --- |"])
        for key in recipes.split():
            lines.append(row(json.loads(todo.pop(key).read_text(encoding="utf8"))))
    if todo:
        raise ValueError(f"Unlisted workbench recipes {sorted(todo)}")
    lines.extend(["", "<!-- Generated by tools/survival_recipes.py -->", ""])
    (ROOT / "docs/survival-recipes.md").write_text("\n".join(lines), encoding="utf8")


if __name__ == "__main__":
    main()
