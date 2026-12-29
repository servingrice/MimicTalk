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
./dev.ps1 -CheckOnly   # 環境とJavaテスト6件
./dev.ps1              # 通常ビルド
./dev.ps1 -JavaOnly    # 初回成功後、Javaやリソースのみ変更した場合
~~~

AIトーク用のJNIを変更したため、初回は ./dev.ps1 で両方のABIを再ビルドしてください。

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

RhythmTest は朝・昼・晩と開始・途中の6区分、東京とニューヨークの時刻境界、45分の区切り、連投、既読推定、記録不足時の参照順を検証します。端末では ReplyAlarm.Timer.rhythm と aiOpening を使い、直近50通の先頭が連投の途中の場合、LINEの元時刻と補間時刻が異なる場合、AIの返信が予約中の場合も確認します。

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

## Mimic Talk v5.1 の配布版

配布用IDは `io.github.servingrice.mimictalk`、Java と JNI の名前空間は `jp.local.probe` です。v4.9・v5.0 と同じ署名で更新できます。v4.8 以前とは別アプリです。開発は従来どおり `./dev.ps1` を使います。配布時は両ABIのビルド後、署名用の環境変数 `MIMIC_KEYSTORE`（鍵ファイルのパス）と `MIMIC_STORE_PASS`（パスワード）をローカルで設定して `./p2p.ps1` を実行します。署名エイリアスは `mimic-talk`。鍵がない場合は自動生成せず停止します。署名鍵とパスワードはリポジトリに含めません。
