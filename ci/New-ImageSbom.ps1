param([Parameter(Mandatory)][string]$ImageId)

$ErrorActionPreference = 'Stop'
if ($ImageId -cnotmatch '^sha256:[0-9a-f]{64}$') { throw "Identifiant local de l'image invalide" }
$dockerOptions = @()
if ($env:OCI_DOCKER_ENDPOINT) {
    $env:DOCKER_CONTEXT = $null
    $env:DOCKER_HOST = $null
    $dockerOptions = @('--host', $env:OCI_DOCKER_ENDPOINT)
}
$archive = Join-Path (Resolve-Path target).ProviderPath ('oci-scan-' + [guid]::NewGuid().ToString('N') + '.tar')
try {
    $jarPath = (Resolve-Path 'target/reservations-1.0.0.jar').ProviderPath
    $jarHash = (Get-FileHash -LiteralPath $jarPath -Algorithm SHA256).Hash
    $embedded = docker.exe @dockerOptions run --rm --pull=never --entrypoint sha256sum $ImageId /app/reservations.jar
    if ($LASTEXITCODE -ne 0 -or ($embedded -split '\s+')[0] -ne $jarHash) {
        throw "Les métadonnées Maven ne correspondent pas au JAR de l'image"
    }
    docker.exe @dockerOptions image save --output $archive $ImageId
    if ($LASTEXITCODE -ne 0) { throw "Export local de l'image impossible" }

    $sbom = docker.exe @dockerOptions run --rm --network none -e SYFT_CHECK_FOR_APP_UPDATE=false `
        --mount "type=bind,source=$archive,target=/image.tar,readonly" `
        anchore/syft:v1.38.0 scan docker-archive:/image.tar --scope squashed -o cyclonedx-json
    if ($LASTEXITCODE -ne 0) { throw 'Génération du SBOM CycloneDX impossible' }
    $json = $sbom -join [Environment]::NewLine
    $parsed = $json | ConvertFrom-Json
    if ($parsed.bomFormat -ne 'CycloneDX' -or !$parsed.components.Count) { throw 'SBOM CycloneDX vide ou invalide' }

    # Shade fusionne les classes, mais conserve certaines coordonnées Maven dans le JAR.
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $jar = [IO.Compression.ZipFile]::OpenRead($jarPath)
    $added = 0
    try {
        $known = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
        foreach ($component in $parsed.components) { if ($component.purl) { [void]$known.Add($component.purl) } }
        foreach ($entry in $jar.Entries) {
            if ($entry.FullName -cnotmatch '^META-INF/maven/[^/]+/[^/]+/pom[.]properties$') { continue }
            $reader = [IO.StreamReader]::new($entry.Open())
            try { $pom = $reader.ReadToEnd() | ConvertFrom-StringData } finally { $reader.Dispose() }
            $group = $pom.groupId
            $name = $pom.artifactId
            $version = $pom.version
            if ($group -cnotmatch '^[A-Za-z0-9_.-]+$' -or $name -cnotmatch '^[A-Za-z0-9_.-]+$' -or
                $version -cnotmatch '^[A-Za-z0-9_.+-]+$') { continue }
            $purl = "pkg:maven/$group/$name@$([Uri]::EscapeDataString($version))"
            if (!$known.Add($purl)) { continue }
            $type = if ($group -ceq 'ma.uca.code212' -and $name -ceq 'reservations') { 'application' } else { 'library' }
            $parsed.components += [ordered]@{
                type = $type; 'bom-ref' = $purl; group = $group; name = $name; version = $version; purl = $purl
            }
            $added++
        }
    } finally { $jar.Dispose() }

    New-Item -ItemType Directory -Path 'target/delivery' -Force | Out-Null
    $json = $parsed | ConvertTo-Json -Depth 100 -Compress
    [IO.File]::WriteAllText((Join-Path (Resolve-Path 'target/delivery').ProviderPath 'image.cdx.json'), $json, [Text.UTF8Encoding]::new($false))
    Write-Output "CycloneDX $($parsed.specVersion) : $($parsed.components.Count) composants, dont $added ajoutés via les métadonnées du JAR validé"
} finally {
    if (Test-Path -LiteralPath $archive) { Remove-Item -LiteralPath $archive -Force }
}
