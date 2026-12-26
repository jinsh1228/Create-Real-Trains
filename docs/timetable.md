# CRTの運行ダイヤと乗換検索

0.2.7から、運行管理コンピュータ、在線モニタ、駅の発車標、車内LCD、放送はCRTの共通時刻表を使います。Createのスケジュールが走行の基礎です。従来の時刻表のままでも動きます。駅ごとに定刻を設定すると、発車待ちと惰行が加わります。

## 乗るとき

「乗換案内端末」を空中で右クリックし、チャットを開きます。手元に端末がなければ `/crtroute` でも開けます。駅名をクリックして出発駅、到着駅の順に選びます。駅が多い場合は ◀ ▶ でページを移動します。結果の「再検索」で最新の予測を取得でき、「逆方向を検索」で帰りの経路を探せます。`/crtroute 新宿` なら新宿発の到着駅選択から始まります。

`/crtroute 新宿 品川` で、現在の予測から最も早く到着できる列車と乗換駅を表示します。駅名と駅グループ名が使えます。空白を含む名前は `/crtroute "West Yard" Midtown` のように引用してください。乗換時間の初期値は30秒で、`/crtroute 新宿 品川 60` にすると1分以上の乗換時間を確保します。乗り通す場合は不要です。

検索は一般プレイヤーも使えます。別の線路網の同名駅、非公開の駅、回送区間を使って乗り換えることはできません。対象は現在の運行予定です。登録のない将来の増発や、さらに先の周回までは推測しません。

## 運行を設定するとき

以下の管理コマンドは権限レベル2以上で実行できます。日本語の名前はダブルクォートで囲みます。色は6桁のRGBです。

```text
/crttime line "環状線" 80C342
/crttime category "快速" E86C28
/crttime platform "星見台" "星見台1番線" "1"
/crttime platform "星見台" "星見台2番線" "2"
/crttime list
```

`platform` の順は駅のグループ名、Createの駅名、番線です。同じグループに複数の駅ブロックを登録すると、発車標で番線を絞り込めます。グループを変更したホームは元のグループから外れます。

一覧の編成を選ぶと、[時刻表] で所定着発と到着予測を確認できます。[割当] と [定刻設定] は編成のUUIDを入れたコマンドをチャット欄に用意します。UUIDをクリックしてコピーすることもできます。

`list` で確認した編成のUUIDを以下の `<UUID>` に入れます。路線、種別、行先にはそれぞれ `-` で指定なしを選べます。スケジュールの営業区間指示を使うと、途中駅から路線や種別を変えられます。この指示は編成の既定値に優先します。

```text
/crttime assign <UUID> "環状線" "快速" "星見台"
/crttime show <UUID>
```

## 駅ごとの着発時刻

`show` の先頭にある数字は、Createのスケジュール上の命令番号です。途中に方向や営業区間の指示があれば飛び番になります。同じ駅に何度も停まる場合も、命令番号で区別します。

```text
/crttime plan <UUID> 30 600 0:0:20 1:180:210 2:360:380
/crttime clear <UUID>
```

最初の行は実行の30秒後を起点にして、600秒ごとに繰り返す設定です。各駅は `命令番号:到着秒:出発秒` の順で、時刻は起点からの経過秒です。周回間隔を0にすると単発です。編成が実際に周回するには、Create側の循環スケジュールも必要です。2行目は定刻指定を解除します。

| 命令番号 | 到着 | 出発 |
| --- | ---: | ---: |
| 0 | 起点 | 20秒後 |
| 1 | 3分後 | 3分30秒後 |
| 2 | 6分後 | 6分20秒後 |

運転制御の1秒は20サーバーtickです。画面の時計はMinecraftのワールド時刻で、昼夜の時刻を変更しても発車待ちの経過秒数は変わりません。TPSが下がると現実の経過時間は長くなります。

- 自動運転中は戸閉、放送、ブレーキ緩解の時間を見込んで出発準備を始めます。所定時刻前には発車しません。信号待ちや接続待ちなど、他の発車条件は引き続き有効です。
- 時刻に余裕がある区間で力行をやめて惰行し、余裕が減れば再び力行します。速度制限、信号、前の列車との間隔が優先されます。
- 予測は所要時間の実測、現在位置、速度、残距離を使います。初回は編成の加速性能と駅間の距離から所要時間を見積もります。経路の長さがわからなければ駅間の直線距離を使い、駅の座標もわからない場合は仮に30秒とします。カーブが多い区間では初回の誤差が大きくなります。
- 所定時刻を設定した命令の停車駅が変わった場合、以前の定刻は適用されません。変更後に `show` を確認して `plan` を登録し直してください。

## 運行操作盤での確認

列車を選ぶと時刻指定のある駅について所定着発と遅れを表示します。停車中はその駅、走行中は次の駅を表示します。先行列車や信号の都合で止まっている場合と、定刻を待っている場合を区別できます。時計欄の時刻はワールド時刻、遅れの秒数はサーバー20 tickを1秒とした値です。

「強制発車」を押すと、通常の停車時間や運転間隔の待ちを省きます。定刻前は発車せず、信号待ちや戸閉などの条件も残ります。

![次駅まで惰行する列車の所定着発と運転状態](images/dispatch-coasting.png)

![停車中の列車の定刻発車待ちと残り時間](images/dispatch-booked.png)

[山手線6編成の実走と64編成の検索試験](research/yamanote-timetable.md)

## 既存のワールド

バックアップを取り、コピーで確認してください。両側のMODを更新して旧NavigatorとDragonLibを外します。他のMODがDragonLibを必要とする場合は残してください。

旧MODを外したときは、所持していた携帯ナビをCRTの「乗換案内端末」として読み替えます。新しく作る場合は[作業台での作り方](survival-recipes.md#液晶と案内表示)を参照してください。

初回の読み込みで旧設定から路線、種別、駅グループ、番線、非表示の指定を引き継ぎます。駅と路線のUUIDを維持します。旧設定ファイルは書き換えません。再取り込みは `/crttime import` で行えます。編成内の旧命令は読み込み時にCRTの営業区間、優先行先、遅延リセット、動的待機、運転間隔の各命令に置き換えます。保存後に旧版へ戻す場合はバックアップを使用してください。

新しい設定はワールドの `data/crt_timetable.dat` に保存されます。以下は旧Navigatorの1.21.1版 beta-0.10.0-C6で確認した互換機能です。

### 以前の検索履歴と所要時間

乗換案内端末の **以前の検索履歴** または `/crthistory` を開き、駅の組み合わせを押すと今の時刻表で再検索します。★はピン留めした組み合わせです。出発駅と到着駅が現在も公開されている場合だけ候補にします。本人の `data/crn_usersettings_<UUID>.nbt` の `RecentSearchQueries` を読みます。検索時の列車や時刻を記録した `SavedRoutes`、経由条件などの専用設定は原本に残ります。

過去の区間所要時間は `data/createrailwaysnavigator_train_data.nbt` から読みます。列車UUID、連続する停車指示の番号、前後の駅名が一致し、実際の停車記録がある区間に限り、旧版の走行時間を予測の初期値に使います。Createが同じ区間を計測済みなら、そちらを優先します。古い発車時刻、遅れ、運転状態、引退した編成は復元しません。履歴と所要時間は起動中だけ参照するため、これらのファイルもバックアップに含めてください。

### 設置済みの駅設備

旧MODを外すと表示器7種類、駅時計、乗換案内の書見台、経路設定用アンカーをCRTの互換ブロックとして読み込みます。新規に作る設備は[発車標](train-lcd/departure-boards.md)を使ってください。

- **表示器** は駅名の絞り込みが現在のCreateの公開駅名と一致すると、直近の発車時刻・種別・行先を表示します。設定し直すには金床で紙にCreateの駅名を付けて表示器を右クリックします。複数駅に一致する名前、独自レイアウト、車上用の画面などは自動で推定しません。各ブロックを単独の小型表示器として扱い、旧設定は保存データに保管します。
- **駅時計** はワールド時刻を表示します。**書見台** を右クリックすると乗換検索が開きます。
- **経路設定用アンカー** はCreateの経路検索時に、その線路を通る候補のコストを増やします。通行できる線路と実際の距離は変わりません。再設置するときは先に線路を右クリックしてください。

アンカーの上下の面をレンチで操作すると、追加コストを0～1,000まで10刻みで調整できます。既定値は50です。側面の貨物フィルターが空なら全列車に適用し、指定すると一致する積荷がある列車に限ります。上下のレッドストーン入力の強い方に応じてコストを下げ、強度15で加算を止めます。強度3なら設定値の80%です。コンパレーターで加算量を、側面の信号で対象列車の通過を確認できます。

Createの更新などで経路コスト計算の対応箇所が確認できない場合、サーバーは警告を記録して通常の経路選択を続けます。この場合もアンカー本体と設定は保持します。

### Importing earlier worlds

Work on a backup. With Navigator removed, CRT reads the old handset, seven display variants, station clocks, guide lecterns and penalty anchors. Right-click a display with paper renamed to a public Create station to show its next departure. Displays use a compact native layout per block and keep their old settings.

Penalty anchors increase Create's route cost for matching cargo. An empty filter covers all trains. Adjust the cost with a wrench on top or below. A redstone input of 15 from above or below removes the extra cost. If the installed Create version lacks the expected route calculation, CRT logs a warning and keeps normal pathfinding.

Use `/crthistory` to run a previous search against live departures. Only your own searches between current public stations appear. Keep the original files in the world's `data` folder. CRT reads them without changing them and uses measured running times only for matching trains and adjacent stops when Create lacks a newer result. Saved itineraries and absolute predictions remain in the originals.
