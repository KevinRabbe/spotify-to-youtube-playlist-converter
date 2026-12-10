$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$androidRoot = Join-Path $repoRoot 'android'
$adb = 'C:\Users\kevin\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$serial = 'emulator-5554'
$targetPackage = 'com.kevin.personalmusic.qa'
$runner = 'com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner'
$testClass = 'com.kevin.personalmusic.OfflineTransferProcessDeathTest'

if (-not (Test-Path -LiteralPath $adb)) { throw "ADB was not found at $adb" }
$env:JAVA_HOME = 'F:\android_studio\jbr'
$env:ANDROID_SERIAL = $serial

$deviceState = [string](& $adb -s $serial get-state)
if ($LASTEXITCODE -ne 0 -or $deviceState.Trim() -ne 'device') {
    throw "The required QA emulator $serial is not available. No other ADB target will be used."
}
$isEmulator = [string](& $adb -s $serial shell getprop ro.kernel.qemu)
if ($LASTEXITCODE -ne 0 -or $isEmulator.Trim() -ne '1') {
    throw "ADB target $serial did not identify itself as an emulator; refusing to run."
}

Push-Location $androidRoot
try {
    & .\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest --console=plain
    if ($LASTEXITCODE -ne 0) { throw 'Could not build the isolated Android QA APKs.' }

    $appApk = Join-Path $androidRoot 'app\build\outputs\apk\qa\app-qa.apk'
    $testApk = Join-Path $androidRoot 'app\build\outputs\apk\androidTest\qa\app-qa-androidTest.apk'
    if (-not (Test-Path -LiteralPath $appApk) -or -not (Test-Path -LiteralPath $testApk)) {
        throw 'The QA app or instrumentation APK was not produced.'
    }
    & $adb -s $serial install -r $appApk
    if ($LASTEXITCODE -ne 0) { throw 'Could not install QA app on the selected emulator.' }
    & $adb -s $serial install -r $testApk
    if ($LASTEXITCODE -ne 0) { throw 'Could not install QA tests on the selected emulator.' }

    $prepare = & $adb -s $serial shell am instrument -w -e processDeathTransfer true -e class "$testClass#prepareInterruptedAuthenticatedTransfer" $runner
    $prepare | ForEach-Object { Write-Output $_ }
    if ($LASTEXITCODE -ne 0 -or ($prepare -join "`n") -notmatch 'OK \(1 test\)') {
        throw 'Could not prepare an interrupted authenticated transfer.'
    }

    & $adb -s $serial shell am force-stop $targetPackage
    if ($LASTEXITCODE -ne 0) { throw 'Could not force-stop the isolated QA app.' }
    $remainingPid = [string](& $adb -s $serial shell pidof $targetPackage)
    if ($remainingPid -and $remainingPid.Trim()) { throw "QA app still runs after force-stop (PID $remainingPid)." }

    $resume = & $adb -s $serial shell am instrument -w -e processDeathTransfer true -e class "$testClass#resumeAuthenticatedTransferAfterProcessDeath" $runner
    $resume | ForEach-Object { Write-Output $_ }
    if ($LASTEXITCODE -ne 0 -or ($resume -join "`n") -notmatch 'OK \(1 test\)') {
        throw 'Authenticated partial transfer did not resume after process death.'
    }
} finally {
    Pop-Location
}
