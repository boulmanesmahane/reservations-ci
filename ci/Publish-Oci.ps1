param([switch]$VerifyOnly)

$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/ReleaseChecks.ps1"

function Invoke-RegistryDocker([string[]]$Arguments) {
    $ErrorActionPreference = 'Continue'
    for ($attempt = 1; $attempt -le 3; $attempt++) {
        $lines = & docker.exe --config $config --host $endpoint @Arguments 2>&1
        $code = $LASTEXITCODE
        $output = $lines -join [Environment]::NewLine
        if ($code -eq 0) { return $output }
        if (!(Test-TransientRegistryError $output)) {
            throw "Docker $($Arguments[0]) en échec (code $code, refus ou erreur non transitoire)"
        }
        if ($attempt -eq 3) { throw "Docker $($Arguments[0]) en échec après trois tentatives réseau" }
        Write-Output "Erreur réseau transitoire ($attempt/3), nouvelle tentative" | Out-Host
        Start-Sleep -Seconds (2 * $attempt)
    }
}

function Get-RemoteDigest {
    $manifest = Invoke-RegistryDocker @('buildx', 'imagetools', 'inspect', $env:OCI_IMAGE, '--format', '{{json .Manifest}}')
    try { return ($manifest | ConvertFrom-Json).digest }
    catch { throw 'Manifeste GHCR illisible' }
}

if ($env:CHANGE_ID -or $env:BRANCH_NAME -cnotin 'main','feat/code212-projets') {
    throw 'Branche ou demande de changement non autorisée pour GHCR'
}
if ($env:GHCR_USERNAME -cnotmatch '^[A-Za-z0-9-]+\z' -or $env:GHCR_TOKEN -cnotmatch '^[!-~]+\z') {
    throw 'Credential GHCR absent ou invalide'
}
$endpoint = $env:OCI_DOCKER_ENDPOINT
if ($endpoint -cnotmatch '^npipe:////[.]/pipe/[A-Za-z0-9_.-]+$') { throw 'Endpoint Docker Windows inattendu' }
$env:DOCKER_CONTEXT = $null
$env:DOCKER_HOST = $null
$env:DOCKER_AUTH_CONFIG = $null

$config = Join-Path ([IO.Path]::GetTempPath()) ('code212-ghcr-' + [guid]::NewGuid().ToString('N'))
$acl = [Security.AccessControl.DirectorySecurity]::new()
$acl.SetAccessRuleProtection($true, $false)
$sid = [Security.Principal.WindowsIdentity]::GetCurrent().User
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
    $sid, 'FullControl', 'ContainerInherit, ObjectInherit', 'None', 'Allow'))
[IO.Directory]::CreateDirectory($config, $acl) | Out-Null
try {
    $bytes = [Text.Encoding]::ASCII.GetBytes($env:GHCR_USERNAME + ':' + $env:GHCR_TOKEN)
    $env:GHCR_TOKEN = $null
    try { $auth = [Convert]::ToBase64String($bytes) }
    finally { [Array]::Clear($bytes, 0, $bytes.Length) }
    $json = @{ auths = @{ 'ghcr.io' = @{ auth = $auth } } } | ConvertTo-Json -Depth 4 -Compress
    [IO.File]::WriteAllText((Join-Path $config 'config.json'), $json, [Text.UTF8Encoding]::new($false))
    $auth = $null
    $json = $null

    $engine = Invoke-RegistryDocker @('info', '--format', '{{.ID}}')
    if (!$env:OCI_ENGINE_ID -or $engine.Trim() -cne $env:OCI_ENGINE_ID) { throw 'Moteur Docker inattendu' }
    if ($VerifyOnly) {
        $candidate = Get-RemoteDigest
        Assert-OciDigest $env:OCI_DIGEST $candidate
        Write-Output "Contrôle de promotion OCI réussi : $candidate"
        return
    }

    $localId = Invoke-RegistryDocker @('image', 'inspect', '--format', '{{.Id}}', $env:OCI_IMAGE)
    if ($localId.Trim() -cne $env:OCI_LOCAL_ID) { throw 'Le tag local désigne une autre image que celle validée' }
    $push = Invoke-RegistryDocker @('push', $env:OCI_IMAGE)
    $reported = [regex]::Match($push, 'digest: (sha256:[0-9a-f]{64})')
    $candidate = Get-RemoteDigest
    Assert-OciDigest $reported.Groups[1].Value $candidate

    New-Item -ItemType Directory -Path 'target/delivery' -Force | Out-Null
    Set-Content -LiteralPath 'target/delivery/oci-digest.txt' -Encoding Ascii -Value $candidate
    Write-Output "Commit $env:OCI_REVISION ; build Jenkins $env:BUILD_NUMBER ; image $env:IMAGE_REPOSITORY@$candidate"
} finally {
    $resolved = (Resolve-Path -LiteralPath $config).ProviderPath
    if ($resolved -ne $config) { throw 'Chemin temporaire Docker inattendu' }
    Remove-Item -LiteralPath $resolved -Recurse -Force
}
