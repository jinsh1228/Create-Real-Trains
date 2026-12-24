# 変更履歴

CFS時代（CFS 0.23.5まで）の鉄道機能の履歴は、[CFSの変更履歴](https://github.com/Chemi-Create-Team/Create-Frontier-Science/blob/main/CHANGELOG.md)を参照してください。

## 0.2.3（統合版）

- **Create Real Train（CRT）と Create: Train Controlling Systems（CTCS）を単一MOD `create_real_trains` へ統合しました。** 旧ID（`create_train_controlling_systems:*` および `createrealtrain:*`）は `LegacyIds` で自動エイリアスされます。
- **Create: Media Systems（CMS）および Create: Frontier Science（CFS）への外部依存を完全に削除しました。**
- CRT → CTCS 間のクロス Mod Mixin 13 本を廃止し、直接 Java 呼び出し・フックへ置換しました。
- **MOD名を「Create: Real Trains」（略称CRT）、IDを `create_real_trains` に変更しました。** コマンドの名前を `/crtlcd`・`/crtlcdscreens`・`/crtdispatch`・`/crtmascon` に変更（以前の `/cfs…` も利用可）。
- 画面・メッセージ・コードに残っていたCFSの表記をなくしました。

## 0.2.2

- **Create: Frontier Science（CFS）とCreate: Refinery 'n' Reactors（RnR）が不要になりました。** 必須の前提はCreateとCreate: Electro Energetics（CEE）だけです。
- **動力を載せていない列車を、Create標準の動きで運転できるようになりました。**
- 軽油のあるディーゼルエンジンだけでも、列車用LCDと列車情報モニターが点灯するようになりました。
- CFSから共通制御コンピュータ・マイクロコンピュータ・情報接続ツール・光ファイバー・液晶ディスプレイボードを取り込みました。
- シリコン鉱石を追加し、半導体・基板・液晶モジュールはCreateの工程と作業台で作れるようになりました。
- 運行操作盤で「強制発車」「発車時刻未定」などの翻訳漏れを修正しました。

## 0.2.1

- Createの曲線線路に自動カントを追加。

## 0.2.0

0.1.0〜0.1.120の変更をまとめた版です。版ごとの詳細な記録は `docs/archive/changelog-0.1.md` にあります。

- **CFSから鉄道機能を移管（0.1.0）。** 床下機器・牽引・ATS・マスコン・列車用LCD・運行管理・高性能線などを本MODが持ちます。
- **CFSの変更に追従。** 情報接続ツール、サーバーラック手動起動、CPUクラスタ等に対応。
- **運行管理。** 1台の共通制御コンピュータで複数路線を同時管理、強制発車、待避番線不足時の動作改善。
- **車両・走行。** 高電圧での加速、力行不可理由のHUD表示、元空気ダメ圧力修正、解体時の向き修正。
- **音。** ジョイント音・分岐器音・カーブ音・ブレーキ音・フランジ音を再作成、緩解音選択対応。
- **放送。** 放送設定器の種類別タブ・試聴・鳴動確認、MP3音源、ワールド音源、合成音声の前後音源、ひらがな読み上げ。
- **列車用LCD・発車標。** 南海風・JR西日本風・大阪メトロ中央線風・WESTビジョン風などの画面追加・改良。
- **設定。** ゲーム起動中の設定変更対応、列車信号受信器の廃止。
