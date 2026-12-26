"""Captions for the power, wayside and station Ponder scenes."""
TEXT = {
    'create_real_trains.ponder.route_controller.header': (
        "Controlling entry to a block",
        "進路制御器で進入を制御する"),
    'create_real_trains.ponder.route_controller.text_1': (
        "Right-click the rail with a controller. Aim the arrow in the direction of approach.",
        "進路制御器で線路を右クリックし、矢印を進入する列車の進行方向に合わせます。"),
    'create_real_trains.ponder.route_controller.text_2': (
        "Place the controller directly behind a signal head. The next controller ends the block. A redstone input holds this entrance at stop.",
        "灯器の真後ろに置き、次の制御器で区間を区切ります。制御器にレッドストーンを入力すると停止に固定できます。"),
    'create_real_trains.ponder.route_controller.text_3': (
        "The first approaching train reserves the block. Conflicting entrances stay red until the last wheel clears.",
        "先に接近した列車が区間を予約し、最後尾の車輪が抜けるまで競合する入口は赤を保ちます。"),
    'create_real_trains.ponder.overhead_line.header': (
        "Wiring a new or existing line",
        "新線と既存線の架線を張る"),
    'create_real_trains.ponder.overhead_line.text_1': (
        "Right-click the air with electrified track or the kit. Set the mast spacing to 8–64 blocks and press Done.",
        "自動架線付き線路か架線敷設キットを持って空中を右クリック。柱間隔を8～64ブロックから選び、完了を押します。"),
    'create_real_trains.ponder.overhead_line.text_2': (
        "With automatic placement on, new electrified track adds masts and wire. A server can disable this option.",
        "自動敷設が有効なら、新しく敷く線路に柱と架線が付きます。サーバーの設定で自動敷設を禁止できます。"),
    'create_real_trains.ponder.overhead_line.text_3': (
        "For existing track, right-click the start and end with the kit. Work in loaded sections of up to 512 blocks along the rails.",
        "既存線路ではキットで始点、終点の順に右クリック。読み込み済みの線路を、線路沿いに512ブロック以内ずつ選びます。"),
    'create_real_trains.ponder.overhead_line.text_4': (
        "The upper messenger supports the contact wire. The pantograph follows the lower wire through curves and grades.",
        "上の吊架線が下のトロリ線を支えます。パンタグラフはカーブや勾配でも下の線を追います。"),
    'create_real_trains.ponder.overhead_line.text_5': (
        "For the E5, right-click both ends with the Shinkansen kit. This replaces conventional wire. Supply 25 kV AC at 50 Hz.",
        "E5系は新幹線専用のキットで両端を右クリック。通常の架線も専用架線に張り替わります。交流25 kV・50 Hzで給電します。"),
    'create_real_trains.ponder.overhead_line.text_6': (
        "Sneak-right-click the end to remove a span. To repair broken wire, right-click the damaged track with the kit.",
        "区間を撤去するには終点でスニーク右クリック。断線したときはキットでその線路を右クリックして修理します。"),
    'create_real_trains.ponder.rail_feeders.header': (
        "Choosing a feeder and isolating a section",
        "き電先を指定して区間を分ける"),
    'create_real_trains.ponder.rail_feeders.text_1': (
        "Place the parent substation by its bottom centre, within 32 blocks of the track. Leave a clear 3 × 3 footprint and four blocks of height.",
        "線路から32ブロック以内に幅3・奥行3・高さ4の空間を確保し、最下段中央に親変電所を置きます。"),
    'create_real_trains.ponder.rail_feeders.text_2': (
        "Supply FE or turn an X-axis shaft. Sneak-right-click with an empty hand to select the supply.",
        "FEかX軸方向の回転を供給します。空の手でスニーク右クリックすると方式が切り替わります。"),
    'create_real_trains.ponder.rail_feeders.text_3': (
        "Use 1500 V DC for the E235 and Seibu 2071. For E5 Shinkansen wire, cycle three times to 25 kV AC at 50 Hz.",
        "E235系・西武2071編成は直流1,500 Vです。E5系の専用架線は初期状態から3回切り替え、交流25 kV・50 Hzにします。"),
    'create_real_trains.ponder.rail_feeders.text_4': (
        "To select a particular line, use feeder wire on the substation, then on electrified track within 48 blocks.",
        "き電線で変電所を右クリックしてから、48ブロック以内の電化線路を右クリックすると、き電先を指定できます。"),
    'create_real_trains.ponder.rail_feeders.text_5': (
        "Match the relay to the powered parent to reduce voltage drop. The feeds meet at an automatic section boundary.",
        "中継変電所を通電中の親変電所と同じ方式にして電圧降下を抑えます。給電範囲の境にエアセクションができます。"),
    'create_real_trains.ponder.rail_feeders.text_6': (
        "Starting manually with a pantograph on the boundary can trip the supply. At rest, lower that car’s collector with /e235 pantograph <car> down.",
        "境界上で手動発進すると保護遮断が起こります。停車中に /e235 pantograph <号車> down で該当車のパンタを下げます。"),
    'create_real_trains.ponder.station_supply.header': (
        "Connecting station equipment",
        "駅の機器に給電する"),
    'create_real_trains.ponder.station_supply.text_1': (
        "To use a specific supply, right-click the parent or relay substation with insulated station cable.",
        "電源を指定するには駅設備用絶縁電線を持ち、親変電所または中継変電所を右クリックします。"),
    'create_real_trains.ponder.station_supply.text_2': (
        "Select the LCD power panel within 48 blocks. Ordinary screen tiles cannot take the cable.",
        "48ブロック以内の給電用液晶を右クリックします。通常の液晶パネルには接続できません。"),
    'create_real_trains.ponder.station_supply.text_3': (
        "Repeat for the computer’s power port. Connect its display separately with the Info Link Tool.",
        "コンピュータの受電口にも同じ手順で給電します。画面との通信は情報接続ツールで別に設定します。"),
    'create_real_trains.ponder.station_supply.text_4': (
        "Sneak-right-click the device with the cable to clear the connection. It can use a nearby substation again.",
        "電線を持って機器をスニーク右クリックすると指定を解除し、近くの変電所を再び使えます。"),
    'create_real_trains.ponder.rail_gantry.header': (
        "Building a signal gantry",
        "信号機橋と灯器の組み立て"),
    'create_real_trains.ponder.rail_gantry.text_1': (
        "Stand the masts clear of both tracks. Join the tops with gantry spans and leave room for rolling stock and the contact wire.",
        "線路の両側に支柱を立て、横梁を渡します。車体と架線が通れる高さを確保してください。"),
    'create_real_trains.ponder.rail_gantry.text_2': (
        "Face the lamps toward approaching trains. From left to right these are three-, four-, five-aspect and shunting signals.",
        "接近する列車に灯器を向けます。左から三現示、四現示、五現示、入換信号機です。"),
    'create_real_trains.ponder.rail_gantry.text_3': (
        "Mount the nameplate above the head and ATS-P sign below. Right-click the nameplate with a renamed name tag.",
        "灯器の上に名称標、下にATS-P確認標を取り付けます。金床で名前を付けた名札で名称標を右クリックします。"),
    'create_real_trains.ponder.rail_gantry.text_4': (
        "Place a Create signal directly behind the head to mirror its aspect. Otherwise, adjacent redstone controls the lamps.",
        "灯器の真裏にCreateの信号機を置くと現示を引き継ぎます。ほかの場合は隣接するレッドストーンの強度で切り替えます。"),
    'create_real_trains.ponder.rail_gantry.text_5': (
        "On the five-aspect head, 0 gives red, 1–3 double yellow, 4–7 yellow, 8–11 yellow-green and 12–15 green.",
        "五現示では強度0で赤、1～3で黄黄、4～7で黄、8～11で黄緑、12～15で緑に切り替わります。"),
    'create_real_trains.ponder.rail_routes.header': (
        "Selecting and interlocking route displays",
        "進路表示機の設定と消灯条件"),
    'create_real_trains.ponder.rail_routes.text_1': (
        "Fit each indicator directly below a signal facing the same way. The T-shaped departure and nine-lamp home indicators show directions.",
        "灯器と同じ向きで真下に設置します。出発用のT形、場内用の9灯形は進路の方向を示します。"),
    'create_real_trains.ponder.rail_routes.text_2': (
        "Apply a name tag labelled ←|↑|→. Feed the indicator redstone strength 1, 2 or 3 to select left, straight or right.",
        "名札に「←|↑|→」と付けて右クリック。表示機へのレッドストーン強度1・2・3で左・直進・右を選べます。"),
    'create_real_trains.ponder.rail_routes.text_3': (
        "For the standard and LED indicators, enter route names or numbers in order. For example, 1|2|14 displays 14 at strength 3.",
        "標準形や多進路用は文字や数字を順に登録します。「1|2|14」なら強度3で「14」が点灯します。"),
    'create_real_trains.ponder.rail_routes.text_4': (
        "The shunting display also accepts an identifier. In 33LK:1|2|3 the fixed identifier is 33LK.",
        "入換用は識別符号も登録できます。「33LK:1|2|3」の場合、先頭の33LKが識別符号です。"),
    'create_real_trains.ponder.rail_routes.text_5': (
        "A stop aspect blanks the route below it. A standalone indicator lights when its own input is positive.",
        "停止現示では直下の表示機が消灯します。灯器を付けずに単独で使う場合は、表示機への入力で点灯します。"),
    'create_real_trains.ponder.platform_indicator.header': (
        "A bilingual platform indicator",
        "番線表示器を日英で設定する"),
    'create_real_trains.ponder.platform_indicator.text_1': (
        "Hang the sign by its centre above the platform. Leave room at both ends of the panel.",
        "ホーム上の梁に表示器の中央を取り付けます。表示板の左右には空間を残してください。"),
    'create_real_trains.ponder.platform_indicator.text_2': (
        "Right-click the centre with an empty hand. Enter the platform and six-digit RGB line colour, such as 80C241.",
        "中央を空の手で右クリックし、番線とラインカラーを入力します。色は80C241のような6桁のRGBです。"),
    'create_real_trains.ponder.platform_indicator.text_3': (
        "Enter the line and direction in Japanese and English. Both sides share the same settings.",
        "路線名と方面を日本語と英語で入力します。両面に同じ設定が反映されます。"),
    'create_real_trains.ponder.platform_indicator.text_4': (
        "Choose a housing style for the station. Press Done to apply your edits.",
        "駅に合わせて縦帯・全面色・中央帯などのデザインを選び、完了を押して反映します。"),
    'create_real_trains.ponder.station_video.header': (
        "Playing a video at the station and on board",
        "据置液晶と車内広告で動画を再生する"),
    'create_real_trains.ponder.station_video.text_1': (
        "Power the computer and LCD. Link the computer and opposite screen corners with the Info Link Tool. Open the video player.",
        "コンピュータと液晶に給電。情報接続ツールで本体、画面の対角2点の順に選び、動画プレーヤーを開きます。"),
    'create_real_trains.ponder.station_video.text_2': (
        "Copy crt://media/demo.avi and right-click the address bar to loop the bundled sample.",
        "crt://media/demo.avi をコピーし、アドレスバーを右クリックすると、同梱の見本を繰り返し再生します。"),
    'create_real_trains.ponder.station_video.text_3': (
        "Each client loads its own video. External links require an allowed origin. Conversion tools download on first use on supported systems.",
        "動画は各クライアントが読み込みます。外部リンクには配信元の許可が必要です。対応環境では変換ツールを初回に取得します。"),
    'create_real_trains.ponder.station_video.text_4': (
        "Sneak-right-click the powered player with an E235 car item before placing it. The car copies the address for silent ads.",
        "設置前のE235系車両アイテムで再生中の液晶をスニーク右クリック。アドレスを車両にコピーし、車内広告を無音で流せます。"),
    'create_real_trains.ponder.station_video.text_5': (
        "Near your stopped train, use /e235 ad video crt://media/demo.avi for the whole train. Use /e235 ad auto to restore per-car settings.",
        "所有する停車中の編成のそばで /e235 ad video crt://media/demo.avi を実行すると一括指定できます。/e235 ad auto で車両別の設定に戻ります。"),
}
