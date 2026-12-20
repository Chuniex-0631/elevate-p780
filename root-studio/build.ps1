param(
    [string]$AndroidHome = $env:ANDROID_HOME,
    [string]$NdkHome = $env:ANDROID_NDK_HOME
)
$ErrorActionPreference = 'Continue'
$root = $PSScriptRoot
if (!$AndroidHome) { $AndroidHome = Join-Path (Split-Path -Parent $root) 'sdk' }
if (!$NdkHome) { $NdkHome = Join-Path (Split-Path -Parent $root) 'ndk\android-ndk-r26d' }
$sdk = $AndroidHome
$tools = Join-Path $sdk 'build-tools\android-15'
$androidJar = Join-Path $sdk 'platform\android-35\android.jar'
if (!(Test-Path -LiteralPath $tools)) { throw 'Android build-tools 35 not found. Pass -AndroidHome.' }
if (!(Test-Path -LiteralPath $androidJar)) { throw 'Android platform 35 android.jar not found. Pass -AndroidHome.' }
$bypassJar = Join-Path $root 'libs\classes.jar'
$bcJars = @('bcprov-jdk18on-1.80.jar','bcpkix-jdk18on-1.80.jar','bcutil-jdk18on-1.80.jar') | ForEach-Object { Join-Path $root ('libs\' + $_) }
$out = Join-Path $root 'build'
$dist = Join-Path $root 'dist'
if (Test-Path -LiteralPath $out) { Remove-Item -LiteralPath $out -Recurse -Force }
New-Item -ItemType Directory -Force (Join-Path $out 'classes'),(Join-Path $out 'dex'),(Join-Path $out 'gen'),$dist | Out-Null
& (Join-Path $tools 'aidl.exe') ('-p' + (Join-Path $sdk 'platform\android-35\framework.aidl')) ('-I' + (Join-Path $root 'aidl')) ('-o' + (Join-Path $out 'gen')) (Join-Path $root 'aidl\com\p780\wirelessprobe\IRootBroker.aidl')
if ($LASTEXITCODE -ne 0) { throw 'aidl failed' }
$ndkClang = Join-Path $NdkHome 'toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android21-clang.cmd'
if (!(Test-Path -LiteralPath $ndkClang)) { throw 'NDK r26d clang not found. Pass -NdkHome.' }
& $ndkClang -O2 -shared -fPIC -Wall -Wextra (Join-Path $root 'native\p780_export.c') -o (Join-Path $out 'libp780export.so')
if ($LASTEXITCODE -ne 0) { throw 'native bridge build failed' }
& (Join-Path $tools 'aapt2.exe') compile --dir (Join-Path $root 'res') -o (Join-Path $out 'compiled-res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 resource compile failed' }
& (Join-Path $tools 'aapt2.exe') link -o (Join-Path $out 'base.apk') -I $androidJar --manifest (Join-Path $root 'AndroidManifest.xml') -A (Join-Path $root 'assets') --java (Join-Path $out 'gen') --min-sdk-version 30 --target-sdk-version 30 --version-code 10 --version-name '1.0.0' (Join-Path $out 'compiled-res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 failed' }
$sources = @(Get-ChildItem -Recurse (Join-Path $root 'java'),(Join-Path $out 'gen') -Filter *.java | ForEach-Object FullName)
$classpath = (@($androidJar,$bypassJar) + $bcJars) -join [IO.Path]::PathSeparator
& javac --release 8 -encoding UTF-8 -classpath $classpath -d (Join-Path $out 'classes') $sources
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
$classes = @(Get-ChildItem -Recurse (Join-Path $out 'classes') -Filter *.class | ForEach-Object FullName)
& (Join-Path $tools 'd8.bat') --lib $androidJar --min-api 30 --output (Join-Path $out 'dex') $classes $bypassJar @bcJars
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [IO.Compression.ZipFile]::Open((Join-Path $out 'base.apk'),'Update')
try {
 $stream=$zip.CreateEntry('classes.dex').Open()
 try {$data=[IO.File]::ReadAllBytes((Join-Path $out 'dex\classes.dex'));$stream.Write($data,0,$data.Length)} finally {$stream.Dispose()}
 $lib=$zip.CreateEntry('lib/arm64-v8a/libadb.so')
 $ls=$lib.Open(); try {$ld=[IO.File]::ReadAllBytes((Join-Path $root 'libs\libadb.so'));$ls.Write($ld,0,$ld.Length)} finally {$ls.Dispose()}
 $exp=$zip.CreateEntry('lib/arm64-v8a/libp780export.so')
 $es=$exp.Open(); try {$ed=[IO.File]::ReadAllBytes((Join-Path $out 'libp780export.so'));$es.Write($ed,0,$ed.Length)} finally {$es.Dispose()}
} finally {$zip.Dispose()}
& (Join-Path $tools 'zipalign.exe') -f -p 4 (Join-Path $out 'base.apk') (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }
$final = Join-Path $dist 'P780-RootStudio-1.0.0.apk'
$keyDir = Join-Path $root 'keys'
New-Item -ItemType Directory -Force $keyDir | Out-Null
$key = Join-Path $keyDir 'p780-local-dev.jks'
if (!(Test-Path -LiteralPath $key)) {
    & keytool -genkeypair -keystore $key -storepass android -keypass android -alias p780dev -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=P780 Root Studio Local Dev, O=Research, C=CN'
    if ($LASTEXITCODE -ne 0) { throw 'local key generation failed' }
}
& (Join-Path $tools 'apksigner.bat') sign --ks $key --ks-key-alias p780dev --ks-pass pass:android --key-pass pass:android --out $final (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'sign failed' }
& (Join-Path $tools 'apksigner.bat') verify $final
if ($LASTEXITCODE -ne 0) { throw 'verify failed' }
Write-Host "PROBE APK: $final"
Get-FileHash -Algorithm SHA256 -LiteralPath $final
