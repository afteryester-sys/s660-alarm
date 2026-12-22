$ErrorActionPreference = "Stop"

$proj = Split-Path -Parent $MyInvocation.MyCommand.Path
$sdk = "D:\Android\Sdk"
$buildTools = "$sdk\build-tools\34.0.0"
$androidJar = "$sdk\platforms\android-34\android.jar"
$jdkBin = "C:\Program Files\Microsoft\jdk-17.0.20.101-hotspot\bin"

$aapt2 = "$buildTools\aapt2.exe"
$d8 = "$buildTools\d8.bat"
$zipalign = "$buildTools\zipalign.exe"
$apksigner = "$buildTools\apksigner.bat"
$javac = "$jdkBin\javac.exe"
$keytool = "$jdkBin\keytool.exe"

$manifest = "$proj\app\src\main\AndroidManifest.xml"
$resDir = "$proj\app\src\main\res"
$javaDir = "$proj\app\src\main\java"
$out = "$proj\build"
$gen = "$out\gen"
$classes = "$out\classes"
$dexDir = "$out\dex"

if (Test-Path $out) { Remove-Item -Recurse -Force $out }
New-Item -ItemType Directory -Force -Path $gen, $classes, $dexDir, "$proj\releases" | Out-Null

# Persistent signing keystore (must stay identical across OTA updates!)
$keystore = "$proj\s660-alarm.jks"
if (-not (Test-Path $keystore)) {
    Write-Host "Generating persistent release keystore..."
    & $keytool -genkeypair -v -keystore $keystore -storepass "s660alarm2026" -keypass "s660alarm2026" `
        -alias "s660alarm" -keyalg RSA -keysize 2048 -validity 10000 `
        -dname "CN=S660 Alarm, O=Afteryester, C=RU" | Out-Null
}

Write-Host "1. Compiling resources (aapt2)..."
& $aapt2 compile --dir $resDir -o "$out\res.zip"
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile failed" }

Write-Host "2. Linking resources + generating R.java..."
& $aapt2 link -I $androidJar --manifest $manifest --java $gen -o "$out\unsigned.apk" "$out\res.zip" --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw "aapt2 link failed" }

Write-Host "3. Compiling Java sources (target 1.7 / API 19 compatible)..."
$javaFiles = @(Get-ChildItem -Recurse -Path $javaDir, $gen -Filter "*.java" | ForEach-Object { $_.FullName })
& $javac -source 1.7 -target 1.7 -encoding UTF-8 -bootclasspath $androidJar -cp $androidJar -d $classes $javaFiles
if ($LASTEXITCODE -ne 0) { throw "javac failed" }

Write-Host "4. Converting bytecode to DEX (d8, min-api 19)..."
$jar = "$jdkBin\jar.exe"
$classesJar = "$out\classes.jar"
& $jar cf $classesJar -C $classes .
if ($LASTEXITCODE -ne 0) { throw "jar failed" }
& $d8 --lib $androidJar --min-api 19 --output $dexDir $classesJar
if ($LASTEXITCODE -ne 0) { throw "d8 failed" }

Write-Host "5. Adding classes.dex to APK..."
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open("$out\unsigned.apk", "Update")
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip, "$dexDir\classes.dex", "classes.dex") | Out-Null
$zip.Dispose()

Write-Host "6. Aligning APK (zipalign)..."
& $zipalign -f 4 "$out\unsigned.apk" "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "zipalign failed" }

Write-Host "7. Signing APK (apksigner v1+v2 for Android 4.4)..."
$finalApk = "$proj\releases\s660-alarm.apk"
& $apksigner sign --ks $keystore --ks-pass "pass:s660alarm2026" --key-pass "pass:s660alarm2026" `
    --ks-key-alias "s660alarm" --v1-signing-enabled true --v2-signing-enabled true `
    --out $finalApk "$out\aligned.apk"
if ($LASTEXITCODE -ne 0) { throw "apksigner failed" }

$size = (Get-Item $finalApk).Length
$sha = (Get-FileHash $finalApk -Algorithm SHA256).Hash.ToLower()
Write-Host "SUCCESS! Built: $finalApk ($size bytes)"
Write-Host "SHA256: $sha"
