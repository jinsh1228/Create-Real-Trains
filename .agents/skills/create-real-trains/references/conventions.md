# Create: Real Trains 開発規約

Create: Real Trains（CRT）は、Createを前提とする単一の統合MOD（mod ID: `create_real_trains`）です。旧 Create: Train Controlling Systems（CTCS / `net.createtraincontrol`）と Create Real Train（CRT / `net.createrealtrain`）を直接 Java 連携で統合しています。

- **依存を戻さないもの**: Create: Electro Energetics（CEE）、Create: Media Systems（CMS / `org.haruyq.createmediasystems.*`）、Create: Frontier Science（CFS）、Create: Refinery 'n' Reactors（RnR）。これらのクラス・アイテム・タグ・外部 JAR・レシピ依存を再導入しません。
- **クロス Mod Mixin 禁止**: `net.createrealtrain` と `net.createtraincontrol` の間で `@Mixin` を使わず、直接 Java 呼び出し・インターフェースで連携します。

## 正本と作業範囲

| 項目 | 正本・方針 |
| --- | --- |
| 現行仕様 | `docs/README.md` から機能別の文書へ進む |
| 履歴・引き継ぎ | [changelog.md](./changelog.md)、`docs/archive/`。当時の未実装・旧数値を現行仕様と混同しない。CFS時代の版番号はCFSの版 |
| ID・版 | `gradle.properties` と `CreateTrainControl.MOD_ID`。mod ID `create_real_trains`、Java パッケージは `net.createtraincontrol` と `net.createrealtrain`（`CreateRealTrain.register(bus)` を `CreateTrainControl` から呼び出す） |
| 前提MOD | 必須はCreateだけ。Create Railways Navigator（DragonLib）・Create Diesel Generators（CDG）・Steam 'n' Rails・Sable・FramedBlocks・Copycats+ は任意依存。CMS は完全撤去済み。任意MODが1つも無くても起動・動作すること |
| 任意MODの扱い | 任意MODのクラスは `compat/` の下と、そのMODがあるときだけ読み込むMixinから使う。有無は `compat/Mods` で判定する。レシピは `neoforge:mod_loaded` の条件で切り替える |
| 材料 | 追加する鉱石はシリコンだけ。部品はCreateの工程か作業台で作り、専用の製造装置を追加しない（`docs/materials.md`） |
| 旧ID互換 | `LegacyIds.renamed` が全レジストリへ `create_train_controlling_systems:*` および `createrealtrain:*` の別名を付与し、名前で保存するものは `LegacyIds.current` と `TrainScreens.current` で読み替える。既存ワールド互換のため、別名・旧 `SavedData` 名（`create_frontier_science_train_assemblies`, `createrealtrain_atos`, `createrealtrain_station_voices`, `createrealtrain_lcd_transfers`, `createrealtrain_platform_sos` 等）・旧設定ファイル名・車両NBT `E235MediaSource` 無視処理を維持する |
| 登録・整形 | `registry/CT*` および `E235Stock`。通常の整形、1文1行、波括弧を省略しない |
| ロゴ | CTCS時代からのロゴ（`docs/images/logo*.png`・`logo.png`）を維持。コンピュータと液晶の画面にも同じロゴを使う |
| 生成物 | 車両の翻訳は `tools/rolling_stock_lang.json` を編集し、共通キーと合わせて `tools/lang.py` で生成する。それ以外のアセット・データは `src/main/resources` が正本。同梱画面のHTMLは `web/` から `npm run build:mod` で生成する |
| 依存更新・撮影 | 依存MODは作業時点の最新版に合わせ上限なしにする。表示・描画が変わる変更では `docs/shots/*.json` と `docs/screenshots.md` に従って実ゲームで撮影し直す |

## 版の管理

- ユーザーが版を指定した場合はその指定を使う。指定がない場合は、ゲーム内の機能・挙動・表示などを変更するコミットごとに `gradle.properties` の `mod_version` のパッチ番号を1増やす。文書・skill だけの更新では版を据え置く。
- 版を上げたら配布JARを `dist/` に置き（最新版のみ）、`dist/SHA256SUMS`・`dist/README.md`・`README.md` の版表記を更新する。
- [changelog.md](./changelog.md) は1つの版につき1項目。

## 維持する設計

- 列車は `RailPower` から受電する。親変電所はFEまたはCreateの回転力で給電し、駅設備はFEまたは近隣変電所から受電する。モデル・実装・Ponderの接続点を一致させる。搬送はCreate標準、操作は物理操作・Value Settings・既存表示を使う。独自UIは明示した例外（列車用LCD、運転HUD、運行管理、放送設定器、架線設定、番線表示器の編集）だけ。
- 接近・発車メロディ、放送、車内放送は `net.createtraincontrol.announce.audio` の内蔵音声APIで鳴らす。CMS への依存と Mixin は持たない。音声合成は外部の VOICEVOX 互換エンジンまたは任意の TTS Media Server HTTP クライアントに頼り、CRTに合成エンジンを持たない。発車放送の間は扉を開けたままにする（上限60秒）。アナウンススケジュールは廃止済み。
- 車内LCDは `TrainVision`、E5系の側面表示・車内案内と運転台の計器は `E5Instruments` で描画する。車内広告と据置LCDの動画はCRTの再生処理を使う。側窓ライティングは `CarWindowLight` を常用し、`WindowLightSink` 経由で任意のVeil連携を行う。Iris 判定は `IrisShaders` のリフレクション経由で行う。
- 既設線路の電化には在来線用の `high_capacity_wire_spool` または新幹線用の `shinkansen_catenary` を使う。[E5系の電源方式と車体の確認手順](electrification.md#e5系と新幹線用架線)も参照する。自作車両の集電・可動部・放電は同じ `PantographContact.hit` を使い、ブロックの取り付け位置と向きを基準にする。
- 共通制御コンピュータのアプリ（鉄道・在線モニタ／鉄道・運行操作盤）は `computer/DesktopApps` へ登録し、運行管理の保存データは `ControlComputerEntity.Extension` で持つ。起動と再起動は5秒、自動起動しない。
- 床下電動機と `traction_motor` は合算する。ディーゼルは全車両のCRT専用タンク・Createおよび互換Mounted Fluid Storageから燃料を共有する。
- CRTの動力（電気、または燃料付きディーゼル）がない列車はCreate標準の動きで運転できるようにし、判定は `TrainTraction.managed` と `TrainTraction.supplied` を使う。
- マスコンは既存Create運転台と運転HUDを使う。初期設定 Q＝制動側、Z＝力行側、X＝直接N、E＝非常、ESC＝離脱、T＝TASC、P＝ATS開放、F＝ドア開閉。ZUIKIはGLFW直接入力と15段校正。時刻表の信号確認・ドア制御・TASC・ATSの詳細は `docs/mascon.md` / `docs/train-protection.md` を参照。
- 重量・定格最高速度・加速表はブロックと貼付素材から組立時に決定し、サーバーSavedDataへ保存。走行中の全走査・定期再測定を増やさない。
- E5系は `TrainPerformance` の新幹線用テーブルを使い、起動加速度の上限を1.7 km/h/s、最高速度を320 km/hとする。保存・復元時に `ShinkansenCars` を保持し、旧編成の加速表は変更しない。
- 一般車の加速は参考3.0・最大5.0 km/h/s、減速基準は自動4.0・手動8段0.5〜4.0・EB 6.0 km/h/s。勾配・カーブ抵抗・粘着（雨雪）を適用し、自動運転は減速度の90%で計画。曲線専用の最高速度は解除済み。
- 床下蓄電池は編成で時間式の残量を共有する。出力は1個あたり最大500 kW。制動時は蓄電池が受け入れた分を差し引き、残りを通電中の給電区間の負荷から引く。電池と架線で同じエネルギーを二重計上しない。
- 音響は独自の軽量合成（最大4声）。VVVF Simulator等の外部ライブラリを追加しない。E235 音響バンク（`src/main/resources/net/createrealtrain/audio/**`）を維持する。
- 速度制限標識は Create の線路上の点（`EdgePointType`）として扱い、編成の先頭・最後尾の通過値を保存。運転HUDとATSパターンは `docs/train-protection.md` に従う。
- 列車のtick処理は Create Threaded Trains による別スレッド実行を前提とし、`ServerTickEvent` との前後関係やtick番号一致に依存しない。
- 架線と変電所の設定は `create_real_trains-power.toml` に分ける。詳細は[電化システム](../../../../docs/power.md)を参照。
- 物理路線・在線モニタ・運行操作盤の仕様は `docs/railway-service-operation.md`・`docs/railway-line-control.md` に従い、変更時は `-PdispatchProving` で実測確認する。
- 列車用LCDは `net.createtraincontrol.screen` の画面基盤を使い、`web/` の `trainlcd` API と可変サイズ描画を維持する。デザイナー等の独自UI例外と `StationScreen` 駅名入力欄（漢字・ひらがな・英語）の詳細は `docs/train-lcd.md` を参照。

## 文書と検証

1. 新しい装置・レシピ・操作を追加・変更したら、同じ作業で機能別の現行仕様を更新する。未確定値を推測で埋めない。
2. 現行仕様へバージョン順の追記を積まず、`docs/README.md` の役割分担を維持する。
3. 実装・レシピ・言語の値を照合し、変更に合う確認だけを実行する。
4. Java変更は `./gradlew build` と `./gradlew runGameTestServer`、クライアント描画・アセット変更は `xvfb-run` 等での起動・テクスチャ欠損確認を行う。
5. Ponderの英語原文はJavaと `tools/lang.py` で同じ順に書く。
6. 列車用LCDの新規制作・デザイン変更は実ゲーム撮影を `docs/images/` に収録し該当文書へ埋め込む。
7. Git プッシュや履歴操作は、ユーザーの現在の指示を優先する。
