# 设为专用设备（Kiosk）

[English](../kiosk.md) · [日本語](../ja/kiosk.md) · [繁體中文](../zh-TW/kiosk.md)

可以把 Echo Show 设为 Muse 专用设备：屏幕只显示 MuseRooms，不能切换到其他 App 或 Android 主屏幕。

MuseRooms 成为设备所有者（管理设备的 App）后，会：

- 将屏幕固定在 MuseRooms（仍可进入 Android 的“设置”App）。
- 将 MuseRooms 设为主屏幕 App。
- 隐藏状态栏、通知、锁屏和电源菜单。
- 禁止恢复出厂设置、安全模式、添加和切换用户，以及在 Android 设置中允许安装未知来源的 App。ADB 仍可使用。

在 MuseRooms 的设置中按“Android 设置”，可以打开 Android 设置，用来设置 Wi-Fi 等。

## 设置方法

请按照 muserooms/echo 的[设为 Kiosk](https://github.com/muserooms/echo/blob/main/docs/kiosk.md)（英文）操作。在 Windows、Mac 或 Linux 上运行一条命令，即可安装 MuseRooms、将它设为设备所有者，并停用原来的主屏幕 App。它还会设置顶部按钮，去除屏幕边缘的系统栏和 Android 音量面板，并启用专辑封面。设备上不能有任何账号（Google 或其他）。如需逐步手动操作或撤销，请看[手动步骤](https://github.com/muserooms/echo/blob/main/docs/manual.md)（英文），其中也介绍了如何将 MuseRooms 安装为系统 App，以及安装较新的 WebView。

## 暂停或停止 Kiosk

只能通过 ADB 停止，不能在屏幕上操作。

| 操作 | 命令中 `-a` 的值 |
| --- | --- |
| 暂停（仍为设备所有者） | `io.github.muserooms.ACTION_KIOSK_OFF` |
| 重新开始 | `io.github.muserooms.ACTION_KIOSK_ON` |
| 彻底停止（解除设备所有者） | `io.github.muserooms.ACTION_KIOSK_REMOVE_OWNER` |

```sh
adb shell am broadcast -n io.github.muserooms/io.github.muserooms.service.AdminCommandReceiver -a io.github.muserooms.ACTION_KIOSK_OFF
```

设备所有者 App 不能卸载，请先解除再卸载。如果想恢复成能使用其他 App 的普通 Android，还需要重新启用标准的主屏幕 App，请看 muserooms/echo 的[恢复为普通 Android](https://github.com/muserooms/echo/blob/main/docs/manual.md#go-back-to-ordinary-android)（英文）。
