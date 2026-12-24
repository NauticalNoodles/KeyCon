# Builds PadKeys.apk straight from the Android SDK tools (no Gradle needed).
# Needs: JDK 11+, Android SDK with a platform and build-tools installed.
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$src  = Join-Path $root 'app\src\main'
$out  = Join-Path $root 'build'

$sdk = $env:ANDROID_HOME
if (-not $sdk) { $sdk = $env:ANDROID_SDK_ROOT }
if (-not $sdk) { $sdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
$bt  = (Get-ChildItem (Join-Path $sdk 'build-tools') | Sort-Object { [version]($_.Name -replace '-.*$','') } | Select-Object -Last 1).FullName
$jar = (Get-ChildItem (Join-Path $sdk 'platforms') | Sort-Object { [int]($_.Name -replace '\D','') } | Select-Object -Last 1).FullName + '\android.jar'
Write-Host "build-tools: $bt"
Write-Host "android.jar: $jar"

function Invoke-Tool { param($exe) & $exe @args; if ($LASTEXITCODE -ne 0) { throw "$exe failed ($LASTEXITCODE)" } }

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force "$out\classes", "$out\dex" | Out-Null

# Gradle (AGP 8) wants the package in build.gradle; aapt2 wants it in the manifest.
$manifest = (Get-Content "$src\AndroidManifest.xml" -Raw) -replace '<manifest ', '<manifest package="dev.padkeys" '
[IO.File]::WriteAllText("$out\AndroidManifest.xml", $manifest)

Invoke-Tool "$bt\aapt2.exe" compile --dir "$src\res" -o "$out\res.zip"
Invoke-Tool "$bt\aapt2.exe" link -o "$out\unsigned.apk" -I $jar --manifest "$out\AndroidManifest.xml" `
    --min-sdk-version 21 --target-sdk-version 34 --version-code 1 --version-name 1.0 `
    -A "$src\assets" "$out\res.zip"

$javaFiles = Get-ChildItem "$src\java" -Recurse -Filter *.java | ForEach-Object FullName
Invoke-Tool javac --release 8 -encoding UTF-8 -nowarn -classpath $jar -d "$out\classes" @javaFiles

$classFiles = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
Invoke-Tool "$bt\d8.bat" --release --min-api 21 --lib $jar --output "$out\dex" @classFiles

Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open("$out\unsigned.apk", 'Update')
[void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$out\dex\classes.dex", 'classes.dex')
$zip.Dispose()

Invoke-Tool "$bt\zipalign.exe" -f 4 "$out\unsigned.apk" "$out\aligned.apk"

# Local debug signing key (made once, kept next to the project).
$ks = Join-Path $root 'debug.keystore'
if (-not (Test-Path $ks)) {
    Invoke-Tool keytool -genkeypair -keystore $ks -storepass android -keypass android -alias padkeys `
        -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=PadKeys Debug'
}
Invoke-Tool "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --out "$root\PadKeys.apk" "$out\aligned.apk"

Write-Host "`nBuilt: $root\PadKeys.apk"
