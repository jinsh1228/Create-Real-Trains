<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/logo-white.png">
    <img src="docs/images/logo.png" alt="Create: Real Trains" width="420">
  </picture>
</p>

# Create: Real Trains

Createの列車に、電車らしい動力・運転・保安・案内・運行管理を加えるMODです。床下機器で走る列車、CRTの架線から受ける電力、VVVFの音、マスコンと運転HUD、ATSと速度制限標識、列車用LCDの車内案内と発車標、共通制御コンピュータで動かす運行管理を扱います。

動力の機器は後から載せられます。何も載せていない列車はCreate標準の動きのまま運転でき、電気か軽油を供給した列車だけが、[専用の運転HUD・車内の案内表示・車内放送](docs/train-traction.md#動力がある列車とない列車)を使えます。

必須の前提はCreateだけです。材料は、CRTが追加するシリコン鉱石とCreateの工程で作れます。

- [配布案内](dist/README.md)　最新JAR（0.2.18）のダウンロードと必要なMOD。クライアントとサーバーの両方に入れる
- [新幹線ホームドア](docs/shinkansen-gates.md)　東海道と東北の可動柵、停車位置と車両扉の連動
- [N700S J13編成](docs/n700s.md)　16両の組み方、東海道・山陽の速度設定、停電時の操作
- [文書案内](docs/README.md)：機能別の操作・製法・設定値
- [変更履歴](.agents/skills/create-real-trains/references/changelog.md)
- [開発スキル（規約）](.agents/skills/create-real-trains/SKILL.md) · [デザイン指針](.agents/skills/create-real-trains/references/design.md)

## 0.2.12のE5系の音

[実車の録音](docs/e5.md#音源と編集)を使い、警笛、扉、発車、車輪、低速制動、ブレーキ緩解、高速通過の音を更新しました。警笛は離鍵した時点から余韻が残ります。線路脇では高速で近づく先頭部の音が一度だけ重なります。

## 0.2.11のE5系

- [荷物置場](docs/e5-interior.md)は各車108枠です。1〜9号車の上下段を別々に右クリックすると、それぞれ54枠を開けます。旧版の中身は下段に引き継ぎます。
- 高速走行中、水平な直線で前後の台車の表示位置が一時的に入れ替わったときの車体の向きを補正します。

## 0.2.10の進入制御・架線と旧ワールドの移行

- [進路制御器](docs/wayside.md)を線路に向けて設定すると、CRTが区間の予約、対向・交差する列車の競合、最後尾の通過を判定します。既設の灯器をそのまま使えます。
- [エアセクション](docs/power.md)で2本の架線が曲線と勾配に沿って重なります。き電線で区分を指定できます。距離と負荷による電圧降下はサーバー設定で調整できます。
- [旧架線と給電設備](docs/legacy-electrification.md)および[旧Navigatorの駅設備・検索履歴](docs/timetable.md)の取込みに対応します。旧ワールドは先にコピーで確認してください。

## 0.2.9の新幹線用スラブ軌道と荷物棚

- [新幹線用スラブ軌道](docs/shinkansen-slab-art.md)を追加しました。Createの線路からそのまま乗り入れできます。E5系は新幹線用架線で交流25 kV・50 Hzを給電してください。
- [E5系の荷物置場](docs/e5-interior.md)は1〜9号車にあります。通路から棚を右クリックして荷物を入れると、実際のアイテムが棚に並びます。回収後の車両にも中身が残ります。

## 0.2.8のE5系の帯色と車内

[停車中のE5系](docs/e5.md)に紫色の染料を使うと、編成の帯を北海道新幹線の彩香パープルに変更できます。桃色の染料または濡れたスポンジで戻せます。[普通車・グリーン車・グランクラスの座席と荷物置場](docs/e5-interior.md)も更新しました。

## 0.2.7の運行管理と乗換案内

`/crtroute` で出発駅と到着駅を選び、乗換駅と番線を確認できます。運行管理コンピュータ、発車標、車内LCDと放送が同じ時刻表を使います。管理者は `/crttime list` から編成を選び、駅ごとの所定時刻を設定できます。

[路線の設定と移行手順](docs/timetable.md) · [山手線6編成の比較結果](docs/research/yamanote-timetable.md)

## 0.2.6でE5系新幹線を走らせる

E5系U4編成をモデルにした10両編成を、マスコンやCreateの時刻表で運転できます。ゲーム内の最高速度は320 km/hです。

1. 高架などにCreateの直線線路を用意します。10両編成は両端のノーズを含めて約323ブロックです。
2. **新幹線用コンパウンド架線キット**で線路の始点と終点を順に右クリックします。高架上で架線柱の間隔を調整するには、敷設前にキットを持って空中を右クリックします。
3. 親変電所に回転力かFEを供給します。設置直後の変電所を空の手で3回スニーク右クリックすると、**交流25 kV・50 Hz** に切り替わります。[架線の敷設と給電](docs/power.md#e5系への給電)
4. 東京方のE523形を置き、後ろに普通車7両、E515形グリーン車、E514形グランクラスの順でつなぎます。車両と架線キットのPonderでも手順を確認できます。

[組み立てと運転](docs/e5.md) · [号車別の車体とパンタグラフ](docs/e5-exterior.md) · [運転台・客室・先頭連結](docs/e5-interior.md)

## 対応環境

| 項目 | 版 |
| --- | --- |
| Minecraft | 1.21.1 |
| NeoForge | 21.1.249以降 |
| Create | 6.0.10以降 |

依存MODの版はすべて「その版以降」で、上限はありません。

## 機能の概要

| 機能 | 文書 |
| --- | --- |
| 床下のディーゼル・VVVF・電動機・燃料タンク | [列車の動力](docs/train-traction.md) |
| 加減速・高性能架線・VVVFの音色の選択 | [列車性能と架線](docs/railway-performance.md) |
| 編成の重量・組立時の性能保存・共通給電 | [重量と共通給電](docs/train-mass-and-grid.md) |
| ホーム・沿線設備 | [番線表示器](docs/platform-sign.md) · [信号機橋と進路表示機](docs/wayside.md) · [照明](docs/veil.md) |
| 在来線・新幹線の架線、電圧降下、沿線変電所 | [給電ガイド](docs/power.md) |
| 床下蓄電池・列車モニター・回生ブレーキ | [蓄電池と計器](docs/train-battery-and-monitor.md) |
| マスコン・運転HUD・ドア・TASC・ZUIKI | [運転操作](docs/mascon.md) |
| ATS・速度制限標識 | [速度制限標識とATS](docs/train-protection.md) |
| 空気ブレーキ・コンプレッサー・ブレーキ緩解音 | [床下コンプレッサー](docs/train-air-brake.md) |
| VVVF・走行音・線路脇で聞く走行音 | [音響仕様](docs/train-vvvf-synthesis.md) |
| 接近・発車メロディ、放送、車内放送、列車検知器 | [放送と検知器](docs/train-announcements.md) |
| シリコン鉱石・電子部品の作り方 | [シリコンと電子部品](docs/materials.md) |
| サーバーラック・マイクロコンピュータ・情報接続ツール | [共通制御コンピュータ](docs/control-computer.md) |
| 据置の液晶・動画の再生・車内広告 | [液晶ディスプレイボード](docs/lcd-display-board.md) |
| 路線の監視・間隔調整・遠隔停止 | [運行管理コンピュータ](docs/railway-line-control.md) |
| 種別・区間別の本数・単線・待避・折返し・直通 | [物理路線・種別・区間別運行](docs/railway-service-operation.md) |
| Steam 'n' Railsのモノレールの運行管理と給電 | [モノレール](docs/railway-monorail.md) |
| 列車用LCD・駅の発車標・駅名標 | [駅名標](docs/train-lcd.md#駅名標) · [列車用LCD](docs/train-lcd.md) · [駅の発車標](docs/train-lcd/departure-boards.md) |

全文書の一覧は[文書案内](docs/README.md)にあります。

## 依存MOD

| MOD | 必要か | 無いときに使えない機能 |
| --- | --- | --- |
| Create | 必須 | — |
| Create Diesel Generators（CDG） | 任意 | 軽油と専用のエンジン音。床下ディーゼルのレシピは蒸気機関を使うものに替わる |

版とそのほかの任意連携は[配布案内](dist/README.md#必須mod)にあります。

## 以前の版から移るとき

- 0.2.7から運行管理・乗換検索・駅と車内の案内は、CRT内蔵の[時刻表と路線設定](docs/timetable.md)で動きます。旧ワールドはバックアップを取り、先にコピーで移行を確認してください。
- 0.2.5で敷いた通常架線は、E235系や西武2071編成に引き続き使えます。E5系は専用架線を使います。通常架線の区間に新幹線用キットを使うと、その区間は専用架線に張り替わります。
- 0.2.5以降の内蔵架線があるワールドはそのまま使えます。旧電化MODの設備がある場合は[自動取込みの対象と制限](docs/legacy-electrification.md)を確認してください。

### MOD名とIDの変更（0.2.3）

0.2.2までの名前はCreate: Train Controlling Systems（CTCS）、IDは `create_train_controlling_systems` でした。旧版のJARを `mods` から取り除き、新しいJARを入れてワールドを開くと、ブロック・アイテム・列車・時刻表・画面を新しいIDへ読み替えます。サーバーとクライアントは同時に入れ替えてください。

- 設定ファイルとワールドの保存データは、以前の名前のファイルを引き続き使います。列車用LCDのプリセットとマスコンのキー割り当ては、新しい名前へ写します。放送用音源フォルダは、以前のフォルダーがあればそのまま使います。
- リソースパックやデータパックで `create_train_controlling_systems` のアセット・タグ・レシピを置き換えている場合は、フォルダーとタグの名前を `create_real_trains` へ変えてください。
- 旧IDを必須MODに指定しているアドオンは、アドオン側の対応が必要です。
- CTCSの進捗とレシピ帳の記録は引き継がず、取り直しになります。

### CFSとRnRを外すとき

0.2.1以前で前提だったCreate: Frontier Science（CFS）とCreate: Refinery 'n' Reactors（RnR）は不要になりました。

- CRTだけのためにCFSを入れていたワールドは、CFSとRnRを外して開きます。CFSのサーバーラック・液晶・部品は、[CRTの同じ機器](docs/control-computer.md#以前の版からの移行)として読み込みます。CFSのほかの設備はワールドから消えるので、先にバックアップを取ってください。
- CFSを使い続けるワールドでは、両方を入れられます。このとき、CFSの機器はCFSのものとして残ります。
- CFS 0.23.x以前の鉄道ブロックや編成のデータも、これまでどおり読み替えて引き継ぎます。

## ビルド

このリポジトリだけでビルドできます。

```bash
./gradlew build
./gradlew runGameTestServer
npm ci && npm run build:mod   # 同梱画面（web/）を src/main/resources へ書き出す
python3 tools/lang.py         # 言語ファイルを生成する
```
