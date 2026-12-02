[CmdletBinding()]
param(
    [ValidateSet('All', 'Windows', 'Android')][string]$Platform = 'All',
    [string]$AndroidSdk = $env:ANDROID_HOME,
    [string]$JavaHome = $env:JAVA_HOME,
    [string]$Keystore,
    [string]$KeyAlias = 'pyautogui',
    [switch]$CreateLocalSigningKey
)

$ErrorActionPreference = 'Stop'

function Invoke-Native {
    $File = $args[0]
    $Arguments = $args[1..($args.Count - 1)]
    & $File @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Build tool exited with code ${LASTEXITCODE}: $File" }
}

$root = $PSScriptRoot
$out = Join-Path $root 'out'
New-Item -ItemType Directory -Force $out | Out-Null

if ($Platform -in 'All', 'Windows') {
    $compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
    if (!(Test-Path $compiler)) {
        $compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework\v4.0.30319\csc.exe'
    }
    $source = Get-ChildItem (Join-Path $root 'windows\*.cs') | ForEach-Object FullName
    $options = @('/nologo', '/target:winexe', '/platform:anycpu', '/optimize+', '/warnaserror+',
        "/out:$out\PyAutoGUI-Windows.exe", "/win32manifest:$root\windows\app.manifest",
        '/reference:System.Windows.Forms.dll', '/reference:System.Drawing.dll')
    Invoke-Native $compiler @options @source
}

if ($Platform -in 'All', 'Android') {
    if (!$AndroidSdk) { $AndroidSdk = $env:ANDROID_SDK_ROOT }
    if (!$AndroidSdk) { $AndroidSdk = Join-Path $env:LOCALAPPDATA 'Android\Sdk' }
    if (!$JavaHome) { throw 'Set JAVA_HOME or pass -JavaHome with the path to JDK 17 or later.' }
    $JavaHome = (Resolve-Path $JavaHome).Path
    $androidJar = Join-Path $AndroidSdk 'platforms\android-36\android.jar'
    if (!(Test-Path $androidJar)) { throw 'Install Android SDK Platform 36.' }
    $buildTools = Get-ChildItem (Join-Path $AndroidSdk 'build-tools') -Directory |
        Where-Object { $_.Name -match '^\d+\.\d+\.\d+$' -and [version]$_.Name -ge [version]'35.0.0' } |
        Sort-Object { [version]$_.Name } -Descending | Select-Object -First 1
    if (!$buildTools) { throw 'Install Android SDK Build Tools 35.0.0 or later.' }
    $tools = $buildTools.FullName
    $work = Join-Path $out ('android-build-' + [Guid]::NewGuid().ToString('N'))
    $generated = Join-Path $work 'generated'
    $classes = Join-Path $work 'classes'
    $dex = Join-Path $work 'dex'
    New-Item -ItemType Directory -Force $generated, $classes, $dex | Out-Null
    $resources = Join-Path $work 'resources.zip'
    $unsigned = Join-Path $work 'unsigned.apk'
    $aligned = Join-Path $work 'aligned.apk'
    $previousJava = $env:JAVA_HOME
    $env:JAVA_HOME = $JavaHome
    try {
        Invoke-Native "$tools\aapt2.exe" compile --dir "$root\android\res" -o $resources
        Invoke-Native "$tools\aapt2.exe" link -o $unsigned -I $androidJar --manifest "$root\android\AndroidManifest.xml" --java $generated $resources
        $javaSource = Get-ChildItem "$root\android\src", $generated -Recurse -Filter '*.java' | ForEach-Object FullName
        Invoke-Native "$JavaHome\bin\javac.exe" -encoding UTF-8 --release 8 -classpath $androidJar -d $classes @javaSource
        $bytecode = Join-Path $work 'classes.jar'
        Invoke-Native "$JavaHome\bin\jar.exe" -cf $bytecode -C $classes .
        Invoke-Native "$tools\d8.bat" --release --min-api 26 --lib $androidJar --output $dex $bytecode

        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [IO.Compression.ZipFile]::Open($unsigned, [IO.Compression.ZipArchiveMode]::Update)
        try {
            foreach ($file in (Get-ChildItem $dex -Filter '*.dex')) {
                [IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
                    $zip, $file.FullName, $file.Name, [IO.Compression.CompressionLevel]::NoCompression) | Out-Null
            }
        } finally { $zip.Dispose() }

        $previousPassword = $env:PYAUTOGUI_KEYSTORE_PASSWORD
        try {
            if ($CreateLocalSigningKey -and $Keystore) { throw 'Use -CreateLocalSigningKey or -Keystore.' }
            if (!$Keystore) {
                $keyFolder = Join-Path $root 'keystores'
                $Keystore = Join-Path $keyFolder 'pyautogui.p12'
                $passwordPath = Join-Path $keyFolder 'pyautogui.password'
                if ($CreateLocalSigningKey) {
                    New-Item -ItemType Directory -Force $keyFolder | Out-Null
                    if (!(Test-Path $Keystore)) {
                        if (!(Test-Path $passwordPath)) {
                            $bytes = New-Object byte[] 32
                            $random = [Security.Cryptography.RandomNumberGenerator]::Create()
                            try { $random.GetBytes($bytes) } finally { $random.Dispose() }
                            Set-Content -LiteralPath $passwordPath -Value ([Convert]::ToBase64String($bytes)) -Encoding ascii -NoNewline
                        }
                        $env:PYAUTOGUI_KEYSTORE_PASSWORD = (Get-Content -Raw -LiteralPath $passwordPath).Trim()
                        Invoke-Native "$JavaHome\bin\keytool.exe" -genkeypair -storetype PKCS12 -keystore $Keystore -alias $KeyAlias -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=PyAutoGUI Clicker, O=ilya1410' '-storepass:env' PYAUTOGUI_KEYSTORE_PASSWORD
                    }
                }
                if ((Test-Path $Keystore) -and (Test-Path $passwordPath)) {
                    $env:PYAUTOGUI_KEYSTORE_PASSWORD = (Get-Content -Raw -LiteralPath $passwordPath).Trim()
                }
            }
            if (!(Test-Path $Keystore) -or !$env:PYAUTOGUI_KEYSTORE_PASSWORD) {
                throw 'Supply a keystore and PYAUTOGUI_KEYSTORE_PASSWORD or use -CreateLocalSigningKey.'
            }
            $apk = Join-Path $out 'PyAutoGUI-Android.apk'
            Invoke-Native "$tools\zipalign.exe" -f 4 $unsigned $aligned
            Invoke-Native "$tools\apksigner.bat" sign --ks $Keystore --ks-key-alias $KeyAlias --ks-pass env:PYAUTOGUI_KEYSTORE_PASSWORD --v4-signing-enabled false --out $apk $aligned
            Invoke-Native "$tools\apksigner.bat" verify --verbose $apk
            Invoke-Native "$tools\zipalign.exe" -c 4 $apk
        } finally { $env:PYAUTOGUI_KEYSTORE_PASSWORD = $previousPassword }
    } finally {
        $env:JAVA_HOME = $previousJava
        $resolvedWork = (Resolve-Path -LiteralPath $work).Path
        $resolvedOut = (Resolve-Path -LiteralPath $out).Path
        if ((Split-Path -Parent $resolvedWork) -eq $resolvedOut) {
            Remove-Item -LiteralPath $resolvedWork -Recurse -Force
        }
    }
}

Get-ChildItem $out -File | Where-Object Name -in 'PyAutoGUI-Windows.exe', 'PyAutoGUI-Android.apk' |
    Get-FileHash -Algorithm SHA256 | Format-Table -AutoSize
