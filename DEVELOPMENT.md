# Mimic Talk の開発を別の Windows PC で始める

対象は Windows 10 / 11 x64。新しい PC では GitHub の main から開始します。Android Studio は SDK と Java のために使います。Gradle プロジェクトではありません。

## 初回だけ

1. [Git for Windows](https://git-scm.com/download/win)、[PowerShell 7](https://github.com/PowerShell/PowerShell/releases)、[Android Studio](https://developer.android.com/studio) をインストールします。Android Studio の初回セットアップを完了します。
2. Android Studio の SDK Manager → SDK Tools で Android SDK Command-line Tools (latest) を入れます。SDK が標準外なら ANDROID_HOME、別の JDK 17 以上を使う場合は JAVA_HOME を設定します。日本語や空白のあるパスで NDK が失敗した場合は C:\Android\Sdk など短い英数字のパスを使います。
3. 次のコマンドでソースを取得します。すでに作業中のコピーがあれば、そのフォルダを開いて末尾の引き継ぎ手順を確認してください。
4. PowerShell 7 で以下を実行します。取得済みの場合は S24-Lab フォルダで最後の行だけ実行します。SDK のライセンスが表示された場合は内容を確認して判断してください。

~~~powershell
git clone https://github.com/servingrice/S24-Lab.git
cd S24-Lab
./dev.ps1 -InstallSdk
~~~

初回はネット接続が必要です。Android SDK Platform 36、Build Tools 36.0.0、NDK 28.2.13676358、CMake 3.22.1、Platform Tools を使用します。手動導入時は SDK Manager で Show Package Details を有効にします。llama.cpp b8850 は GitHub、WebRTC 150.7871.10 は Maven Central から取得します。モデルは別途端末で選択します。

## 日々の作業

~~~powershell
./dev.ps1 -CheckOnly   # 環境とJavaテスト7件
./dev.ps1              # 通常ビルド
./dev.ps1 -JavaOnly    # 初回成功後、Javaやリソースのみ変更した場合
~~~

AIトーク用のJNIを変更したため、初回は ./dev.ps1 で両方のABIを再ビルドしてください。

## 生成モデル復元の確認（v5.4）

JNIに healthy を追加したため、最初に両ABIをビルドしてください。DeviceFeaturesTest で正常・未ロード・推論失敗・再試行の上限・キャンセルを確認します。使い捨てエミュレーターで GGUF を選択し、ホームに戻って検証用プロセスを adb shell am kill jp.local.probe.nextcheck で終了後、最近使ったアプリから復帰して自動復元を確認します。明示的な解放後は自動復元されません。プロセス終了前の未完了の推論そのものは復元対象外です。

## v5.3 の方言判定と標準語の確認

AdaptiveTest で方言なし・証拠不足・地域の混在・十分な根拠がある場合と、再生成時の指示を検証します。DeviceFeaturesTest は同じ架空の履歴を20通と40通で読み、相手の発言だけから標準語と関西系の判定が切り替わることを確認します。判定は学習済みの統計から生成時に行うため、既存の履歴の再取り込みは不要です。

## v5.2 の検証

通常ビルド後、使い捨てのエミュレーターで次を実行します。シリアル番号は adb devices の結果に合わせてください。実機は対象外です。

~~~powershell
./test-device.ps1 -Serial emulator-5562
~~~

- test-device.ps1 はビルド済みの dex と両ABIのライブラリを使います。テスト専用の別ID jp.local.probe.nextcheck にだけ DeviceFeaturesTest を追加し、架空のLINE履歴120通を作ります。専用アプリの学習設定とテスト用トークを変更します。通常の開発版や配布版にはテスト用のActivityを含めません。
- 元の履歴と再取り込み、ミミックと本人招待用の2種類のコピー、名前・順序・方向、過去の行のキュー隔離、各学習通数と時刻の集計、方言、生成前の予約と連投、期限超過を確認します。本人を招待するテストではローカルの部屋を作るだけで接続しません。
- モデルを使う検証では設定画面から生成用GGUFと検索用GGUFを選び、LINE履歴を開き「履歴を引き継いで新規トーク」からミミックを選びます。「学習する履歴」を変更し、学習件数と口調マニュアル、会話ペア、方言の傾向を確認します。端末内にある元の履歴の件数は変わりません。
- 計算は Mirror.Job が先に時刻を決め、Lab.beforeBatch が残り時間とモデル別の移動平均から負荷を見積もります。probe.cpp は実際のスレッド数を調整し、生成中に最長300ミリ秒ずつ休みます。完了済みの返信は ReplyAlarm が表示します。計算を中断しても予定時刻は引き直しません。
- 即レスモードの設定は models の instantReplies に保存します。Lab.beforeBatch では即レスの返信だけ速度調整を省略します。通常の停止・復帰処理は共通です。DeviceFeaturesTest で即時既読、連投、生成中・予約中のオン切り替え、オフ復帰、自発的な発信予約の独立を確認します。画面では設定をオンにして再起動し、設定の保持と、長い返信間隔のある架空の履歴でも生成後すぐに返信が届くことを確認します。
- 即レスモードの確認結果　Javaテスト7種類と検証専用APKの端末内テストが成功しました。x86_64エミュレーターでスイッチの初期値オフとオンの再起動後の保持を確認。Qwen3 0.6B と検索用モデルで、通常の返信予定が60秒の架空履歴に対して、送信操作から約26秒後の画面確認で返信が表示されていました。画面の確認間隔と生成時間を含む単発の計測で、生成終了後の遅延を測った値ではありません。
- バックグラウンド計算を切り替えて、生成中にホーム移動、消灯、ロック解除と省電力モードの変更を試します。ComputeLifecycle が停止を指示すると、ネイティブ側は演算中のグラフを中断し、待機中はスリープします。復帰後に中断した推論だけをやり直します。ユーザーによるキャンセルは待機も解除します。強制停止でプロセスが失われると未完成の入力は再送が必要です。GGUFのファイル読み込みや既に生成済みの返信予約はこの停止設定の対象外です。

### 検証記録と引き継ぎ

- v5.1（5f22137）を基に即レスモード、推論速度調整、バックグラウンド設定、LINE履歴の引き継ぎ、方言の集計、学習量の変更を実装しました。v5.2 の versionCode は16です。
- 通常ビルド、Javaテスト7種類、test_signal.py、test_mail.py、test_relay.py、test-device.ps1 が成功しました。開発版APKは jp.local.probe.dev、起動先は jp.local.probe.Main。arm64-v8a と x86_64 が含まれ、v3署名と16KBアラインメントを確認しました。
- 検証専用の x86_64 エミュレーターで、Qwen3 0.6B Q8_0 と Qwen3-Embedding 0.6B Q8_0、架空の2人の交互発言を使用。設定の再起動後の保持、引き継ぎ画面の発言者と順序、20通から100通への変更で会話ペアが10組から50組に増えることを確認しました。方言の集計で「関西系の表現の可能性」「ほんま・やで」を確認しました。
- 計測用の別ビルドで、CPU上限2スレッドに対して1スレッドと最大300ミリ秒の間隔、消灯中および省電力モードでのバックグラウンド停止と復帰を確認しました。架空データの返信予定は送信から60秒、既読は15秒でした。推論にかかる消費電力の実測値ではありません。
- 生成時の話者ラベルと、時刻などが変わった際に古い例文を数字ごと再利用する問題を回帰テストに追加しました。最終の100通設定では新しい時刻が返信に反映されました。小型モデルが「友達、」と呼びかけるなど、表現の不自然さは残ります。
- 次の確認候補は S24 での消費電力と大型GGUFの速度、本人招待後の別端末との実通信、実際のLINE共有経由での継続、方言の地域ごとの再現性です。実機の既存アプリや履歴を上書きせず、同意のない個人データを使用しないでください。

## AIトークの検証

1. 生成用の Qwen3 1.7B と検索用の [Qwen3-Embedding-0.6B-Q8_0.gguf](https://huggingface.co/Qwen/Qwen3-Embedding-0.6B-GGUF) を端末に保存します。どちらもAPKには含めません。下記の開発版をインストールし、ホームで2つのファイルを登録してください。
2. 架空のLINE履歴を共有し、配役を確認します。AI画面で初回学習が完了したら「学習内容」で件数・口調・会話ペアを確認します。同じ履歴と配役で開き直してマニュアルが再利用されることを確認します。
3. 履歴にある質問と別の話題をそれぞれ送り、返信後に「学習内容」の直近の検索件数を確認します。検索用は512トークンまでの末尾を使用し、最終トークンの埋め込みを取得します。コサイン類似度0.6以上の上位3件を候補にし、入力上限を超えたら古い会話、低い順位の例の順で減らします。
4. 生成と検索は同じワーカーで順番に実行します。固定プロンプトと動的な会話の完全一致する先頭部分だけを再利用します。履歴とモデルの変更時にはマニュアルを再作成し、同じ検索モデルで作成済みの同じ発言のベクトルは再利用できます。保存先は相手別の voice_profile と voice_pairs、取り込み時刻は line_clock です。voice_names にユーザー表示名、あだ名候補、手動指定の2項目を保存します。取り込み直すときは手動指定を維持します。部屋の削除で4表の該当データも消えます。

出力は Mimic-Talk-dev.apk。USBデバッグを許可した端末で試す場合は以下を実行します。

~~~powershell
. ./toolchain.ps1
adb devices
adb install -r ./Mimic-Talk-dev.apk
~~~

複数台ある場合は adb -s 端末ID install -r ./Mimic-Talk-dev.apk を使います。開発版 Mimic Talk Dev は jp.local.probe.dev です。配布版の履歴、設定、モデルへのアクセス権は引き継ぎません。LINEの共有先でも Dev を選んでください。配布版の削除は不要です。dev.jks は再ビルドにも必要なローカルテスト鍵です。公開や配布には使わないでください。

RhythmTest は朝・昼・晩と開始・途中の6区分、東京とニューヨークの時刻境界、45分の区切り、連投、既読推定、記録不足時の参照順を検証します。端末では ReplyAlarm.Timer.rhythm と aiOpening を使い、選択した学習範囲の先頭が連投の途中の場合、LINEの元時刻と補間時刻が異なる場合、AIの返信が予約中の場合も確認します。

生成モデルは GGUF のアーキテクチャから判別します。ChatFormat.java で Qwen3 と Swallow、Gemma 4、LLM-jp のターン形式を切り替えます。システム指示に生の集計値や分析文が入らないこと、絵文字と笑いの判定が20通中1通と21通中1通で変わることを PersonaTest で確認します。AddressTerms.java の動的候補、5回の閾値、語の境界、手動指定と解除、各テンプレートに渡す本文の150文字制限も確認します。口調の保存形式を変更したら Mirror.signature の版を更新してください。

## 開発の引き継ぎ

Codex では復元した S24-Lab をプロジェクトとして開きます。起動は Main.java、設定は SettingsScreen.java、共通UIは LabScreen.java と Glyph.java、アイコンは RoomIcon.java、トークは Talk.java、LINE共有は LineShare.java と LineImport.java、履歴解析は LineHistory.java、会話のタイミングは Rhythm.java と Conversation.java、推論は InferService.java と probe.cpp、Termux は signal_server.py です。Javaファイルを追加したら p2p.ps1 の javac の対象も更新します。サーバーのテストには別途 Python 3 を使います。

~~~powershell
git status
git fetch origin
git log --oneline -3
~~~

新しいクローンでは main に開発環境が含まれます。[AGENTS.md](AGENTS.md) に各機能の経緯とテスト項目があります。開発を別PCに渡すときは、対象の変更だけをコミットし、GitHub への書き込み権限のあるアカウントで作業ブランチを push します。移動先では同じブランチを開き、未保存の変更がないことを確認して git pull --ff-only で同期します。

旧移行パックの dev/windows は main と別履歴です。作業中の変更を保存したうえで git fetch origin を実行し、git diff HEAD origin/main で差分を確認してください。独自の変更がなければ git switch main で main に移り、git pull --ff-only で更新できます。独自の変更は別ブランチに残し、必要なコミットだけを新しい main から分岐したブランチに取り込みます。秘密鍵、実トーク履歴、招待コードは追加しないでください。

## QR招待

p2p.ps1 は初回に Maven Central から ZXing Core 3.5.3 を取得し、ビルドごとに SHA-256 を照合します。ライセンスは assets/zxing-license.txt に同梱しています。InviteQrTest.java は端末上で合成画像を4方向に回転し、各招待形式と無関係なURLの拒否を検証します。実機2台ではカメラ許可と拒否、作成直後の表示、再表示、読み取り、参加前のキャンセル、手入力、既存のトークの再接続も確認してください。

## タブのスワイプ確認

開発版でトーク一覧を開き、画面中央から左へスワイプして設定、設定から右へスワイプしてトーク一覧に戻ることを2往復確認します。画面の端はAndroidの戻る操作が優先される場合があります。以下の操作も確認します。

- 一覧で右、設定で左への操作、短いドラッグ、縦スクロールでは画面が切り替わらない。
- ドラッグ中はヘッダーを固定し、隣の画面が指と一緒に動くこと、途中で指を戻すと元のページに戻ることを確認します。
- 「トークを追加」の上から左にスワイプしても追加ダイアログは開かない。タップでは従来どおり開く。
- 設定の入力欄内と個別トークでは左右のスワイプでタブが変わらない。上部のタブをタップしても往復できる。

## 受信通知と追いメッセージの検証

`./dev.ps1 -JavaOnly` の ConversationTest で返信が必要なケースと見送りのケースを確認します。`./test-device.ps1 -Serial emulator-5562`（起動中の検証用エミュレーターの番号に変更）では架空の履歴を使い、発信候補の選択結果を固定して、通常の連投が届くまでの保留、即レス切替、時間経過、送信・発信オフによる取消、期限切れ、重複防止、通知の公開範囲を確認します。2時間の実時間待機は行わず検証専用DBの予定を動かします。

任意で、小型Qwenを使った文面選択とAndroidの通知欄への反映も確認できます。検証専用APKをインストールした使い捨てのAVDだけで、次を実行します。ログで今回の `run` の `PASS Qwen local selection and posted message` を確認してください。

```powershell
$serial = 'emulator-5562'
$run = [guid]::NewGuid().ToString('N')
adb -s $serial shell pm grant jp.local.probe.nextcheck android.permission.POST_NOTIFICATIONS
adb -s $serial push ../Qwen3-0.6B-Q8_0.gguf /sdcard/Android/data/jp.local.probe.nextcheck/files/choice.gguf
adb -s $serial shell am force-stop jp.local.probe.nextcheck
adb -s $serial shell am start -W -n jp.local.probe.nextcheck/jp.local.probe.DeviceFeaturesTest --es run $run --ez followModel true
adb -s $serial logcat -s MTCheck
```

## Mimic Talk v5.5 の配布版（versionCode 19）

配布用IDは `io.github.servingrice.mimictalk`、Java と JNI の名前空間は `jp.local.probe` です。v4.9・v5.0・v5.1・v5.2・v5.3・v5.4 と同じ署名で更新できます。v4.8 以前とは別アプリです。開発は従来どおり `./dev.ps1` を使います。配布時は両ABIのビルド後、署名用の環境変数 `MIMIC_KEYSTORE`（鍵ファイルのパス）と `MIMIC_STORE_PASS`（パスワード）をローカルで設定して `./p2p.ps1` を実行します。署名エイリアスは `mimic-talk`。鍵がない場合は自動生成せず停止します。署名鍵とパスワードはリポジトリに含めません。
