"""Journey search command and platform labels."""

TEXT = {
    "item.create_real_trains.journey_guide": ("Journey Guide", "乗換案内端末"),
    "create_real_trains.ponder.journey_guide.header": ("Finding a train", "乗る列車を調べる"),
    "create_real_trains.ponder.journey_guide.text_1": (
        "Right-click the guide or enter /crtroute. Open chat and select your departure station, then your destination.",
        "端末を右クリックするか /crtroute を実行します。チャットを開き、出発駅、到着駅の順に選びます。"),
    "create_real_trains.ponder.journey_guide.text_2": (
        "Check your platform, departure and transfers. Refresh before boarding or choose the return journey.",
        "番線と発車時刻、乗換駅を確認します。乗る直前に再検索したり、帰りの経路も調べたりできます。"),
    "create_real_trains.route.choose_from": ("Choose origin", "出発駅を選ぶ"),
    "create_real_trains.route.choose_to": ("From %s · Choose destination", "%sからの到着駅を選ぶ"),
    "create_real_trains.route.no_stations": ("No public stations yet.", "公開されている駅はまだありません。"),
    "create_real_trains.route.update": ("Refresh", "再検索"),
    "create_real_trains.route.return": ("Return journey", "逆方向を検索"),
    "create_real_trains.route.usage": (
        '/crtroute <from> <to> [transfer seconds, 0–3600, default 30]. Quote names containing spaces.',
        '/crtroute <出発駅> <到着駅> [乗換余裕秒数 0～3600、既定30]　空白を含む駅名は " " で囲んでください。',
    ),
    "create_real_trains.route.wait": ("Please wait a second before searching again.", "再検索は1秒ほどお待ちください。"),
    "create_real_trains.route.unknown": ("Unknown passenger station “%s”.", "旅客駅「%s」が見つかりません。"),
    "create_real_trains.route.same": ("Choose two different stations.", "出発駅と到着駅に別の駅を指定してください。"),
    "create_real_trains.route.none": (
        "No upcoming journey from %s to %s with at least %s s per transfer.",
        "%s から %s へ、乗換時間を各%s秒以上確保できる経路は現在の運行予定にありません。",
    ),
    "create_real_trains.route.summary": (
        "%s → %s   %s–%s   Transfers %s   Minimum %s s",
        "%s → %s　%s発 → %s着　乗換%s回（各%s秒以上）",
    ),
    "create_real_trains.route.leg": (
        "%s. %s %s  →  %s  →  %s %s",
        "%s. %s発 %s　→　%s　→　%s着 %s",
    ),
    "create_real_trains.route.platform": ("%s (platform %s)", "%s（%s番線）"),
    "create_real_trains.route.more": ("…and %s more trains", "ほか%s本"),
}
