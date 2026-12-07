param([string]$Sdk="$env:LOCALAPPDATA\Android\Sdk",[string]$Jdk="$env:LOCALAPPDATA\Programs\Android Studio\jbr")
$ErrorActionPreference='Stop'
$projectRoot=$PSScriptRoot
$out=Join-Path $projectRoot 'build\instrumentation'
New-Item -ItemType Directory -Force -Path $out,(Join-Path $out 'classes'),(Join-Path $out 'dex') | Out-Null
$toolsRoot=Join-Path $Sdk 'build-tools\36.0.0'
$platformJar=Join-Path $Sdk 'platforms\android-35\android.jar'
$java=Join-Path $Jdk 'bin\java.exe'
function Checked { param([string]$Exe,[string[]]$Arguments) & $Exe @Arguments; if($LASTEXITCODE -ne 0){throw "QA build failed: $Exe"} }
$qaSources=@(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'qa-sources') -Filter '*.java' | ForEach-Object FullName)
$dependencies=@(Get-ChildItem -LiteralPath (Join-Path $projectRoot 'libs') -Filter '*.jar' | ForEach-Object FullName)
$qaPath=(@($platformJar,(Join-Path $projectRoot 'build\classes.jar'))+$dependencies)-join ';'
Checked (Join-Path $Jdk 'bin\javac.exe') (@('-encoding','UTF-8','--release','17','-classpath',$qaPath,'-d',(Join-Path $out 'classes'))+$qaSources)
Checked (Join-Path $Jdk 'bin\jar.exe') @('--create','--file',(Join-Path $out 'tests.jar'),'-C',(Join-Path $out 'classes'),'.')
Checked $java @('-cp',(Join-Path $toolsRoot 'lib\d8.jar'),'com.android.tools.r8.D8','--min-api','31','--lib',$platformJar,'--classpath',(Join-Path $projectRoot 'build\classes.jar'),'--output',(Join-Path $out 'dex'),(Join-Path $out 'tests.jar'))
$base=Join-Path $out 'base.apk'
Checked (Join-Path $toolsRoot 'aapt2.exe') @('link','-I',$platformJar,'--manifest',(Join-Path $projectRoot 'qa-sources\AndroidManifest.xml'),'-o',$base)
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[System.IO.Compression.ZipFile]::Open($base,[System.IO.Compression.ZipArchiveMode]::Update)
try{[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,(Join-Path $out 'dex\classes.dex'),'classes.dex') | Out-Null}finally{$zip.Dispose()}
$aligned=Join-Path $out 'aligned.apk'
Checked (Join-Path $toolsRoot 'zipalign.exe') @('-f','4',$base,$aligned)
Checked $java @('-jar',(Join-Path $toolsRoot 'lib\apksigner.jar'),'sign','--ks',(Join-Path $projectRoot 'build\local-debug.jks'),'--ks-key-alias','chitu-local','--ks-pass','pass:android','--key-pass','pass:android','--out',(Join-Path $out 'tests.apk'),$aligned)
Write-Output (Join-Path $out 'tests.apk')
