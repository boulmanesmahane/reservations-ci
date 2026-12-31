$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/ReleaseChecks.ps1"

$digest = 'sha256:' + ('a' * 64)
Assert-OciDigest $digest $digest
Write-Output 'PASS : digest identique accepté'

try {
    Assert-OciDigest $digest ('sha256:' + ('b' * 64))
    throw 'Le digest divergent aurait dû être refusé'
} catch {
    if ($_.Exception.Message -notlike 'Digest OCI différent*') { throw }
}
Write-Output 'PASS : digest divergent bloqué'

if (!(Test-TransientRegistryError 'net/http: TLS handshake timeout')) { throw 'Le timeout doit être retenté' }
if (Test-TransientRegistryError 'denied: permission_denied (HTTP 403, upstream 503)') { throw 'Un refus ne doit jamais être retenté' }
Write-Output 'PASS : distinction entre panne transitoire et refus'
