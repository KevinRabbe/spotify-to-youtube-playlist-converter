$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$androidRoot = Join-Path $repoRoot 'android'
$adb = 'C:\Users\kevin\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$serial = 'emulator-5554'
$targetPackage = 'com.kevin.personalmusic.qa'
$runner = 'com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner'
$testClass = 'com.kevin.personalmusic.OfflineProcessDeathTest'

if (-not (Test-Path -LiteralPath $adb)) { throw "ADB was not found at $adb" }
$env:JAVA_HOME = 'F:\android_studio\jbr'
$env:ANDROID_SERIAL = $serial

Push-Location $androidRoot
try {
    & .\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest
    if ($LASTEXITCODE -ne 0) { throw 'Could not build the isolated QA APKs.' }

    $appApk = Join-Path $androidRoot 'app\build\outputs\apk\qa\app-qa.apk'
    $testApk = Join-Path $androidRoot 'app\build\outputs\apk\androidTest\qa\app-qa-androidTest.apk'
    if (-not (Test-Path -LiteralPath $appApk) -or -not (Test-Path -LiteralPath $testApk)) {
        throw 'The QA application or instrumentation APK was not produced.'
    }

    & $adb -s $serial install -r $appApk
    if ($LASTEXITCODE -ne 0) { throw 'Could not install the QA app on the selected emulator.' }
    & $adb -s $serial install -r $testApk
    if ($LASTEXITCODE -ne 0) { throw 'Could not install the QA test APK on the selected emulator.' }

    $prepareOutput = & $adb -s $serial shell am instrument -w -e class "$testClass#prepareCrashWindow" $runner
    $prepareOutput | ForEach-Object { Write-Output $_ }
    if ($LASTEXITCODE -ne 0 -or ($prepareOutput -join "`n") -notmatch 'OK \(1 test\)') {
        throw 'Could not prepare the isolated crash-window fixture.'
    }

    & $adb -s $serial shell am force-stop $targetPackage
    if ($LASTEXITCODE -ne 0) { throw 'Could not force-stop the isolated QA app process.' }
    $remainingPid = [string](& $adb -s $serial shell pidof $targetPackage)
    if ($remainingPid -and $remainingPid.Trim()) { throw "The QA app process is still running after force-stop (PID $remainingPid)." }

    $recoveryOutput = & $adb -s $serial shell am instrument -w -e requireProcessRestart true -e class "$testClass#recoverAfterExternalProcessDeath" $runner
    $recoveryOutput | ForEach-Object { Write-Output $_ }
    if ($LASTEXITCODE -ne 0 -or ($recoveryOutput -join "`n") -notmatch 'OK \(1 test\)') {
        throw 'Offline recovery failed after the QA app process was stopped.'
    }
} finally {
    Pop-Location
}
