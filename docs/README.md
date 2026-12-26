# 文書案内

[12月24日の開発会議と0.2.10の実装状況](roadmap-2026-12-24.md)

[N700Sの組み立てと運転](n700s.md) · [先頭車と車体](n700s-exterior.md) · [客室と運転台](n700s-interior.md) · [実録音](n700s-audio.md) · [新幹線ホームドア](shinkansen-gates.md)

[E5系新幹線の組み立て・運転・資料](e5.md) · [U4編成の車体](e5-exterior.md) · [運転台・客室・連結](e5-interior.md)

[導入と依存MOD](../README.md) · [変更履歴](../.agents/skills/create-real-trains/references/changelog.md) · [開発スキル（規約）](../.agents/skills/create-real-trains/SKILL.md) · [デザイン指針](../.agents/skills/create-real-trains/references/design.md)

Create: Real Trains（CRT）の操作、製法、設定値を機能別にまとめています。必須MODと任意MODは[配布案内](../dist/README.md)にあります。

最初に読むなら、[動力がある列車とない列車](train-traction.md#動力がある列車とない列車)と[シリコンと電子部品](materials.md)です。

**Journey planner**　Use `/crtroute "West Yard" Central 30` to find the earliest arrival with at least 30 seconds for each transfer. Any player can search by station or station group. See [timetable setup](timetable.md) for operator commands.

## 設定ファイル

CRTの設定は、ゲームを起動したまま書き換えて保存すると、その場で読み込み直します（0.1.64）。シングルプレイでもマルチプレイでも同じです。

| ファイル | 内容 | 読み込み直したとき |
| --- | --- | --- |
| `create_real_trains-power.toml`（サーバー設定） | 自動架線、柱の間隔、断線、電圧降下、異電圧の境界 | 柱の間隔を変える場合は再敷設。[給電の設定例](power.md#変電所の間隔とサーバー設定)を参照 |
| `create_frontier_science-server.toml`（サーバー設定。シングルプレイはワールドの `serverconfig/`） | 牽引・質量・区間の公称電圧が不明な場合の代替値など | 走行中の全編成の質量を測り直す。接続中のプレイヤーへも送り直す |
| `config/create_train_controlling_systems-tts.toml` | 放送の音声合成 | 次の合成から新しい設定を使う |
| `config/create_frontier_science-client.toml`・`-mascon.toml` | 走行音・マスコン・HUD | すぐに反映。走行音の有効・無効の切り替えも含む |

## 機能別の文書

[サバイバルの全レシピと材料の配置図](survival-recipes.md)

| 知りたいこと | 文書 |
| --- | --- |
| 動力の有無による違い、ディーゼル・VVVF・電動機・燃料タンク | [列車の動力](train-traction.md) |
| シリコン鉱石・半導体・基板・液晶モジュール | [シリコンと電子部品](materials.md) |
| 加減速・架線・音色の選択 | [列車性能と架線](railway-performance.md) |
| Sable質量・貼付素材・組立時の性能保存 | [重量と共通給電](train-mass-and-grid.md) |
| ホーム、信号、灯火 | [番線表示器](platform-sign.md) · [進路制御器、信号機橋と進路表示機](wayside.md) · [Veilによる照り返し](veil.md) |
| 電化線路、架線の後付け、親・中継変電所 | [電化システム](power.md) · [旧設備の移行](legacy-electrification.md) · [電圧低下の見分け方](railway-power-guide.md) |
| 車上電池・回生・モニター | [蓄電池と計器](train-battery-and-monitor.md) |
| 運転HUD・マスコン・ドア・TASC・ZUIKI | [運転操作](mascon.md) |
| サーバーラック・マイクロコンピュータ・情報接続ツール・冷却 | [共通制御コンピュータ](control-computer.md) |
| 据置の液晶・情報表示・画像と動画の再生 | [液晶ディスプレイボード](lcd-display-board.md) |
| 駅グループ・番線・時刻表・乗換検索 | [旅客案内と時刻表](timetable.md) · `/crtroute 新宿 品川` |
| 路線運行の監視・間隔調整・遠隔停止 | [運行管理コンピュータ](railway-line-control.md) |
| Steam 'n' Railsのモノレール | [運行管理と線路給電](railway-monorail.md) |
| 種別・区間別の本数・単線・待避・折返し・直通・行先予約 | [物理路線・種別・区間別運行](railway-service-operation.md) |
| 曲線線路の自動カント | [自動カント](track-cant.md) |
| 速度制限と停止信号 | [速度制限標識とATS](train-protection.md) |
| 空気ブレーキの元空気とコンプレッサー | [床下コンプレッサー](train-air-brake.md) |
| 車内案内・発車標・駅名標・時刻表の方面と行先 | [駅名標](train-lcd.md#駅名標) · [列車用LCD](train-lcd.md) · [駅の発車標](train-lcd/departure-boards.md) · [時刻表の設定](train-lcd.md#時刻表での方面と行先) |
| 接近・発車メロディ、放送、車内放送、検知器 | [放送と検知器](train-announcements.md) |
| HTML画面の制作と配布 | [画面の開発](train-lcd/development.md) · [描画構成](train-lcd/architecture.md) · [Web API](train-lcd/web-api.md) · [サーバー画面](train-lcd/server-designs.md) |
| VVVF設定・走行音・試聴・利用条件 | [音響仕様](train-vvvf-synthesis.md) · [走行音・ジョイント音](train-vvvf-synthesis.md#走行音ジョイント音分岐器の通過音) · [試聴](audio/README.md) · [帰属](third-party-vvvf.md) |


## テストワールド

各ワールドの対象版とセットアップは同梱案内を参照してください。ワールドはCFS時代に作ったもので、CFS時代のIDはCRTの別名で読み替えます。

- [鉄道の比較試験](../worlds/README.md)
- [箱根登山鉄道](../worlds/hakone.md)
- [南海高野線・泉北線（堺東〜河内長野・中百舌鳥〜和泉中央）](../worlds/koya.md)
- [京浜東北・根岸線（横浜〜大船）](../worlds/negishi.md)
- [運行管理テスト（物理路線・待避・単線・配線図）](../worlds/dispatch.md)

## 計画と調査

- [鉄道の種別と区間別運行の設計・追加検証](plans/railway-services.md) · [路線運行管理の計画](plans/railway-line-control.md)
- [鉄道給電容量](research/railway-power-capacity-study.md) · [メーカー別VVVF](train-manufacturer-sound-plan.md)

## 開発・検証記録

- [山手線11両×6編成の電化移行と描画・サーバー負荷の比較](research/yamanote-native-power.md)

[鉄道・電力](archive/railway.md)。CFS時代の音響・保守の記録は [CFSの音響](https://github.com/Chemi-Create-Team/Create-Frontier-Science/blob/main/docs/archive/audio.md) と [計画・保守](https://github.com/Chemi-Create-Team/Create-Frontier-Science/blob/main/docs/archive/maintenance.md) にあります。
