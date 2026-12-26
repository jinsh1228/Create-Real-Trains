# 番線表示器

![標準・日暮里・東京・東海・岡山・原田の6種を同じ場所で比較](images/power-designs.png)

[ホームでの設置例](images/power-platform.png) · [番線・路線色・方面とデザインの編集画面](images/power-platform-edit.png)

屋根や梁の下で、横に3ブロック分の空間を空けて中央に `create_real_trains:platform_sign` を置きます。設置と操作の判定は中央の1ブロックです。両面に同じ案内を表示します。

1. 中央を空手で右クリックして番線表示器を開きます。
2. 右上の `<` と `>` で好きなデザインに切り替えます。プレビューはすぐに変わります。番線とラインカラーを入力します。色は `80C241` または `#80C241` の形式です。
3. 路線名と方面を日本語と英語で入力します。路線名は片方だけでも使えます。方面は空欄にもできます。
4. プレビューで番線と色を確認し、「完了」で保存します。同時に別の人が更新していた場合は、開き直します。

番線は5文字、路線名は各48文字、方面は各80文字まで入力できます。案内は80ティックごとに主表示の言語が入れ替わり、もう片方も小さく併記されます。車両ダイヤとの紐付けは不要です。

## 選べるデザインと参考写真

| デザイン | モデルに反映した特徴 | 設置時の `design` |
| --- | --- | --- |
| 標準・縦帯 | [蒲田駅の吊り金具と黒い筐体](https://ameblo.jp/1954nonaka/entry-12521392613.html)を参考に、左番線と案内の間に縦帯を置いた初期デザイン | `classic` |
| 日暮里・全面色 | [JR東日本・日暮里駅11番線](https://travelpudding.hatenadiary.jp/entry/2019/05/15/081227)の全面カラー、左側の大きな数字、左揃えの日英案内 | `nippori` |
| 東京・中央帯 | [JR東日本・東京駅4番線](https://dailyportalz.jp/kiji/171201201347)の黒い薄型筐体。中央の帯を挟んで左に方面、右に路線名と番線 | `tokyo` |
| 東海・枠付き | [JR東海・浜松・豊橋方面の1番線](https://note.com/hawks_vortis1/n/n434b9d3f6902)の横長白地と枠付き数字。ゲームでは路線名と細い色線も表示 | `tokai` |
| 岡山・島式 | [JR西日本・岡山駅の2・1番のりば](https://kansai-jruser.com/archives/51971504.html)の両端の番線・色帯と「のりば / Track No.」の小見出し | `okayama` |
| 原田・のりば案内 | [JR九州・原田駅の案内板](https://ameblo.jp/pjkeesofni/entry-12618189173.html)の黒い見出しと白地の案内。1番線分の枠に編集 | `haruda` |

「岡山・島式」で番線欄に `2/1` と入れると、正面から見て左が2番、右が1番です。裏面から見ると左右が入れ替わり、同じ線路を指します。両側で同じ路線・方面を案内するホーム向けです。番線を1つだけ入力すると右側まで案内が広がります。

デザインはブロックの状態として保存されます。古い設置データは「標準・縦帯」で表示されます。各デザインの寸法と文字はMinecraftの設置幅に合わせています。共通の環境ステッカーは上枠に付いています。

## クラフト

上段は左右に鉄板、中段は左右に黒色の染料と中央にLCD表示板、下段は左右に鉄板と中央に輝くイカスミを置きます。

## 撮影用の設置例

1行ずつ実行してください。各例は同じ場所の表示器を入れ替えます。南から見たときに正面になります。

```mcfunction
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=classic]{Platform:"1",Color:8438337,RouteJa:"山手線",RouteEn:"Yamanote Line",DirectionJa:"新宿方面",DirectionEn:"for Shinjuku"}
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=nippori]{Platform:"11",Color:8438337,RouteJa:"山手線",RouteEn:"Yamanote Line",DirectionJa:"池袋・新宿・渋谷方面",DirectionEn:"for Ikebukuro, Shinjuku & Shibuya"}
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=tokyo]{Platform:"4",Color:8438337,RouteJa:"山手線",RouteEn:"Yamanote Line",DirectionJa:"上野・池袋方面",DirectionEn:"for Ueno & Ikebukuro"}
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=tokai]{Platform:"1",Color:16155648,RouteJa:"東海道線",RouteEn:"Tokaido Line",DirectionJa:"浜松・豊橋方面",DirectionEn:"for Hamamatsu, Toyohashi"}
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=okayama]{Platform:"2/1",Color:15829813,RouteJa:"山陽線",RouteEn:"Sanyo Line",DirectionJa:"倉敷・福山方面",DirectionEn:"for Kurashiki, Fukuyama"}
/setblock ~ ~3 ~ create_real_trains:platform_sign[facing=south,design=haruda]{Platform:"0",Color:2858341,RouteJa:"原田線",RouteEn:"Haruda Line",DirectionJa:"桂川方面",DirectionEn:"for Keisen"}
```
