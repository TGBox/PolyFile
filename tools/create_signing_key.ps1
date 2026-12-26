<#
Creates the key that signs PolyFile releases and stores it as GitHub secrets.
Needs Git for Windows (contains openssl) and the GitHub CLI (gh) with an active login.
The key is saved outside of the repository and never overwritten.
#>
param([string]$Folder = (Join-Path $env:USERPROFILE 'PolyFile-Signatur'))

$ErrorActionPreference = 'Stop'
$OutputEncoding = New-Object System.Text.ASCIIEncoding
$repository = 'TGBox/PolyFile'
$keystore = Join-Path $Folder 'polyfile.p12'

function ConvertTo-PlainText([Security.SecureString]$Value) {
    (New-Object System.Net.NetworkCredential('', $Value)).Password
}

function Assert-Success([string]$Message) {
    if ($LASTEXITCODE -ne 0) { throw $Message }
}

$git = Get-Command git -ErrorAction SilentlyContinue
if (-not $git) { throw 'Git für Windows wurde nicht gefunden.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Die GitHub CLI (gh) wurde nicht gefunden.' }
$gitRoot = Split-Path (Split-Path $git.Source)
$openssl = @("$gitRoot\mingw64\bin\openssl.exe", "$gitRoot\usr\bin\openssl.exe", "$gitRoot\..\usr\bin\openssl.exe") |
    Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $openssl) { throw 'openssl wurde im Git-Ordner nicht gefunden.' }

$isNew = -not (Test-Path $keystore)
if ($isNew) {
    Write-Host 'Wähle ein Passwort für den Signaturschlüssel (mindestens 12 Zeichen, ohne Umlaute und Leerzeichen).'
} else {
    Write-Host "Der vorhandene Schlüssel $keystore wird verwendet."
}
$password = ConvertTo-PlainText (Read-Host 'Passwort' -AsSecureString)
if ($isNew) {
    if ($password -cnotmatch '^[\x21-\x7E]{12,}$') { throw 'Das Passwort ist zu kurz oder enthält nicht erlaubte Zeichen.' }
    if ($password -cne (ConvertTo-PlainText (Read-Host 'Passwort wiederholen' -AsSecureString))) {
        throw 'Die Passwörter stimmen nicht überein.'
    }
}

$temporaryKey = Join-Path $Folder 'key.tmp'
$certificate = Join-Path $Folder 'certificate.tmp'
$env:POLYFILE_SIGNING_PASSWORD = $password
try {
    if ($isNew) {
        New-Item -ItemType Directory -Force $Folder | Out-Null
        & $openssl req -x509 -newkey rsa:4096 -sha256 -days 10950 -subj '/CN=PolyFile' `
            -keyout $temporaryKey -out $certificate -passout env:POLYFILE_SIGNING_PASSWORD
        Assert-Success 'Der Schlüssel konnte nicht erstellt werden.'
        & $openssl pkcs12 -export -name polyfile -inkey $temporaryKey -in $certificate -out $keystore `
            -keypbe AES-256-CBC -certpbe AES-256-CBC -macalg sha256 `
            -passin env:POLYFILE_SIGNING_PASSWORD -passout env:POLYFILE_SIGNING_PASSWORD
        Assert-Success 'Die Schlüsseldatei konnte nicht erstellt werden.'
    }
    & $openssl pkcs12 -in $keystore -noout -passin env:POLYFILE_SIGNING_PASSWORD
    Assert-Success 'Das Passwort passt nicht zur Schlüsseldatei.'

    [Convert]::ToBase64String([IO.File]::ReadAllBytes($keystore)) |
        gh secret set SIGNING_KEYSTORE_BASE64 --repo $repository
    Assert-Success 'Der Schlüssel konnte nicht bei GitHub hinterlegt werden.'
    $password | gh secret set SIGNING_KEYSTORE_PASSWORD --repo $repository
    Assert-Success 'Das Passwort konnte nicht bei GitHub hinterlegt werden.'
} finally {
    Remove-Item Env:POLYFILE_SIGNING_PASSWORD
    Remove-Item $temporaryKey, $certificate -ErrorAction SilentlyContinue
}

Write-Host ''
Write-Host 'Fertig. GitHub kann PolyFile jetzt signieren.'
Write-Host "Sichere diese Datei und dein Passwort an einem zweiten Ort: $keystore"
Write-Host 'Ohne beides sind keine Updates für installierte Versionen mehr möglich.'
