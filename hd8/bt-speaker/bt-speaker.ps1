<#
Fire HD 8（LineageOS 18.1）を、スマートフォンの Bluetooth スピーカーにする。
  pwsh hd8/bt-speaker/bt-speaker.ps1            入れて再起動する
  pwsh hd8/bt-speaker/bt-speaker.ps1 -Remove    元に戻して再起動する
  pwsh hd8/bt-speaker/bt-speaker.ps1 -BuildOnly オーバーレイを作るだけ
先に、端末の開発者向けオプションで「ルート状態でのデバッグ」をオンにしておく。
有効にしている間、この端末の音を Bluetooth のヘッドホンへ流すことはできない。
#>
param([switch]$Remove, [switch]$BuildOnly)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
$root = Resolve-Path (Join-Path $PSScriptRoot '../..')
$sdk = $env:ANDROID_HOME ?? "$env:LOCALAPPDATA\Android\Sdk"
$adb = Join-Path $sdk 'platform-tools/adb.exe'
$name = 'Hd8BtSpeaker'
$folder = "/system/product/overlay/$name"
$parts = 'a2dpsink.A2dpSinkService', 'avrcpcontroller.AvrcpControllerService',
    'avrcpcontroller.BluetoothMediaBrowserService', 'avrcpcontroller.AvrcpCoverArtProvider'
# スピーカーと名乗るための機器の種類（オーディオ機器のスピーカー）。Echo Show 5 用の LineageOS と同じ値
# 元のままだとスマートフォンと名乗り、iPhone が音楽の出力先とみなさない
$speakerClass = 0x200414

function Stop-Here([string]$Message) { Write-Host $Message -ForegroundColor Yellow; exit 1 }
function Invoke-Step([string]$What, [scriptblock]$Step) {
    $result = & $Step 2>&1
    if ($LASTEXITCODE) { Stop-Here "$What に失敗しました。`n$($result -join "`n")" }
}
function Invoke-Device([string]$What, [string]$Command) { Invoke-Step $What { & $adb shell $Command } }

if (-not $Remove) {
    if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr" }
    $tools = (Get-ChildItem "$sdk/build-tools" -Directory | Sort-Object { [version]($_.Name -replace '-.*') } | Select-Object -Last 1).FullName
    $jar = "$sdk/platforms/android-35/android.jar"
    $out = Join-Path $root 'build/bt-speaker'
    New-Item -ItemType Directory -Force $out | Out-Null
    $apk = "$out/$name.apk"
    Invoke-Step 'リソースのコンパイル' { & "$tools/aapt2.exe" compile --dir "$PSScriptRoot/res" -o "$out/res.zip" }
    Invoke-Step 'APK の作成' { & "$tools/aapt2.exe" link -o "$out/unsigned.apk" -I $jar --min-sdk-version 30 --target-sdk-version 30 --manifest "$PSScriptRoot/AndroidManifest.xml" "$out/res.zip" }
    Invoke-Step 'APK の整列' { & "$tools/zipalign.exe" -f 4 "$out/unsigned.apk" "$out/aligned.apk" }
    Invoke-Step 'APK の署名' { & "$tools/apksigner.bat" sign --v4-signing-enabled false --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --out $apk "$out/aligned.apk" }
    Write-Host "作成しました: $apk"
    if ($BuildOnly) { exit 0 }
}

if ((& $adb shell getprop ro.product.device) -ne 'onyx') { Stop-Here 'Fire HD 8（onyx）が接続されていません。' }
& $adb root | Out-Null
Start-Sleep 2
& $adb wait-for-device
if ((& $adb shell id -u) -ne '0') { Stop-Here '端末の開発者向けオプションで「ルート状態でのデバッグ」をオンにしてください。' }

if ($Remove) {
    Invoke-Device '機器の種類を戻す処理' 'settings delete global bluetooth_class_of_device'
    Invoke-Device 'AVRCP の方式を戻す処理' "setprop persist.bluetooth.enablenewavrcp ''"
    Invoke-Device 'オーバーレイの削除' "mount -o rw,remount / && rm -rf $folder; r=`$?; mount -o ro,remount /; exit `$r"
    foreach ($p in $parts) { Invoke-Device "$p を戻す処理" "pm default-state com.android.bluetooth/.$p" }
} else {
    Invoke-Step 'APK の転送' { & $adb push $apk "/data/local/tmp/$name.apk" }
    Invoke-Device 'オーバーレイの設置' ("mount -o rw,remount / && mkdir -p $folder && cp /data/local/tmp/$name.apk $folder/ && " +
        "chmod 755 $folder && chmod 644 $folder/$name.apk && chcon -R u:object_r:vendor_overlay_file:s0 $folder; r=`$?; " +
        "mount -o ro,remount /; rm -f /data/local/tmp/$name.apk; exit `$r")
    foreach ($p in $parts) { Invoke-Device "$p の有効化" "pm enable com.android.bluetooth/.$p" }
    Invoke-Device '機器の種類の設定' "settings put global bluetooth_class_of_device $speakerClass"
    # 新しい AVRCP は送る側専用で、曲名と操作の接続を取ってしまうため、受ける側でも使える元の方式にする
    Invoke-Device 'AVRCP の方式の設定' 'setprop persist.bluetooth.enablenewavrcp false'
}
# 部品の有効・無効は約10秒遅れて保存されるので、再起動の前に待つ
Start-Sleep 15
& $adb reboot
Write-Host '再起動しています。'
