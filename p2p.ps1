param([switch]$Development)
$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
. ./toolchain.ps1
$bt="$sdk\build-tools\36.0.0"
$jar="$sdk\platforms\android-36\android.jar"
function Assert-ProbeExit {if ($LASTEXITCODE){throw "Exit $LASTEXITCODE"}}
New-Item -Force -ItemType Directory classes48,dual,dual/lib/arm64-v8a,dual/lib/x86_64,assets | Out-Null
Copy-Item nativeBase/libprobe.so dual/lib/arm64-v8a/
Copy-Item nativeX/libprobe.so dual/lib/x86_64/
Copy-Item rtc/jni/arm64-v8a/*.so dual/lib/arm64-v8a/
Copy-Item rtc/jni/x86_64/*.so dual/lib/x86_64/
$qrHash='8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
if (!(Test-Path zxing-core.jar)) {
    Invoke-WebRequest 'https://repo.maven.apache.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar' -OutFile zxing-core.jar
}
if ((Get-FileHash zxing-core.jar -Algorithm SHA256).Hash -ne $qrHash) { throw 'ZXing SHA-256 mismatch' }
Copy-Item llama/LICENSE assets/llama-license.txt
$apk = 'Mimic-Talk-v5.5.apk'
$keyStore = $env:MIMIC_KEYSTORE
if (!$Development -and (!$keyStore -or !$env:MIMIC_STORE_PASS -or !(Test-Path -LiteralPath $keyStore))) {
    throw 'Set MIMIC_KEYSTORE and MIMIC_STORE_PASS to sign a release, or use dev.ps1.'
}
$manifest = 'AndroidManifest.xml'
if ($Development) {
    $apk = 'Mimic-Talk-dev.apk'
    $keyStore = 'dev.jks'
    $manifest = 'classes48/dev-manifest.xml'
    [xml]$xml = Get-Content AndroidManifest.xml -Raw -Encoding utf8
    $ns = 'http://schemas.android.com/apk/res/android'
    $xml.manifest.package = 'jp.local.probe.dev'
    foreach ($node in $xml.SelectNodes('/manifest/application | /manifest/application/*')) {
        if ($node.GetAttribute('label', $ns) -eq 'Mimic Talk') {
            $null = $node.SetAttribute('label', $ns, 'Mimic Talk Dev')
        }
    }
    $xml.Save((Join-Path $PSScriptRoot $manifest))
}
javac -encoding UTF-8 -source 11 -target 11 -classpath "$jar;rtc/classes.jar;zxing-core.jar" -d classes48 Main.java SettingsScreen.java RoomIcon.java Glyph.java ComputeLifecycle.java ComputePolicy.java Dialect.java LineContinuation.java Lab.java InferService.java PeerService.java MessengerApp.java Wire.java Talk.java InviteQr.java QrScan.java Persona.java AddressTerms.java ChatFormat.java Retrieval.java StyleGuide.java JapaneseReply.java ChatMemory.java Mirror.java Relay.java Discovery.java Mailbox.java Delivery.java MailJob.java Rhythm.java ReplyAlarm.java Conversation.java FollowUp.java LineHistory.java LineImport.java LineShare.java LabScreen.java TabPager.java
Assert-ProbeExit
jar cf app.jar -C classes48 jp
Assert-ProbeExit
& "$bt\d8.bat" --min-api 30 --lib $jar --output dual app.jar rtc/classes.jar zxing-core.jar
Assert-ProbeExit
& "$bt\aapt2.exe" compile --dir res -o resources.zip
Assert-ProbeExit
& "$bt\aapt2.exe" link -o base.apk -I $jar --manifest $manifest -A assets resources.zip
Assert-ProbeExit
jar uf base.apk -C dual classes.dex -C dual lib
Assert-ProbeExit
& "$bt\zipalign.exe" -f -P 16 4 base.apk aligned.apk
Assert-ProbeExit
if($Development -and !(Test-Path $keyStore)){
keytool -genkeypair -alias probe -keystore $keyStore -storepass android -keypass android -keyalg RSA -keysize 3072 -validity 3650 -dname 'CN=S24 Local Test'
Assert-ProbeExit
}
$signing = if ($Development) { @('--ks-pass','pass:android') } else { @('--ks-key-alias','mimic-talk','--ks-pass','env:MIMIC_STORE_PASS') }
& "$bt\apksigner.bat" sign --ks $keyStore @signing --out $apk aligned.apk
Assert-ProbeExit
& "$bt\apksigner.bat" verify --verbose $apk
Assert-ProbeExit
if (!$Development) {
    $cert = & "$bt\apksigner.bat" verify --print-certs $apk
    Assert-ProbeExit
    if ($cert -notcontains 'Signer #1 certificate SHA-256 digest: 4da741533a3d77e55f8650aaee25331286f1a68292ff67c235fe2a8b0615f844') {
        throw 'Unexpected Mimic Talk signing certificate'
    }
}
& "$bt\aapt2.exe" dump badging $apk | Select-String 'package:|native-code|launchable-activity|permission'
Assert-ProbeExit
