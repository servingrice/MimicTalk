#requires -Version 7.0
# Use an emulator with synthetic data. Does not install or clear Dev or release.
param([Parameter(Mandatory)][ValidatePattern('^emulator-\d+$')][string]$Serial)
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    . ./toolchain.ps1
    function Assert-CheckCommand { if ($LASTEXITCODE) { throw "Failed with exit code $LASTEXITCODE" } }
    $bt = "$sdk/build-tools/36.0.0"
    $jar = "$sdk/platforms/android-36/android.jar"
    $pkg = 'jp.local.probe.nextcheck'
    $out = 'unit/device'
    if ((adb -s $Serial shell getprop ro.kernel.qemu).Trim() -ne '1') { throw 'Use a disposable emulator' }
    if (!(Test-Path classes48/dev-manifest.xml) -or !(Test-Path dev.jks)) { throw 'Build with ./dev.ps1 first' }
    New-Item -Force -ItemType Directory "$out/classes","$out/dex" | Out-Null
    # Only the test package contains this activity. Exclude it from app.jar.
    javac -encoding UTF-8 -source 11 -target 11 -classpath "$jar;app.jar;rtc/classes.jar" -d "$out/classes" DeviceFeaturesTest.java
    Assert-CheckCommand
    jar cf "$out/device.jar" -C "$out/classes" jp
    Assert-CheckCommand
    & "$bt/d8.bat" --min-api 30 --lib $jar --classpath app.jar --output "$out/dex" "$out/device.jar"
    Assert-CheckCommand
    Copy-Item "$out/dex/classes.dex" "$out/dex/classes2.dex" -Force
    [xml]$xml = Get-Content classes48/dev-manifest.xml -Raw -Encoding utf8
    if ($xml.manifest.package -ne 'jp.local.probe.dev') { throw 'Expected the Dev manifest' }
    $xml.manifest.package = $pkg
    $ns = 'http://schemas.android.com/apk/res/android'
    $null = $xml.manifest.application.SetAttribute('label',$ns,'Mimic Talk Check')
    $test = $xml.CreateElement('activity')
    $null = $test.SetAttribute('name',$ns,'jp.local.probe.DeviceFeaturesTest')
    $null = $test.SetAttribute('exported',$ns,'true')
    $null = $xml.manifest.application.AppendChild($test)
    $xml.Save("$PSScriptRoot/$out/test.xml")
    & "$bt/aapt2.exe" link -o "$out/base.apk" -I $jar --manifest "$out/test.xml" -A assets resources.zip
    Assert-CheckCommand
    jar uf "$out/base.apk" -C dual classes.dex -C dual lib -C "$out/dex" classes2.dex
    Assert-CheckCommand
    & "$bt/zipalign.exe" -f -P 16 4 "$out/base.apk" "$out/aligned.apk"
    Assert-CheckCommand
    & "$bt/apksigner.bat" sign --ks dev.jks --ks-pass pass:android --out "$out/check.apk" "$out/aligned.apk"
    Assert-CheckCommand
    adb -s $Serial install --no-incremental -r "$out/check.apk"
    Assert-CheckCommand
    $run = [guid]::NewGuid().ToString('N')
    adb -s $Serial shell am start -W -n "$pkg/jp.local.probe.DeviceFeaturesTest" --es run $run
    Assert-CheckCommand
    for ($attempt = 0; $attempt -lt 20; $attempt++) {
        $result = adb -s $Serial logcat -d -s MTCheck | Select-String -SimpleMatch $run
        if ($result -match 'PASS') { Write-Host $result; return }
        if ($result -match 'FAIL') { break }
        Start-Sleep -Milliseconds 500
    }
    throw 'Device check failed or timed out. Inspect adb logcat -s MTCheck'
} finally { Pop-Location }
