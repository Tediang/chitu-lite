param(
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }),
    [string]$Jdk = $(if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "$env:LOCALAPPDATA\Programs\Android Studio\jbr" }),
    [switch]$Release
)
$ErrorActionPreference = 'Stop'
$projectRoot = [System.IO.Path]::GetFullPath($PSScriptRoot)
$buildRoot = [System.IO.Path]::GetFullPath((Join-Path $projectRoot 'build'))
if (-not $buildRoot.StartsWith($projectRoot + [System.IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Build path escaped the project' }
$toolsRoot = Join-Path $Sdk 'build-tools\36.0.0'
$platformJar = Join-Path $Sdk 'platforms\android-35\android.jar'
$java = Join-Path $Jdk 'bin\java.exe'
$javac = Join-Path $Jdk 'bin\javac.exe'
$jar = Join-Path $Jdk 'bin\jar.exe'
$aapt = Join-Path $toolsRoot 'aapt2.exe'
foreach ($required in @($platformJar,$java,$javac,$jar,$aapt)) { if (-not (Test-Path -LiteralPath $required)) { throw "Missing prerequisite: $required" } }
function Checked { param([string]$Exe,[string[]]$Arguments) & $Exe @Arguments; if ($LASTEXITCODE -ne 0) { throw "Command failed ($LASTEXITCODE): $Exe" } }

$signingEnv = [ordered]@{
    storeFile = 'ANDROID_KEYSTORE_PATH'
    storePassword = 'ANDROID_KEYSTORE_PASSWORD'
    keyAlias = 'ANDROID_KEY_ALIAS'
    keyPassword = 'ANDROID_KEY_PASSWORD'
}
$releaseSigning = @{}
if ($Release) {
    $localProperties = Join-Path $projectRoot 'keystore.properties'
    $useEnvironment = $signingEnv.Values.Where({ [Environment]::GetEnvironmentVariable($_) }).Count -gt 0
    if ($useEnvironment) {
        foreach ($entry in $signingEnv.GetEnumerator()) {
            $releaseSigning[$entry.Key] = [Environment]::GetEnvironmentVariable($entry.Value)
        }
    } elseif (Test-Path -LiteralPath $localProperties -PathType Leaf) {
        foreach ($line in Get-Content -LiteralPath $localProperties -Encoding utf8) {
            if ($line -match '^\s*(storeFile|storePassword|keyAlias|keyPassword)\s*=\s*(.*)$') {
                $releaseSigning[$Matches[1]] = $Matches[2]
            }
        }
    }
    foreach ($entry in $signingEnv.GetEnumerator()) {
        if ([string]::IsNullOrWhiteSpace($releaseSigning[$entry.Key])) {
            throw "Missing release signing setting $($entry.Key) ($($entry.Value))."
        }
    }
    $releaseSigning.storeFile = [System.IO.Path]::GetFullPath($releaseSigning.storeFile, $projectRoot)
    if (-not (Test-Path -LiteralPath $releaseSigning.storeFile -PathType Leaf)) { throw 'Release keystore file not found.' }
}
New-Item -ItemType Directory -Force -Path $buildRoot | Out-Null
$testDir = Join-Path $buildRoot 'tests'
New-Item -ItemType Directory -Force -Path $testDir | Out-Null
$sourceRoot = Join-Path $projectRoot 'app\src\main\java\com\chitu\lite'
$testFiles = @('Protocol.java','SettingsSpec.java','Target.java','GattCompletion.java','KeyEnvelope.java','VehicleIdentity.java') | ForEach-Object { Join-Path $sourceRoot $_ }
$testFiles += Join-Path $projectRoot 'app\src\test\java\com\chitu\lite\ProtocolVectors.java'
$testFiles += Join-Path $projectRoot 'app\src\test\java\com\chitu\lite\KeyEnvelopeChecks.java'
Checked $javac (@('-encoding','UTF-8','--release','17','-d',$testDir) + $testFiles)
Checked $java @('-ea','-cp',$testDir,'com.chitu.lite.ProtocolVectors')
Checked $java @('-ea','-cp',$testDir,'com.chitu.lite.KeyEnvelopeChecks')
$resZip = Join-Path $buildRoot 'resources.zip'
Checked $aapt @('compile','--dir',(Join-Path $projectRoot 'app\src\main\res'),'-o',$resZip)
$generated = Join-Path $buildRoot 'generated'
New-Item -ItemType Directory -Force -Path $generated | Out-Null
$baseApk = Join-Path $buildRoot 'base.apk'
$manualManifest = Join-Path $buildRoot 'AndroidManifest.xml'
$manifestSource = [System.IO.File]::ReadAllText((Join-Path $projectRoot 'app\src\main\AndroidManifest.xml'))
[System.IO.File]::WriteAllText($manualManifest,$manifestSource.Replace('<manifest ','<manifest package="com.chitu.lite" '),[System.Text.UTF8Encoding]::new($false))
Checked $aapt @('link','-I',$platformJar,'--manifest',$manualManifest,'--java',$generated,'--min-sdk-version','31','--target-sdk-version','35','--version-code','7','--version-name','0.2.0','-o',$baseApk,$resZip)
$classes = Join-Path $buildRoot 'classes'
if (Test-Path -LiteralPath $classes) {
    $resolvedClasses = [System.IO.Path]::GetFullPath($classes)
    if (-not $resolvedClasses.StartsWith($buildRoot + [System.IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Invalid classes path' }
    Remove-Item -LiteralPath $resolvedClasses -Recurse -Force
}
New-Item -ItemType Directory -Force -Path $classes | Out-Null
$sources = @(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'app\src\main\java') -Recurse -Filter '*.java' | ForEach-Object FullName)
$sources += @(Get-ChildItem -LiteralPath $generated -Recurse -Filter '*.java' | ForEach-Object FullName)
$dependencies=@(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'libs') -Filter '*.jar' | ForEach-Object FullName)
$compilePath=(@($platformJar)+$dependencies)-join ';'
Checked $javac (@('-encoding','UTF-8','--release','17','-classpath',$compilePath,'-d',$classes) + $sources)
$classJar = Join-Path $buildRoot 'classes.jar'
Checked $jar @('--create','--file',$classJar,'-C',$classes,'.')
$dexDir = Join-Path $buildRoot 'dex'
New-Item -ItemType Directory -Force -Path $dexDir | Out-Null
Checked $java (@('-cp',(Join-Path $toolsRoot 'lib\d8.jar'),'com.android.tools.r8.D8','--release','--min-api','31','--lib',$platformJar,'--output',$dexDir,$classJar)+$dependencies)
$unsigned = Join-Path $buildRoot 'chitu-lite-unsigned.apk'
Copy-Item -LiteralPath $baseApk -Destination $unsigned -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = [System.IO.Compression.ZipFile]::Open($unsigned,[System.IO.Compression.ZipArchiveMode]::Update)
try { [System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($archive,(Join-Path $dexDir 'classes.dex'),'classes.dex',[System.IO.Compression.CompressionLevel]::Optimal) | Out-Null } finally { $archive.Dispose() }
$aligned = Join-Path $buildRoot 'chitu-lite-aligned.apk'
Checked (Join-Path $toolsRoot 'zipalign.exe') @('-f','4',$unsigned,$aligned)
$apksigner = Join-Path $toolsRoot 'lib\apksigner.jar'
if ($Release) {
    $apk = Join-Path $buildRoot 'chitu-lite-0.2.0-release.apk'
    # apksigner reads passwords from the child process environment.
    $passwordVariables = @($signingEnv.storePassword, $signingEnv.keyPassword)
    $previousPasswords = @{}
    foreach ($variable in $passwordVariables) { $previousPasswords[$variable] = [Environment]::GetEnvironmentVariable($variable) }
    try {
        [Environment]::SetEnvironmentVariable($signingEnv.storePassword, $releaseSigning.storePassword)
        [Environment]::SetEnvironmentVariable($signingEnv.keyPassword, $releaseSigning.keyPassword)
        Checked $java @('-jar',$apksigner,'sign','--ks',$releaseSigning.storeFile,'--ks-key-alias',$releaseSigning.keyAlias,'--ks-pass',"env:$($signingEnv.storePassword)",'--key-pass',"env:$($signingEnv.keyPassword)",'--out',$apk,$aligned)
    } finally {
        foreach ($variable in $passwordVariables) { [Environment]::SetEnvironmentVariable($variable, $previousPasswords[$variable]) }
    }
} else {
    $keyFile = Join-Path $buildRoot 'local-debug.jks'
    if (-not (Test-Path -LiteralPath $keyFile)) {
        Checked (Join-Path $Jdk 'bin\keytool.exe') @('-genkeypair','-keystore',$keyFile,'-storepass','android','-keypass','android','-alias','chitu-local','-keyalg','RSA','-keysize','2048','-validity','10000','-dname','CN=Chitu Lite Local Development')
    }
    $apk = Join-Path $buildRoot 'chitu-lite-0.2.0.apk'
    Checked $java @('-jar',$apksigner,'sign','--ks',$keyFile,'--ks-key-alias','chitu-local','--ks-pass','pass:android','--key-pass','pass:android','--out',$apk,$aligned)
}
Checked $java @('-jar',$apksigner,'verify','--verbose','--print-certs',$apk)
Get-Item -LiteralPath $apk | Select-Object FullName,Length
Get-FileHash -LiteralPath $apk -Algorithm SHA256
