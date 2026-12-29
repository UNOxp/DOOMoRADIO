param(
    [string]$Sdk=$env:ANDROID_HOME,
    [string]$Jdk=$env:JAVA_HOME,
    [string]$Keys=$env:KOMPROM_KEYSTORE
)
$ErrorActionPreference='Stop'
if(!$Sdk){$Sdk=$env:ANDROID_SDK_ROOT}
if(!$Jdk){$Jdk=Split-Path (Split-Path (Get-Command javac.exe).Source)}
if(!$Sdk){throw 'Set ANDROID_HOME to your Android SDK'}
$tools=Join-Path $Sdk 'build-tools/35.0.0'
$platform=Join-Path $Sdk 'platforms/android-35/android.jar'
if(!(Test-Path $platform)){
    $tools=Join-Path $Sdk 'android-15'
    $platform=Join-Path $Sdk 'android-35/android.jar'
}
$bin=Join-Path $Jdk 'bin'
$work='.build/run-'+[guid]::NewGuid().ToString('N')
$apk='downloads/KOMPROM-v03.apk'
function Check-Result {if($LASTEXITCODE -ne 0){throw "Android build failed ($LASTEXITCODE)"}}
Push-Location -LiteralPath (Split-Path $PSScriptRoot)
try{
    $null=New-Item -ItemType Directory -Force "$work/classes","$work/dex","$work/gen",'downloads'
    & "$tools/aapt2.exe" compile --dir android/res -o "$work/res.zip"
    Check-Result
    & "$tools/aapt2.exe" link -o "$work/base.apk" --java "$work/gen" -A android/assets -I $platform --manifest android/AndroidManifest.xml "$work/res.zip"
    Check-Result
    $sources=(Get-ChildItem 'android/*.java').FullName
    & "$bin/javac.exe" -encoding UTF-8 --release 8 -classpath $platform -d "$work/classes" "$work/gen/ru/komprom/radio/R.java" $sources
    Check-Result
    & "$bin/jar.exe" cf "$work/app.jar" -C "$work/classes" .
    Check-Result
    & "$bin/java.exe" -cp "$tools/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $platform --output "$work/dex" "$work/app.jar"
    Check-Result
    & "$bin/jar.exe" uf "$work/base.apk" -C "$work/dex" classes.dex
    Check-Result
    & "$tools/zipalign.exe" -f 4 "$work/base.apk" "$work/aligned.apk"
    Check-Result
    if(!$Keys){
        $Keys='.build/local.p12'
        if(!(Test-Path $Keys)){
            & "$bin/keytool.exe" -genkeypair -keystore $Keys -storetype PKCS12 -alias receiver -dname 'CN=Komprom Local Build' -keyalg RSA -keysize 2048 -validity 10000
            Check-Result
        }
    }
    $options=@()
    if($env:KOMPROM_STOREPASS){$options=@('--ks-pass','env:KOMPROM_STOREPASS','--key-pass','env:KOMPROM_STOREPASS')}
    & "$bin/java.exe" -jar "$tools/lib/apksigner.jar" sign --ks $Keys @options --v4-signing-enabled false --out $apk "$work/aligned.apk"
    Check-Result
    & "$bin/java.exe" -jar "$tools/lib/apksigner.jar" verify --verbose $apk
    Check-Result
    & "$tools/zipalign.exe" -c 4 $apk
    Check-Result
    & "$tools/aapt2.exe" dump badging $apk | Select-String 'package:|targetSdkVersion|sdkVersion|launchable-activity'
    Check-Result
}finally{Pop-Location}
