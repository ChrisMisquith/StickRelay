# Run after :app:assembleRelease on Windows. Never put the keystore in the checkout.
[CmdletBinding(DefaultParameterSetName = 'Sign')]
param(
    [Parameter(ParameterSetName = 'Create', Mandatory)]
    [switch]$CreateKey,
    [Parameter(ParameterSetName = 'Backup', Mandatory)]
    [string]$BackupTo,
    [string]$BuildToolsVersion = '36.0.0'
)

$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$dir = Join-Path $HOME '.android\StickRelay'
$store = Join-Path $dir 'release.p12'
$secret = Join-Path $dir 'password.dpapi'
$keytool = Join-Path $env:JAVA_HOME 'bin\keytool.exe'
if (!(Test-Path $keytool)) { throw 'Set JAVA_HOME to your JDK.' }

# Keep the password out of command lines, build files and Gradle daemon state.
try {
    if ($CreateKey) {
        if (Test-Path $dir) { throw 'Key folder exists. Do not replace a published key.' }
        New-Item -ItemType Directory -Path $dir | Out-Null
        $sid = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
        & icacls.exe $dir /inheritance:r /grant:r "*$($sid):(OI)(CI)F" | Out-Null
        if ($LASTEXITCODE) { throw 'Cannot secure the signing directory.' }
        $random = New-Object byte[] 48
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($random) } finally { $rng.Dispose() }
        $env:STICKRELAY_KEY_PASS = [Convert]::ToBase64String($random)
        $protected = ConvertTo-SecureString $env:STICKRELAY_KEY_PASS -AsPlainText -Force
        ConvertFrom-SecureString $protected | Set-Content -LiteralPath $secret -Encoding ascii
        & $keytool -genkeypair -keystore $store -storetype PKCS12 -alias stickrelay -keyalg RSA -keysize 4096 -validity 14610 -dname 'CN=StickRelay, O=Chris Misquith' -storepass:env STICKRELAY_KEY_PASS -keypass:env STICKRELAY_KEY_PASS
        if ($LASTEXITCODE) { throw 'Key generation failed.' }
        return
    }

    $protected = Get-Content -LiteralPath $secret -Raw | ForEach-Object { ConvertTo-SecureString $_.Trim() }
    $env:STICKRELAY_KEY_PASS = [Net.NetworkCredential]::new('', $protected).Password
    if ($BackupTo) {
        if (Test-Path -LiteralPath $BackupTo) { throw 'Choose a new backup file.' }
        # keytool prompts privately for an independent, portable backup password.
        & $keytool -importkeystore -srckeystore $store -srcstoretype PKCS12 -srcstorepass:env STICKRELAY_KEY_PASS -destkeystore $BackupTo -deststoretype PKCS12
        if ($LASTEXITCODE) { throw 'Backup failed.' }
        return
    }

    $tools = Join-Path $env:ANDROID_HOME "build-tools\$BuildToolsVersion"
    $apk = Join-Path $root 'app\build\outputs\apk\release\app-release-unsigned.apk'
    $output = Join-Path $root 'app\build\outputs\apk\release\StickRelay.apk'
    & "$tools\zipalign.exe" -c 4 $apk
    if ($LASTEXITCODE) { throw 'Unsigned APK is missing or not aligned.' }
    & "$tools\apksigner.bat" sign --ks $store --ks-key-alias stickrelay --ks-pass env:STICKRELAY_KEY_PASS --key-pass env:STICKRELAY_KEY_PASS --out $output $apk
    if ($LASTEXITCODE) { throw 'Release signing failed.' }
    & "$tools\apksigner.bat" verify --verbose --print-certs $output
    if ($LASTEXITCODE) { throw 'Invalid signature.' }
    Get-FileHash $output
} finally {
    Remove-Item Env:STICKRELAY_KEY_PASS -ErrorAction SilentlyContinue
}
