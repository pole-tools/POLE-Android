# POLE 現場調査 Android アプリ

スマートフォンを利用して、道路や交通環境などの現場を記録するためのAndroidアプリです。

## 基本方針

- 現場での写真撮影と位置情報の記録
- 写真と調査メモの管理
- メールアプリを利用した調査データの送信
- 利用者自身がメール送信先を設定できること
- オープンな開発環境でビルドできること

## 主な機能

- 写真撮影
- GPS位置情報の取得
- 写真への位置情報（EXIF）の記録
- 調査メモの記録・編集
- 撮影した写真の一覧表示
- メールアプリを利用した写真・調査情報の送信
- メール送信先の設定と端末内への保存

## 動作環境

- Android 6.0 以降（minSdk 23）
- Java 17
- Android SDK Platform 35
- Gradle Wrapper 8.7
- Android Gradle Plugin 8.6.1
- targetSdk 28

Android 14 搭載端末で実機動作を確認しています。端末やAndroidのバージョンによって動作が異なる場合があります。

## ビルド方法

Android SDKとJava 17をインストールしてください。

### リポジトリの取得

```bash
git clone [リポジトリURL]
cd POLE-Android-public
```

※ `cd` の後ろは、実際に取得したリポジトリのディレクトリ名に合わせてください。

### Android SDKの設定

プロジェクトのルートディレクトリに `local.properties` を作成し、Android SDKのインストール先を設定します。

例（Linux）：

```properties
sdk.dir=/home/ユーザー名/Android/Sdk
```

このファイルは各利用者の環境に合わせて作成してください。Gitリポジトリには含めません。

### Linuxでのビルド

```bash
chmod +x gradlew
./gradlew assembleDebug
```

### Windowsでのビルド

```bat
gradlew.bat assembleDebug
```

### APKの出力先

ビルドされたAPKは次の場所に生成されます。

```text
app/build/outputs/apk/debug/app-debug.apk
```

## メール送信先の設定

アプリのホーム画面にある「メール設定」から、利用者自身のメールアドレスを設定してください。

設定内容は端末内に保存されます。メールの送信には、端末にインストールされたメールアプリを使用します。

## データの取り扱い

写真や調査記録は端末内に保存されます。メール送信を行う場合は、利用者が選択したメールアプリを通じて送信します。

GPS情報などの位置情報を含むデータの取り扱いには注意してください。

## 開発方針

特定の開発環境やIDEに依存せず、一般的なAndroid開発ツールとGradle Wrapperでビルドできる構成を目指しています。

調査データの処理やGISとの連携については、他の言語やツールによる実装も妨げない方針です。

## ライセンス

本ソフトウェアは、GNU General Public License version 3
またはそれ以降のバージョン（GPL-3.0-or-later）のもとで公開します。

第三者による利用、改変、再配布を認めます。
再配布および改変版の配布にあたっては、GNU GPLの条件に従ってください。

ライセンス本文は、同梱の `LICENSE` ファイルを参照してください。

Copyright (C) 2027 東京西部くらしの移動会議

