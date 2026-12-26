# 信号機橋と信号機

![信号機橋と名称標、進路表示機、確認標](images/power-wayside.png)

![左から出発用、場内用、標準、多進路用、入換用](images/power-routes.png)

クリエイティブタブの「信号機橋（支柱）」を積み、柱の間を「信号機橋（横梁）」でつなぎます。線路を正面から見て横に梁を渡すときは線路に沿って立ち、すべて同じ方向を向いて設置します。横梁の下には上から順に名称標、灯器、進路表示機、ATS-P確認標を取り付けられます。各部品を単体で設置しても構いません。

## 信号と進路を設定する

- 灯器の真後ろの隣接マスに Create の信号機があれば、その赤・黄・緑を読みます。接続無効のときは停止表示です。列車の進入制御は引き続き Create の信号機が担当します。
- 真後ろに信号機がない場合、灯器の隣接マスから受けたレッドストーン強度で現示を選びます。例として、後ろのレッドストーンブロックで進行、撤去で停止にできます。更新周期は最大4ゲームティックです。
- 金床で名札に「東4二場」「14一場 東2」などと付け、名称標を右クリックすると縦書きで表示します。半角空白で右列と左列を分けます。最大12文字です。
- 同様に進路表示機を「14」「東2」「←」「↑」「→」などの名札で設定します。矢印はT字形の灯火で示します。「←|↑|→|14」のように区切ると、表示機自体のレッドストーン強度1、2、3、4で進路が切り替わります。強度0では先頭、候補数を超えると末尾を選びます。名札は再利用でき、未記入の名札で初期表示に戻せます。
- 直上の灯器が停止中、または灯器が逆向きのときは進路が消灯します。灯器を設置しない場合は進路表示機への入力があるときだけ点灯します。進路の選択は分岐器の制御と同じ回路につなげてください。
- ATS-P確認標は固定の確認表示です。信号の光は標準描画で発光し、対応するVeil環境ではレンズ前方も照らします。

| 入力 | 三現示 | 四現示・減速形 | 五現示 | 入換 |
| --- | --- | --- | --- | --- |
| 0 | 赤 | 赤 | 赤 | 白・水平 |
| 1〜3 | 赤 | 赤 | 黄黄 | 白・水平 |
| 4〜7 | 黄 | 黄 | 黄 | 白・水平 |
| 8〜11 | 黄 | 黄緑 | 黄緑 | 白・水平 |
| 12〜15 | 緑 | 緑 | 緑 | 白・斜め |

入換信号機は下側にも識別灯が付きます。レッドストーンの強度区分はゲーム用です。

## JRの写真を参考にした進路表示機

既存の `route_indicator` は従来どおり使用できます。専用形はこの表示機を材料にして作成します。金床で名札を改名してから表示機を右クリックしてください。名札の縦棒 `|` は候補の区切りです。表示機への入力強度を 1、2、3 と変えると候補を順番に選べます。真上の灯器の現示と、表示機の進路選択は別回路にしてください。

| 種類 | ブロックID | 名札の例 | 表示 |
| --- | --- | --- | --- |
| 出発用・T形 | `route_departure` | `←|↑|→` | 中央の縦2灯に左または右の1灯を追加。左右の下には空間がある吊り枠 |
| 場内用・9灯形 | `route_home` | `左|直|右` | 3×3の灯列。中央は縦3灯、左右は上辺と反対側の縦列の5灯で曲がる方向を表示 |
| 多進路用 | `route_matrix` | `1|14|Y2` | 遮光ひさしの下に5×9の数字灯を2組配置。1桁なら右詰め。文字を含む表示はゲームのフォントを使用 |
| 入換用 | `route_shunt` | `33LK:1|2|7` | 左下の白文字が識別符号、右側が行先の数字灯。停止時は白文字だけ残る |

T形と9灯形は、左に `←`・`左`・`L`・`1`、中央に `↑`・`中`・`直`・`C`・`2`、右に `→`・`右`・`R`・`3` を使えます。名札を指定しなければ中央です。認識できない文字は点灯しません。入換用の半角コロンより前は固定表示です。識別符号が不要なら `1|2|7` のように候補だけ指定できます。

### 外観の根拠

- [JR北海道・札幌駅の出発信号機の写真](https://commons.wikimedia.org/wiki/File:Rail-routeindicator.jpg)では、主灯の下に金属の角枠があり、進路が左へ開いたとき中央上下と左が点灯しています。
- [横浜線の実物写真一覧](https://hamasen.main.jp/05/signal/index.html)の番号131・132と[町田駅の写真](https://hamasen.main.jp/05/signal/s4-05_tm.jpg)、[反対側へ開通した写真](https://hamasen.main.jp/05/signal/s05_tm.jpg)で、9灯形の上辺と両側の縦列の関係を確認しました。
- [横浜線の入換信号機の写真](https://hamasen.main.jp/05/signal/s4-16.jpg)を参考に、識別標識の下にある奥行きのある箱、左下の機器番号、右寄せの灯列を再現しました。[線路表示式入換標識の実物写真](https://hamasen.main.jp/05/signal/s4-09.jpg)の深いひさしも参考にしています。
- [横浜線の信号機・標識の点灯図](https://hamasen.main.jp/05/signal/index4.html)を参照して、場内用と多進路用の灯列を描き分けました。数字の字形と寸法はブロック内での視認性に合わせて調整しています。

### 4機種の比較撮影

次節の検証用ワールドで、支柱と横梁を置いたところから実行できます。座標は X=2〜8、Y=67〜68、Z=0〜1 を使用します。北側から南を見ると向かって左から入換用、多進路用、場内用、出発用の順です。

```mcfunction
/setblock 2 69 0 create_real_trains:signal_name{Label:"一出"}
/setblock 2 68 0 create_real_trains:signal_4
/setblock 2 67 0 create_real_trains:route_departure{Label:"←"}
/setblock 4 69 0 create_real_trains:signal_name{Label:"二場"}
/setblock 4 68 0 create_real_trains:signal_5
/setblock 4 67 0 create_real_trains:route_home{Label:"→"}
/setblock 6 69 0 create_real_trains:signal_name{Label:"東4出"}
/setblock 6 68 0 create_real_trains:signal_3
/setblock 6 67 0 create_real_trains:route_matrix{Label:"14"}
/setblock 8 69 0 create_real_trains:signal_name{Label:"33入"}
/setblock 8 68 0 create_real_trains:shunting_signal
/setblock 8 67 0 create_real_trains:route_shunt{Label:"33LK:7"}
/setblock 2 68 1 minecraft:redstone_block
/setblock 4 68 1 minecraft:redstone_block
/setblock 6 68 1 minecraft:redstone_block
/setblock 8 68 1 minecraft:redstone_block
/tp @s 5.5 66 -6 0 0
```

## 資料撮影用の配置例

検証用フラットワールドの空き地で実行します。次のコマンドは座標 X=0〜10、Y=63〜70、Z=0〜1 の一部を上書きします。北側から南に向けて撮る構成です。

```mcfunction
/fill 0 63 0 0 69 0 create_real_trains:signal_mast
/fill 10 63 0 10 69 0 create_real_trains:signal_mast
/fill 0 70 0 10 70 0 create_real_trains:signal_bridge
/setblock 3 69 0 create_real_trains:signal_name{Label:"東4二場"}
/setblock 3 68 0 create_real_trains:signal_5
/setblock 3 67 0 create_real_trains:route_indicator{Label:"14"}
/setblock 3 66 0 create_real_trains:ats_p_confirmation
/setblock 3 68 1 minecraft:redstone_block
/setblock 7 69 0 create_real_trains:signal_name{Label:"14一場 東2"}
/setblock 7 68 0 create_real_trains:signal_3
/setblock 7 67 0 create_real_trains:route_indicator{Label:"→"}
/setblock 7 66 0 create_real_trains:ats_p_confirmation
/setblock 5 65 0 create_real_trains:shunting_signal
/setblock 5 65 1 minecraft:redstone_block
/tp @s 5.5 66 -9 0 -5
```

## 外観と現示の資料

[札幌駅の出発信号機とT形進路表示機の写真](https://commons.wikimedia.org/wiki/File:Rail-routeindicator.jpg)から黒い背板、ひさし、白文字の名称標と下部表示機の配置を参照しました。四灯式の配列は[トミーテックの減速形](https://www.tomytec.co.jp/tomix/products/n/5571.html)、五灯式は[五灯式信号の解説写真](https://bestcarweb.jp/images/446321)を参考にしました。[入換信号機の製品説明](https://www.t-solinx.co.jp/product/02-tetsudo-field/02_002/)には電球色LEDと識別標識灯の説明があります。モデルはすべて独自に組み立てたもので、写真の同梱はありません。
