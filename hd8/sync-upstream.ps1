<#
フォーク元（muserooms/android）の更新を、確認用のブランチに取り込む。
  pwsh hd8/sync-upstream.ps1                 最新リリースを取り込む
  pwsh hd8/sync-upstream.ps1 -Ref v0.5.0     取り込むバージョンを指定する
hd8 ブランチへの反映、push、端末へのインストールはしない。
#>
param([string]$Ref = '')
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $false
Set-Location (Join-Path $PSScriptRoot '..')

function Stop-Sync([string]$Message) { Write-Host $Message -ForegroundColor Yellow; exit 1 }

if (git status --porcelain) { Stop-Sync 'コミットしていない変更があります。先にコミットしてください。' }
if ((git branch --show-current) -ne 'hd8') { Stop-Sync 'hd8 ブランチで実行してください。' }
if ((git remote) -notcontains 'upstream') { git remote add upstream https://github.com/muserooms/android.git }
git fetch --quiet --tags upstream
if ($LASTEXITCODE) { Stop-Sync 'フォーク元を取得できませんでした。' }

if (-not $Ref) {
    $Ref = git tag --list 'v*' --merged upstream/main --sort=-v:refname |
        Where-Object { $_ -match '^v\d+\.\d+\.\d+$' } | Select-Object -First 1
}
git rev-parse --verify --quiet "$Ref^{commit}" | Out-Null
if ($LASTEXITCODE) { Stop-Sync "$Ref が見つかりません。" }
git merge-base --is-ancestor $Ref HEAD
if ($LASTEXITCODE -eq 0) { Write-Host "$Ref は取り込み済みです。"; exit 0 }

$branch = 'sync/' + ($Ref -replace '/', '-')
git rev-parse --verify --quiet "refs/heads/$branch" | Out-Null
if ($LASTEXITCODE -eq 0) { Stop-Sync "$branch ブランチがすでにあります。中身を確かめてから、続けるか削除してください。" }
git switch --quiet -c $branch
if ($LASTEXITCODE) { Stop-Sync "$branch ブランチを作れませんでした。" }
# コミットはテストのあと。改修が消えた状態を履歴に残さない。
git merge --no-ff --no-commit $Ref | Out-Null
$files = @(git diff --name-only --diff-filter=U)
if ($files.Count) {
    Stop-Sync ("競合したファイルがあります。hd8/upstream-sync.md を見て直してください。`n" + ($files -join "`n"))
}
git rev-parse --verify --quiet MERGE_HEAD | Out-Null
if ($LASTEXITCODE) { Stop-Sync "$Ref をマージできませんでした。git status で状態を確かめてください。" }
Write-Host "$Ref を $branch に取り込みました。テストとビルドを始めます。"

if (-not $env:JAVA_HOME) { $env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr" }
if (-not $env:ANDROID_HOME) { $env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk" }
$log = Join-Path 'build' 'sync-upstream.log'
New-Item -ItemType Directory -Force build | Out-Null
$gradle = if ($IsWindows) { '.\gradlew.bat' } else { './gradlew' }
& $gradle :app:testDebugUnitTest :app:assembleDebug :app:lintDebug --parallel --continue --console=plain *> $log
$code = $LASTEXITCODE

$failed = @(Select-String -Path $log -Pattern '^(\w+Test) > (.+) FAILED' | ForEach-Object { $_.Line -replace ' FAILED$', '' })
# Windows では File.renameTo が既存のファイルを置き換えられないため、改修と関係なく失敗する。
$known = @($failed | Where-Object { $IsWindows -and $_ -match '^(SecretKeyMoveTest|WidgetMetaTest|SpeechModelFileTest) > ' })
$new = @($failed | Where-Object { $_ -notin $known })
$tasks = @(Select-String -Path $log -Pattern '^> Task (\S+) FAILED' | ForEach-Object { $_.Matches[0].Groups[1].Value } |
    Where-Object { -not ($_ -eq ':app:testDebugUnitTest' -and $failed.Count) })
if ($known.Count) { Write-Host "Windows で失敗する既知のテスト: $($known.Count) 件" }
if ($new.Count -or $tasks.Count -or ($code -and -not $failed.Count)) {
    Stop-Sync ("失敗があります。詳しくは $log を見てください。`n" + (($new + $tasks) -join "`n"))
}
git commit --quiet -m "フォーク元の $Ref を取り込む"
if ($LASTEXITCODE) {
    Stop-Sync "テストは通りましたが、コミットできませんでした。署名の設定（1Password など）を確かめてから、次を実行してください。`n  git commit -m `"フォーク元の $Ref を取り込む`""
}
Write-Host "問題は見つかりませんでした。端末で確かめてから、hd8 に反映してください。" -ForegroundColor Green
Write-Host "  git switch hd8`n  git merge --ff-only $branch"
