# 文書用スクリーンショットの撮り方

GitHubの文書に載せるスクリーンショットは、実際のゲーム（開発用クライアント、1280×720）で撮ります。撮影手順は `docs/shots/*.json` に残し、表示や描画が変わったときに同じ手順で撮り直します。

```bash
./gradlew runClient -PdocShots=docs/shots/train-lcd.json
```

保存済みワールドで撮るときは `"world"` にワールド名を書き、別のゲームフォルダーのワールドなら `-PdocShotsDir=run-koya-client` のように指定します。給電用モノレール線路（`docs/shots/ponder-monorail.json`）は、`-PwithSteamNRails` を付けて撮ります。

## 新幹線の確認

側面行先表示は[E5系](shots/e5-sign.json)と[N700S](shots/n700s-sign.json)を別々に撮影します。正面、左右の斜め方向、遠方で連続するフレームを比較し、同じ表示の間に文字や種別帯が欠けないかを確認します。日英の切り替えに伴う変化は比較から除きます。掲載した[E5系の表示例](images/e5-sign.png)は1920×1080で撮影した `e5-second-00.png` です。

[N700S](shots/n700s.json)、[東海道の可動柵](shots/n700s-gate.json)、[N700Sの速度計と夜間走行](shots/n700s-cab.json)、[E5系デッキと東北のホームドア](shots/e5-gate.json)はそれぞれ別の新規ワールドを使用する。起動ごとに空の撮影用フォルダーを指定する。車体を組み上げてから、位置を固定して順に撮影する。ホームドアの設定値は正の号車番号でキットを設置、負の号車番号で同じ位置の開閉状態を記録する。通常プレイや既存のセーブでは実行しない。

衝突時の破損は[E5系](shots/e5-impact.json)と[N700S](shots/n700s-impact.json)で撮影します。`impact` に `["モブのID", 時速, 左右のずれ]` を並べると、停車中の編成の先頭で通常の衝突処理を実行します。

## 設定ファイルの書き方

```json
{
  "world": "保存済みワールド名（省略すると新しい平坦ワールド）",
  "guiScale": 2,
  "setup": ["最初に1回だけ実行するコマンド（fill・setblock・summon など）"],
  "setupWait": 60,
  "shots": [
    {
      "name": "control-computer-home",
      "commands": ["この場面の前に実行するコマンド"],
      "camera": [0.5, -59, -3, 0, 10],
      "use": [0, -60, 2, "north"],
      "ponder": {"id": "create_real_trains:optical_fiber", "scene": 0, "time": 2000},
      "jei": "create_real_trains:lcd_display_board",
      "clicks": [[200, 120]],
      "type": "入力する文字",
      "keys": [257],
      "slot": 0,
      "hud": false,
      "wait": 60
    }
  ]
}
```

- `racks` は `[{"pos": [x, y, z], "facing": "north", "clusters": 12, "running": true}]` の形で、撮影の前にサーバーラックを置きます。`pos` は正面から見て右下・手前のセル、`facing` は正面の向きです。`clusters` は収めるCPUクラスタの数です。`running` を付けると、ラックの背面端子に撮影用電源を接続して12枚のクラスタを起動します。設定例は `docs/shots/control-computer.json` です。
- `board` は `{"pos": [x, y, z], "size": [幅, 高さ], "mode": "home"}` の形で、液晶ディスプレイボードに表示する画面を指定します。`mode` は `logo`・`home`・`start`・`image` などで、設定例は `docs/shots/control-computer.json` です。
- [電化線路・信号機・番線表示器・E235系](shots/power.json) は `./gradlew runClient -Pstandalone -PdocShots=docs/shots/power.json` で撮影します。`wireRoutes` に始点と終点の線路の座標を指定します。`stockCar` は先頭車の設置位置と連結順（0、1、2）を受け取ります。`captureCommands` は撮影直前に実行するコマンドの配列です。`contactArc` は通電している中間車のすり板で撮影用に1回発光させ、実際の配信・描画・音の経路を確認します。通常の走行では発生条件を満たしたときだけ放電します。
- `frames` は連続するtickの画面をその枚数だけ `<name>-00.png` からの連番で保存します。`tools/doc_shots.py` は、`frames` のある場面を毎秒20枚のGIFにまとめます。
- `camera` は `[x, y, z, 向き(yaw), 見下ろす角度(pitch)]` です。撮影中のプレイヤーはクリエイティブで飛行し、既定ではHUDと手を隠します（`"hud": true` で表示）。
- `"useItem": true` は、手に持ったアイテムを空中で右クリックします（`slot` と組み合わせる）。
- `use` は、その座標のブロックの面を右クリックして画面を開きます。サーバーの到達距離の判定があるので、`camera` を近くに置きます。`"sneak": true` でスニーク右クリックです。
- `ponder` はアイテムIDのPonderを開き、`scene` 番目の場面の `time`（tick）まで進めます。`jei` はそのアイテムを作るJEIのレシピを開きます（JEIの起動を待ちます）。
- `scroll` は `[x, y, 回転量]` でマウスホイールを回します（負で下へ。1回転で1段）。
- `clicks`・`type`・`keys` は開いている画面に送る操作です（座標はGUIの拡大率で割った値、キーはGLFWのコード）。
- 待ち時間は `commandWait`（コマンドの後、既定10 tick）、`openWait`（画面を開いた後、20）、`wait`（撮影前、60）。遠くへ移動した場面は、地形の描画が終わるよう `commandWait` を長めにします。
- ゲームの時刻は正午に固定し、天候・昼夜・モブの湧きを止めた状態で撮ります。

## 専用の撮影フラグ

- `-PlcdCheck`：列車用LCDの画面・設計画面・案内設定（`screenshots/train-lcd-*.png`）。`-PlcdCheckScreen=<画面ID>` で列車の画面を選びます。
- `-PdispatchBoardCheck`：運行管理の在線モニタ・運行操作盤とPonder（`screenshots/dispatch-*.png`）。
- `-PhudCheck`：マスコンのHUD（`screenshots/mascon-hud-*.png`）。
- `-PstationNamesCheck`：駅名の設定。
- `-PdispatchTestWorldShot`：運行管理の試験ワールド（`-PdispatchTestWorld` で作ったワールド）。
- `-PkoyaShots=<shots.json>`：高野線の試験ワールド（`-PkoyaWorld`）。

LED発車標の字形はクライアントでMinecraftのリソースを読み込むため、実ゲームで撮影します。見本のダイヤには開発プレビューと共通のデータを使います。通常のゲームでは撮影用のデータを読みません。

```sh
node docs/shots/led-boards.mjs > /tmp/led.json
./gradlew runClient -PdocShots=/tmp/led.json
python3 tools/doc_shots.py /tmp/led.json
```

南海風大型発車標は、先頭の列車が発車間近の状態を実ゲームで連続撮影します。描画時刻により点滅の位相は変わります。`run/screenshots/nankai-concourse-*.png` から先頭行の点灯・消灯を各1枚選び、`docs/train-lcd/images/` にそれぞれ `nankai-concourse.png`、`nankai-concourse-off.png` として保存します。

```sh
node docs/shots/nankai-concourse.mjs > /tmp/nankai.json
./gradlew runClient -PdocShots=/tmp/nankai.json
```

液晶式の発車標の見本はWebプレビューでも作れます。

## 文書への反映（`tools/doc_shots.py`）

撮影設定の各場面に `"output": "docs/images/x.png"` を書くと、`python3 tools/doc_shots.py docs/shots/<file>.json` が `run/screenshots/<name>.png` をその場所へ写します。`"crop": [x, y, 幅, 高さ]` で切り抜き、`"width"` で縮小し、拡張子が `.jpg` なら品質90で保存します。撮影と反映の設定を同じファイルに残すので、同じ手順で撮り直せます。

### WESTビジョン風の直通運転

米原で路線色が切り替わる見本の列車データを使い、左右の壁面の表示を実ゲームで撮影します。

```sh
node docs/shots/west-through.mjs > /tmp/west-through.json
./gradlew runClient -PdocShots=/tmp/west-through.json
python3 tools/doc_shots.py /tmp/west-through.json
```
