# 設為專用裝置（Kiosk）

[English](../kiosk.md) · [日本語](../ja/kiosk.md) · [简体中文](../zh-CN/kiosk.md)

可以把 Echo Show 設為 Muse 專用裝置：螢幕只顯示 MuseRooms，不能切換到其他 App 或 Android 主畫面。

MuseRooms 成為裝置擁有者（管理裝置的 App）後，會：

- 將螢幕固定在 MuseRooms（仍可進入 Android 的「設定」App）。
- 將 MuseRooms 設為主畫面 App。
- 隱藏狀態列、通知、鎖定畫面和電源選單。
- 禁止恢復原廠設定、安全模式、加入和切換使用者，以及在 Android 設定中允許安裝未知來源的 App。ADB 仍可使用。

在 MuseRooms 的設定中按「Android 設定」，可以開啟 Android 設定，用來設定 Wi-Fi 等。

## 設定方法

請依照 muserooms/echo 的[設為 Kiosk](https://github.com/muserooms/echo/blob/main/docs/kiosk.md)（英文）操作。在 Windows、Mac 或 Linux 上執行一條指令，即可安裝 MuseRooms、將它設為裝置擁有者，並停用原來的主畫面 App。它還會設定頂部按鈕，去除螢幕邊緣的系統列和 Android 音量面板，並啟用專輯封面。裝置上不能有任何帳號（Google 或其他）。如需逐步手動操作或撤銷，請看[手動步驟](https://github.com/muserooms/echo/blob/main/docs/manual.md)（英文），其中也介紹了如何將 MuseRooms 安裝為系統 App，以及安裝較新的 WebView。

## 暫停或停止 Kiosk

只能透過 ADB 停止，不能在螢幕上操作。

| 操作 | 指令中 `-a` 的值 |
| --- | --- |
| 暫停（仍為裝置擁有者） | `io.github.muserooms.ACTION_KIOSK_OFF` |
| 重新開始 | `io.github.muserooms.ACTION_KIOSK_ON` |
| 徹底停止（解除裝置擁有者） | `io.github.muserooms.ACTION_KIOSK_REMOVE_OWNER` |

```sh
adb shell am broadcast -n io.github.muserooms/io.github.muserooms.service.AdminCommandReceiver -a io.github.muserooms.ACTION_KIOSK_OFF
```

裝置擁有者 App 不能解除安裝，請先解除再解除安裝。如果想恢復成能使用其他 App 的普通 Android，還需要重新啟用標準的主畫面 App，請看 muserooms/echo 的[恢復為普通 Android](https://github.com/muserooms/echo/blob/main/docs/manual.md#go-back-to-ordinary-android)（英文）。
