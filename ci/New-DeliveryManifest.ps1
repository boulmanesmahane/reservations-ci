$ErrorActionPreference = 'Stop'
. "$PSScriptRoot/ReleaseChecks.ps1"
$digest = (Get-Content -LiteralPath 'target/delivery/oci-digest.txt' -Raw).Trim()
Assert-OciDigest $env:OCI_DIGEST $digest
$manifest = [ordered]@{
    schemaVersion = 1
    type = 'jenkins-build-manifest'
    source = $env:OCI_SOURCE
    commit = $env:OCI_REVISION
    buildNumber = $env:BUILD_NUMBER
    buildUrl = $env:BUILD_URL
    jarSha256 = $env:JAR_SHA256.ToLowerInvariant()
    imageTag = $env:OCI_IMAGE
    imageDigest = $digest
    imageReference = "$env:IMAGE_REPOSITORY@$digest"
    sbom = [ordered]@{
        file = 'image.cdx.json'
        format = 'CycloneDX JSON'
        scope = 'final image filesystem (squashed)'
        sha256 = (Get-FileHash -LiteralPath 'target/delivery/image.cdx.json' -Algorithm SHA256).Hash.ToLowerInvariant()
    }
}
$json = $manifest | ConvertTo-Json -Depth 4
[IO.File]::WriteAllText((Join-Path (Resolve-Path 'target/delivery').ProviderPath 'provenance.json'), $json, [Text.UTF8Encoding]::new($false))
