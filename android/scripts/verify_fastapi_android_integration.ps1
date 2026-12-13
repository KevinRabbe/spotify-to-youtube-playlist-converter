param(
    [switch]$SkipCoreIntegration,
    [ValidateRange(0, 100)]
    [int]$BulkDownloadTrackCount = 0
)

$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$androidRoot = Join-Path $repoRoot 'android'
$python = Join-Path $repoRoot '.venv\Scripts\python.exe'
$adb = 'C:\Users\kevin\AppData\Local\Android\Sdk\platform-tools\adb.exe'
$serial = 'emulator-5554'
$runner = 'com.kevin.personalmusic.qa.test/androidx.test.runner.AndroidJUnitRunner'

foreach ($required in @($python, $adb)) {
    if (-not (Test-Path -LiteralPath $required)) { throw "Required tool was not found: $required" }
}

$connectedDevices = @(& $adb devices | Select-Object -Skip 1 | Where-Object { $_ -match '\S' } | ForEach-Object { ($_ -split '\s+')[0] })
if ($serial -notin $connectedDevices) {
    throw "Refusing Android integration QA: the required emulator $serial is not connected; found $($connectedDevices -join ', ')."
}
$emulatorFlag = (& $adb -s $serial shell getprop ro.kernel.qemu).Trim()
if ($emulatorFlag -ne '1') { throw "Refusing Android integration QA: $serial is not an Android emulator." }

$temporaryRoot = Join-Path ([System.IO.Path]::GetTempPath()) ([guid]::NewGuid().ToString('N'))
$dataRoot = Join-Path $temporaryRoot 'data'
$mediaRoot = Join-Path $dataRoot 'songs'
$certificatePath = Join-Path $temporaryRoot 'server-cert.pem'
$privateKeyPath = Join-Path $temporaryRoot 'server-key.pem'
$fixturePath = Join-Path $temporaryRoot 'AVD FastAPI fixture.wav'
$bulkFixtureDirectory = Join-Path $temporaryRoot 'bulk-fixtures'
$stdoutPath = Join-Path $temporaryRoot 'uvicorn.stdout.log'
$stderrPath = Join-Path $temporaryRoot 'uvicorn.stderr.log'
$serverProcess = $null
$rsa = $null
$certificate = $null

try {
    New-Item -ItemType Directory -Force -Path $temporaryRoot, $dataRoot, $mediaRoot | Out-Null

    $rsa = [System.Security.Cryptography.RSA]::Create(2048)
    $request = [System.Security.Cryptography.X509Certificates.CertificateRequest]::new(
        'CN=10.0.2.2', $rsa,
        [System.Security.Cryptography.HashAlgorithmName]::SHA256,
        [System.Security.Cryptography.RSASignaturePadding]::Pkcs1)
    $subjectAltNames = [System.Security.Cryptography.X509Certificates.SubjectAlternativeNameBuilder]::new()
    $subjectAltNames.AddIpAddress([System.Net.IPAddress]::Parse('10.0.2.2'))
    $request.CertificateExtensions.Add($subjectAltNames.Build())
    $certificate = $request.CreateSelfSigned([DateTimeOffset]::UtcNow.AddMinutes(-2), [DateTimeOffset]::UtcNow.AddHours(2))
    function ConvertTo-Pem([string]$label, [byte[]]$bytes) {
        $base64 = [Convert]::ToBase64String($bytes)
        $lines = for ($offset = 0; $offset -lt $base64.Length; $offset += 64) {
            $base64.Substring($offset, [Math]::Min(64, $base64.Length - $offset))
        }
        return "-----BEGIN $label-----`r`n$($lines -join "`r`n")`r`n-----END $label-----`r`n"
    }
    function ConvertTo-DerTlv([byte]$tag, [byte[]]$content) {
        $encoded = [System.Collections.Generic.List[byte]]::new()
        $encoded.Add($tag)
        if ($content.Length -lt 128) {
            $encoded.Add([byte]$content.Length)
        } else {
            $lengthBytes = [System.Collections.Generic.List[byte]]::new()
            $remaining = $content.Length
            while ($remaining -gt 0) {
                $lengthBytes.Insert(0, [byte]($remaining -band 0xff))
                $remaining = $remaining -shr 8
            }
            $encoded.Add([byte](0x80 -bor $lengthBytes.Count))
            $encoded.AddRange($lengthBytes)
        }
        $encoded.AddRange($content)
        return ,$encoded.ToArray()
    }
    function ConvertTo-DerInteger([byte[]]$value) {
        $start = 0
        while ($start -lt ($value.Length - 1) -and $value[$start] -eq 0) { $start++ }
        $content = [System.Collections.Generic.List[byte]]::new()
        if (($value[$start] -band 0x80) -ne 0) { $content.Add(0) }
        for ($index = $start; $index -lt $value.Length; $index++) { $content.Add($value[$index]) }
        return ,(ConvertTo-DerTlv 2 $content.ToArray())
    }
    $rsaParameters = $rsa.ExportParameters($true)
    $privateKeySequence = [System.Collections.Generic.List[byte]]::new()
    $privateKeyIntegers = [System.Collections.Generic.List[byte[]]]::new()
    $privateKeyIntegers.Add([byte[]]@(0))
    foreach ($component in @('Modulus', 'Exponent', 'D', 'P', 'Q', 'DP', 'DQ', 'InverseQ')) {
        $privateKeyIntegers.Add([byte[]]$rsaParameters.$component)
    }
    foreach ($integer in $privateKeyIntegers) {
        $privateKeySequence.AddRange((ConvertTo-DerInteger $integer))
    }
    $privateKeyDer = ConvertTo-DerTlv 0x30 $privateKeySequence.ToArray()
    [System.IO.File]::WriteAllText($certificatePath, (ConvertTo-Pem 'CERTIFICATE' $certificate.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Cert)))
    [System.IO.File]::WriteAllText($privateKeyPath, (ConvertTo-Pem 'RSA PRIVATE KEY' $privateKeyDer))

    $sampleRate = 8000
    # Keep the integration stream alive while the emulator exercises background playback and playlist UI.
    # Listening-stat assertions use separately injected values and do not depend on fixture duration.
    $sampleCount = 960000
    $dataBytes = $sampleCount * 2
    $memory = [System.IO.MemoryStream]::new()
    $writer = [System.IO.BinaryWriter]::new($memory)
    $writer.Write([System.Text.Encoding]::ASCII.GetBytes('RIFF'))
    $writer.Write([int](36 + $dataBytes))
    $writer.Write([System.Text.Encoding]::ASCII.GetBytes('WAVEfmt '))
    $writer.Write([int]16); $writer.Write([int16]1); $writer.Write([int16]1)
    $writer.Write([int]$sampleRate); $writer.Write([int]($sampleRate * 2)); $writer.Write([int16]2); $writer.Write([int16]16)
    $writer.Write([System.Text.Encoding]::ASCII.GetBytes('data')); $writer.Write([int]$dataBytes)
    for ($index = 0; $index -lt $sampleCount; $index++) {
        $sample = [int16]([Math]::Sin(2 * [Math]::PI * 440 * $index / $sampleRate) * 5000)
        $writer.Write($sample)
    }
    $writer.Flush()
    [System.IO.File]::WriteAllBytes($fixturePath, $memory.ToArray())
    $writer.Dispose(); $memory.Dispose()

    if ($BulkDownloadTrackCount -gt 0) {
        New-Item -ItemType Directory -Force -Path $bulkFixtureDirectory | Out-Null
        $bulkFiles = [System.Collections.Generic.List[System.IO.FileInfo]]::new()
        for ($trackIndex = 1; $trackIndex -le $BulkDownloadTrackCount; $trackIndex++) {
            # Short synthetic WAVs keep the 100-track transfer isolated and fast.
            # Vary frequency so every audio fixture has distinct content and hash.
            $bulkMemory = [System.IO.MemoryStream]::new()
            $bulkWriter = [System.IO.BinaryWriter]::new($bulkMemory)
            $bulkSampleCount = 8000
            $bulkDataBytes = $bulkSampleCount * 2
            $bulkWriter.Write([System.Text.Encoding]::ASCII.GetBytes('RIFF'))
            $bulkWriter.Write([int](36 + $bulkDataBytes))
            $bulkWriter.Write([System.Text.Encoding]::ASCII.GetBytes('WAVEfmt '))
            $bulkWriter.Write([int]16); $bulkWriter.Write([int16]1); $bulkWriter.Write([int16]1)
            $bulkWriter.Write([int]$sampleRate); $bulkWriter.Write([int]($sampleRate * 2)); $bulkWriter.Write([int16]2); $bulkWriter.Write([int16]16)
            $bulkWriter.Write([System.Text.Encoding]::ASCII.GetBytes('data')); $bulkWriter.Write([int]$bulkDataBytes)
            $frequency = 220 + (($trackIndex * 37) % 1000)
            for ($sampleIndex = 0; $sampleIndex -lt $bulkSampleCount; $sampleIndex++) {
                $sample = [int16]([Math]::Sin(2 * [Math]::PI * $frequency * $sampleIndex / $sampleRate) * (2000 + ($trackIndex % 1000)))
                $bulkWriter.Write($sample)
            }
            $bulkWriter.Flush()
            $bulkPath = Join-Path $bulkFixtureDirectory ('AVD Bulk {0:D3}.wav' -f $trackIndex)
            [System.IO.File]::WriteAllBytes($bulkPath, $bulkMemory.ToArray())
            $bulkWriter.Dispose(); $bulkMemory.Dispose()
            $bulkFiles.Add((Get-Item -LiteralPath $bulkPath))
        }
    }

    $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
    $listener.Start()
    $port = $listener.LocalEndpoint.Port
    $listener.Stop()

    $priorEnv = @{}
    foreach ($name in @('MODE', 'APP_BIND_HOST', 'APP_PORT', 'DATA_ROOT', 'MEDIA_ROOT', 'BACKUP_ROOT', 'TEMP_ROOT', 'SESSION_SECRET')) {
        $priorEnv[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
    }
    try {
        $env:MODE = 'local'
        $env:APP_BIND_HOST = '127.0.0.1'
        $env:APP_PORT = [string]$port
        $env:DATA_ROOT = $dataRoot
        $env:MEDIA_ROOT = $mediaRoot
        $env:BACKUP_ROOT = Join-Path $dataRoot 'backups'
        $env:TEMP_ROOT = Join-Path $dataRoot 'tmp'
        $env:SESSION_SECRET = [guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')
        $uvicornArgs = @('-m', 'uvicorn', 'main:app', '--host', '127.0.0.1', '--port', [string]$port,
            '--ssl-certfile', "`"$certificatePath`"", '--ssl-keyfile', "`"$privateKeyPath`"")
        $serverProcess = Start-Process -FilePath $python -ArgumentList $uvicornArgs -WorkingDirectory $repoRoot `
            -WindowStyle Hidden -PassThru -RedirectStandardOutput $stdoutPath -RedirectStandardError $stderrPath
    } finally {
        foreach ($name in $priorEnv.Keys) { [Environment]::SetEnvironmentVariable($name, $priorEnv[$name], 'Process') }
    }

    $hostBaseUrl = "https://127.0.0.1:$port"
    $healthy = $false
    $lastHealthError = ''
    for ($attempt = 0; $attempt -lt 60 -and -not $healthy; $attempt++) {
        if ($serverProcess.HasExited) { throw "Isolated Uvicorn exited early. $([IO.File]::ReadAllText($stderrPath))" }
        try {
            Invoke-RestMethod -Uri "$hostBaseUrl/api/health" -SkipCertificateCheck -TimeoutSec 3 | Out-Null
            $healthy = $true
        } catch { $lastHealthError = $_.Exception.Message; Start-Sleep -Milliseconds 250 }
    }
    if (-not $healthy) { throw "Isolated HTTPS FastAPI server did not become ready. Last client error: $lastHealthError" }

    $username = 'avd' + [guid]::NewGuid().ToString('N').Substring(0, 10)
    $password = 'qa-' + [guid]::NewGuid().ToString('N') + '-A9!'
    $setupJson = @{ username = $username; password = $password; confirm_password = $password } | ConvertTo-Json -Compress
    $setup = Invoke-RestMethod -Uri "$hostBaseUrl/auth/setup" -Method Post -ContentType 'application/json' `
        -Headers @{ Accept = 'application/json' } -Body $setupJson -SessionVariable hostSession -SkipCertificateCheck
    if (-not $setup.ok) { throw 'Synthetic FastAPI account setup did not complete.' }
    $importFiles = if ($BulkDownloadTrackCount -gt 0) { $bulkFiles.ToArray() } else { @(Get-Item -LiteralPath $fixturePath) }
    $imported = Invoke-RestMethod -Uri "$hostBaseUrl/api/library/import" -Method Post `
        -Form @{ files = $importFiles } -WebSession $hostSession -SkipCertificateCheck
    if ($BulkDownloadTrackCount -gt 0 -and $imported.imported_count -ne $BulkDownloadTrackCount) {
        throw "Expected $BulkDownloadTrackCount isolated synthetic tracks, received $($imported.imported_count)."
    }
    if ($BulkDownloadTrackCount -eq 0 -and $imported.imported_count -ne 1) {
        throw "Expected one isolated synthetic track import, received $($imported.imported_count)."
    }
    $fixtureTrackId = [string]$imported.imported[0].track_id
    $eventJson = @{ events = @(@{
        id = [guid]::NewGuid().ToString('N')
        track_id = $fixtureTrackId
        event_type = 'played'
        listened_ms = 5000
        occurred_at = [DateTimeOffset]::UtcNow.ToString('o')
    }) } | ConvertTo-Json -Compress -Depth 4
    $eventResult = Invoke-RestMethod -Uri "$hostBaseUrl/api/listening-events" -Method Post -ContentType 'application/json' `
        -Headers @{ Accept = 'application/json' } -Body $eventJson -WebSession $hostSession -SkipCertificateCheck
    if ($eventResult.accepted.Count -ne 1) { throw 'Synthetic listening activity was not accepted for the Android Statistics chart check.' }

    Push-Location $androidRoot
    try {
        $baseUrl = "https://10.0.2.2:$port"
        $certificateBase64 = [Convert]::ToBase64String($certificate.Export([System.Security.Cryptography.X509Certificates.X509ContentType]::Cert))
        $env:JAVA_HOME = 'F:\android_studio\jbr'
        & .\gradlew.bat :app:assembleQa :app:assembleQaAndroidTest --offline --console=plain
        if ($LASTEXITCODE -ne 0) { throw 'Android integration APK assembly failed.' }

        # Every device operation below is pinned to the named emulator. A
        # connected physical phone is never selected or sent an ADB command.
        $appApk = Join-Path $androidRoot 'app\build\outputs\apk\qa\app-qa.apk'
        $testApk = Join-Path $androidRoot 'app\build\outputs\apk\androidTest\qa\app-qa-androidTest.apk'
        & $adb -s $serial install -r $appApk
        if ($LASTEXITCODE -ne 0) { throw "Could not install the QA application on $serial." }
        & $adb -s $serial install -r $testApk
        if ($LASTEXITCODE -ne 0) { throw "Could not install the instrumentation APK on $serial." }

        function Invoke-EmulatorInstrumentation([string]$testClass) {
            $output = & $adb -s $serial shell am instrument -w -r `
                -e class $testClass `
                -e integrationBaseUrl $baseUrl `
                -e integrationCertificateBase64 $certificateBase64 `
                -e integrationUsername $username `
                -e integrationPassword $password `
                -e integrationExpectedTrackCount $(if ($BulkDownloadTrackCount -gt 0) { $BulkDownloadTrackCount } else { 1 }) `
                $runner
            $output | ForEach-Object { Write-Output $_ }
            $joined = $output -join "`n"
            if ($LASTEXITCODE -ne 0 -or $joined -match 'FAILURES!!!|INSTRUMENTATION_RESULT: shortMsg=') {
                throw "Instrumentation failed for $testClass on $serial."
            }
            if ($joined -notmatch 'OK \(\d+ tests?\)') {
                throw "Instrumentation did not report a passing result for $testClass on $serial."
            }
        }

        if ($BulkDownloadTrackCount -gt 0) {
            Invoke-EmulatorInstrumentation 'com.kevin.personalmusic.AndroidBulkDownloadIntegrationTest'
        } elseif (-not $SkipCoreIntegration) {
            Invoke-EmulatorInstrumentation 'com.kevin.personalmusic.FastApiBackendIntegrationTest'
            Invoke-EmulatorInstrumentation 'com.kevin.personalmusic.AndroidLibrarySwipeIntegrationTest'
        } else {
            Invoke-EmulatorInstrumentation 'com.kevin.personalmusic.AndroidLibrarySwipeIntegrationTest'
        }
        if (-not (Test-Path -LiteralPath $fixturePath)) {
            throw 'The original synthetic source file should remain after the import-copy flow.'
        }
        $managedAudioFiles = @(Get-ChildItem -LiteralPath $mediaRoot -File -Recurse -ErrorAction Stop)
        if ($managedAudioFiles.Count -lt 1) {
            throw 'Library-only removal unexpectedly deleted the server-managed synthetic audio file.'
        }
    } finally {
        Pop-Location
    }
} finally {
    if ($serverProcess -and -not $serverProcess.HasExited) { Stop-Process -Id $serverProcess.Id -Force }
    if ($certificate) { $certificate.Dispose() }
    if ($rsa) { $rsa.Dispose() }
    $resolvedTempParent = [System.IO.Path]::GetFullPath([System.IO.Path]::GetTempPath()).TrimEnd([System.IO.Path]::DirectorySeparatorChar, [System.IO.Path]::AltDirectorySeparatorChar)
    $resolvedTemporaryRoot = [System.IO.Path]::GetFullPath($temporaryRoot)
    $resolvedParent = [System.IO.Path]::GetFullPath((Split-Path -Parent $resolvedTemporaryRoot)).TrimEnd([System.IO.Path]::DirectorySeparatorChar, [System.IO.Path]::AltDirectorySeparatorChar)
    $temporaryLeaf = Split-Path -Leaf $resolvedTemporaryRoot
    if ($resolvedParent -eq $resolvedTempParent -and $temporaryLeaf -match '^[0-9a-f]{32}$') {
        Remove-Item -LiteralPath $resolvedTemporaryRoot -Recurse -Force -ErrorAction SilentlyContinue
    } else {
        Write-Warning "Skipped cleanup because the generated QA temporary path did not match the validated temp-directory pattern: $resolvedTemporaryRoot"
    }
}
