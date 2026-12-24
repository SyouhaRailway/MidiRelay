# MIDI Relay

## 構成
- settings.gradle.kts / build.gradle.kts / gradle.properties
- .github/workflows/build.yml : APK自動ビルド
- app/build.gradle.kts
- app/src/main/AndroidManifest.xml, res/xml/device_info.xml
- app/src/main/java/com/example/midirelay/
  - MainActivity.kt（UI） / Player.kt（再生） / Smf.kt（解析）
  - VirtualMidiService.kt（仮想ポート） / PlaybackService.kt（バックグラウンド再生）

## APKの作り方（GitHub）
1. GitHubで新規リポジトリを作る
2. ZIPを展開し、中身をすべてpushする（隠しフォルダ .github も必須）
3. Actionsタブの「Build APK」が成功したら、Artifacts の MidiRelay-apk をダウンロード
4. 展開して app-debug.apk をインストール（提供元不明のアプリを許可）

再ビルド版で上書きできない場合は、一度アンインストールしてください。

## 接続テスト
1. MIDI Relay を起動し、.mid を選ぶ
2. SoundFont Pro を開いて SoundFont を読み込み、MIDI Inputs で MIDI Relay を選ぶ
3. MIDI Relay に「接続中」と表示されることを確認
4. 再生して音が出ること、一時停止・停止で音が切れることを確認
5. 画面分割や、ホームに戻った状態でも鳴り続けることを確認
6. 一覧に出ない場合は両アプリを再起動。途切れる場合は両アプリの電池最適化を解除
