# Create: Real Trains 0.2.10

**[最新の配布JAR（0.2.10）をダウンロード](create-real-trains-0.2.10.jar)** · [SHA-256](SHA256SUMS) · [変更履歴](../.agents/skills/create-real-trains/references/changelog.md) · [文書案内](../docs/README.md)

クライアントとサーバーの両方に同じ版を入れ、旧版（`create-train-controlling-systems-*.jar` を含む）のJARをmodsから取り除いてください。0.2.2から、Create: Frontier Science（CFS）とCreate: Refinery 'n' Reactors（RnR）は不要です。以前の版から移るときは[移行の説明](../README.md#以前の版から移るとき)を参照してください。

## 0.2.10の信号と電化

[進路制御器](../docs/wayside.md)を追加し、列車の進入と進路表示を連動させました。[架線のつなぎ目と給電設定](../docs/power.md)を変更できます。旧Navigatorの駅設備と乗換検索は[時刻表の説明](../docs/timetable.md)を参照してください。

## 0.2.9の新幹線用スラブ軌道と荷物棚

[コンクリートのスラブ軌道](../docs/shinkansen-slab-art.md)をCreateの線路に接続できます。[E5系の1〜9号車](../docs/e5-interior.md)では荷物置場を右クリックして荷物を出し入れできます。棚は乗客で共有します。

## 0.2.8のE5系

[帯色の切り替え](../docs/e5.md)を追加し、3等級の座席の表地、荷物置場と閉塞窓を更新しました。既存のE5系には標準のピンクの帯が付きます。

## 0.2.7の運行管理と乗換検索

CRTが駅・車内の案内と運行ダイヤをまとめて管理します。NavigatorとDragonLibは不要です。`/crtroute` または乗換案内端末で駅を選べます。旧版から移行する場合は[路線とダイヤの引き継ぎ](../docs/timetable.md)を確認してください。

## 0.2.6で追加した車両と架線

[E5系新幹線](../docs/e5.md)の10両編成と新幹線用コンパウンド架線キットを同梱しています。高架区間にも、線路の両端を指定して専用架線を敷けます。給電には[交流25 kV・50 Hzの変電所](../docs/power.md#e5系への給電)を使います。

0.2.5の通常架線は在来線用として使えます。対応する旧架線と電源は[初回起動時に変換](../docs/legacy-electrification.md)します。移行前にワールドのコピーを残してください。

## 対応環境

| 項目 | 版 |
| --- | --- |
| Java | 21 |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.249以降 |

依存MODの版はすべて「その版以降」で、上限はありません。

## 必須MOD

無いとCRTは起動しません。

| MOD | 版 | 用途 |
| --- | --- | --- |
| Create | 6.0.10以降 | 列車・線路・駅、部品の加工 |

## 任意連携

無くてもCRTは起動し、それぞれの連携だけが無効になります。

| MOD | 版 | 使用機能 |
| --- | --- | --- |
| Create Diesel Generators（CDG） | 1.21.1-1.3.15以降 | 軽油、床下ディーゼルエンジンの材料と専用の音 |
| Create: Steam 'n' Rails | 0.2.1以降 | 給電用モノレール線路と、その進捗 |
| [Veil](../docs/veil.md) | クライアント用 4.6.1 | 窓、信号灯、架線の火花の照り返し |
| Sable | 検証版 2.0.6 | 船体の質量を編成の重量に含める |
| FramedBlocks・Copycats+ | 任意の版 | 貼付素材の重量と、床下機器の天板 |
| Create Train Physics | 任意の版 | 入れると列車の動きはそちらが受け持ち、CRTの牽引は止まる（床下機器は使える） |

車両と運行管理は同じJARに収録されています。旧車両MODを併用しないでください。動画は[据置LCDと車内広告の説明](../docs/lcd-display-board.md#画像動画の再生)を参照してください。
