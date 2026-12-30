# Mimic Talk の開発を引き継ぐときに

このファイルはリポジトリ全体を対象とする。利用手順と通信の制約は [README.md](README.md)、Windows のセットアップは [DEVELOPMENT.md](DEVELOPMENT.md) を参照。以下は v4.8 時点の仕様と、その後に追加した開発環境の記録。変更時には実装、テスト、該当する説明を一緒に更新する。

## 最初の確認

- リポジトリのルートで git status -sb と git log -3 --oneline を確認する。別PCの未公開作業やローカル変更を上書きしない。
- Windows 10 / 11 x64、PowerShell 7 を使用する。Android Studio は SDK と JBR の導入用。ビルドは PowerShell、CMake、Android Build Tools で行う。
- 初回は ./dev.ps1 -InstallSdk、環境と単体テストだけなら ./dev.ps1 -CheckOnly、通常は ./dev.ps1。初回成功後の Java・リソースのみの変更なら ./dev.ps1 -JavaOnly も使える。
- 開発用は Mimic-Talk-dev.apk（jp.local.probe.dev）。配布版（io.github.servingrice.mimictalk）と共存し、履歴とモデルのアクセス権は別。配布版を削除したり開発鍵で上書きしたりしない。

## 経緯

Galaxy S24 で LLM-jp-4 を端末内実行する検証から始まった。モデル選択、生成速度、バックグラウンド推論、完了通知、エミュレーター対応を進め、本人と話す通信機能と、履歴を参考にするローカルAIを追加した。

| 版 | 主な変更 |
| --- | --- |
| v4.0 | LAN 内の WebRTC 直接通信、Termux シグナリング、本人と端末内AIの切り替え |
| v4.1 | モバイル回線など別ネットワーク間向けの暗号化 HTTPS 中継 |
| v4.2 | Termux 再起動後に変更された接続先を探し、同じ部屋で再接続 |
| v4.3 | オフライン配信、暗号文の一時保管、受信確認 |
| v4.4 | 画面に表示した本人メッセージの既読同期 |
| v4.5 | 相手ごとの既読・返信間隔の記録とAIの表示予約 |
| v4.6 | 会話の終了、AIからの話しかけ、双方の連投への対応 |
| v4.7 | LINE のテキスト履歴から読み取り専用の履歴とAIトークを作成 |
| v4.8 | LINE の「トーク履歴を送信」から Android の共有先として直接受け付ける |
| v4.9 | Mimic Talk へ改名。新規署名・別アプリIDで旧版と共存。AI会話の改善、時間帯別の集計、QR招待 |
| v5.0 | トーク一覧から起動。会話・追加・設定のUIを刷新し、トーク検索、個別アイコン、一覧からのミミック発信切替に対応 |
| v5.1 | 「トークへ移動」から直接会話を開くよう変更。ミミック欄の稼働表示とAI関連のキラキラを削除 |
| v5.2 | 即レスモード、返信予定に応じた推論速度、バックグラウンド計算の切り替え、LINE履歴の引き継ぎ、方言の傾向、学習量の5段階設定 |

## 機能ごとの変更箇所と守る動作

### 設定・端末内推論

- Main.java、SettingsScreen.java、LabScreen.java、RoomIcon.java、Glyph.java、Lab.java、InferService.java、ChatFormat.java、probe.cpp、paging.h、CMakeLists.txt。Android 11 以降、arm64-v8a と x86_64。対応する GGUF はユーザーが選ぶ。モデルは APK に含めず、本人との通信だけなら不要。
- AIの学習は双方合わせて選択した直近20・40・60・80・100通（初期値60通）からの口調抽出と検索。モデルの重みは更新しない。あだ名候補の5回判定だけは選択した2人の全履歴を使う。AddressTerms.java が呼び方を判定し、手動設定は voice_names に保持する。Persona.java と StyleGuide.java が統計と口調マニュアルを作り、Retrieval.java と ChatMemory.java が会話ペア、ベクトル検索とSQLite保存を担当する。Mirror.java は学習、AI履歴、生成を調整し、JapaneseReply.java が日本語を確認する。検索用の Qwen3-Embedding と生成用のモデルは別のコンテキストを使う。AIの履歴を本人の発言として再学習しない。本人とAIの表示、保存先、送信先を区別する。

- ComputePolicy.java でモデル別の処理時間を推定し、probe.cpp で実際のスレッド数とトークン間隔を調整する。ComputeLifecycle.java は画面、ロック、Activity、省電力モードから実行可否を判断する。中断時は推論と埋め込みの両方を止め、キャンセルは待機中にも受け付ける。
- 学習通数を変更したら、トーク本文、RAG、口調、方言、会話の区切り、返信時間、連投の集計範囲を揃える。Mirror の学習キーにも通数を含める。Dialect.java は本人の発言の語句と使用率を集計する。地域は仮説で、出身地を推定しない。

### 本人トーク・通信

- Talk.java、MessengerApp.java がトークの画面と状態を扱う。1対1のテキスト、本人宛ては1通2,000文字まで。PeerService.java、Wire.java と signal_server.py が直接通信の調査起点。中継は Relay.java、Discovery.java、Mailbox.java、Delivery.java、MailJob.java と同じ Python サーバーを追う。
- LAN 直接通信の再送には双方の接続が必要。中継では送信待ち、サーバー保管中、配信済み、既読を区別する。未配信の暗号文は最長7日間。端末への保存だけで既読にしない。前面の本人トークで対象の吹き出しが見えたときに既読にする。通知、一覧、AI画面、ロック中は対象外。
- 自動探索では Cloudflare Quick Tunnel の接続先と一時キーを暗号化して ntfy.sh に登録する。本文、招待コード、固定キーを送らない。IPや時刻などのメタデータは外部サービスに見える。v4.8 は v4.3 のサーバーと互換。通信変更時は既存の招待、部屋、未配信データ、再起動後の再接続を確認する。

### AIトーク・時間制御

- Rhythm.java、Conversation.java、Mirror.java、ReplyAlarm.java。AI入力は400文字、返信は最大120トークン、温度0.6、繰り返しペナルティ1.08。統計は画面専用とし、役割を含む固定指示は150文字以内にする。送信時に先に既読・返信予定を保存し、演算中の通知に本文を載せず、画面に生成途中や進捗を出さない。生成中にも既読を反映する。返信は予定時刻と計算完了の遅い方で表示する。生成済みの予約は SQLite に保存する。
- 即レスモード（全トーク共通、初期値オフ）はユーザーへの返信だけに適用する。送信時の既読、推論速度の上限使用、生成完了時の連投一括表示を維持する。オンにしたら進行中・待機中の返信にも適用し、ミミック発信（kind=1）の予約を早めない。オフは次の送信から。
- Rhythm.java は送信時の端末時刻（朝5〜11時、昼11〜17時、晩17〜翌5時）と会話開始・途中の6区分で既読と返信を集計する。選択した範囲より前は区分判定に必要な時刻と送信側だけを参照する。LINEの既読推定は実測件数に含めない。45分以上の空白で会話を区切り、既読のみで終わる場合もある。1分以内の連投をまとめ、生成文の || で吹き出しを分ける。2通目以降は相手の実測間隔の中央値を使い、分単位の履歴なら文字数から0.5〜1.5秒で推定する。ユーザーの追加送信時は古い未表示分を破棄してまとめ直す。AI発信は相手別に停止でき、返事がない間は繰り返さない。履歴消去時は対応する予約も消す。

### LINE の取り込み

- AndroidManifest.xml、LineShare.java、LineImport.java、LineHistory.java。共有とファイル選択の両方を維持する。相手の同意を前提に、本人と相手を手動確認してから保存する。キャンセルでは保存せず、同じ履歴・同じ配役なら既存トークを開く。
- UTF-8、BOM付きUTF-16、Shift_JIS に対応。選んだ2人の最新1,000通までを端末の SQLite に平文保存する。既読時刻や同一分内の秒数は推定。LINE本人やTermuxへ転送しない。実データをテスト、ログ、コミット、外部AIへの入力に使わない。

- LineContinuation.java は取り込み元を変更せず別の部屋へ複製する。過去の行は delivered=-1 で固定し、直通・中継・既読キューに入れない。コピー元の削除や同一ファイルの再取り込みで、コピー先を書き換えない。

## 検証と公開

- dev.ps1 の7テストは Persona、Rhythm、Conversation、LineHistory、Retrieval、Discovery、Adaptive。DeviceFeaturesTest.java は test-device.ps1 の検証専用APKだけに含める。Java の追加時は p2p.ps1 の javac リストと必要に応じて dev.ps1 の対象を更新する。C++ やビルド変更時は両ABIで通常ビルドし、署名検証、パッケージ名、起動先を確認する。
- 通信変更時は python test_signal.py、python test_mail.py、python test_relay.py を実行する。後者には JDK 17 以上の JAVA_HOME と OpenSSL が必要。端末2台で LAN と別回線、オフライン復帰、重複、既読を確認する。
- 共有変更時は架空の履歴でキャンセル、配役入れ替え、再取り込みを確認する。v4.8 公開時点で S24 でのテストアプリ経由の共有は確認済み。実際の LINE からの直接共有は未確認。テスト結果には実施した範囲と未確認の範囲を区別して記す。
- 署名鍵、認証情報、履歴、DB、モデル、端末のスクリーンショット、生成物はソースに含めない。リリースを依頼された場合は AndroidManifest.xml の版と p2p.ps1 の出力名、README を合わせ、既存配布版と署名の互換性を確認する。タグのコミットと APK、signal_server.py の SHA-256 を公開後に照合する。
