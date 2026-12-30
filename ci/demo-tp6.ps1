param([string]$Destination = (Join-Path $env:TEMP ("TP6-" + [guid]::NewGuid())))
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot -Parent
$source = Join-Path $root 'target/reservations-1.0.0.jar'
$ref = (Get-FileHash $source -Algorithm SHA256).Hash
New-Item -ItemType Directory $Destination | Out-Null
Write-Output "Dossier=$Destination HEAD=$(git -C $root rev-parse HEAD) SHA256=$ref"
foreach ($name in 'positif','negatif') {
    $dir = Join-Path $Destination $name
    New-Item -ItemType Directory (Join-Path $dir 'target') | Out-Null
    $copy = Join-Path $dir 'target/reservations-1.0.0.jar'
    Copy-Item -LiteralPath $source -Destination $copy
    if ($name -eq 'negatif') {
        [IO.File]::AppendAllText($copy, 'TP6-corruption')
    }
    Push-Location $dir
    try {
        $log = Join-Path $dir 'controle.txt'
        try {
            & "$PSScriptRoot/promotion.ps1" -Reference $ref -Port 0 | Tee-Object $log
            if ($name -eq 'negatif') { throw 'Copie corrompue acceptee' }
        } catch {
            if ($name -ne 'negatif' -or $_.Exception.Message -ne 'TP6_INTEGRITE_REFUSEE') { throw }
            if ((Test-Path service.log) -or (Select-String -Path $log -Pattern '^START')) {
                throw 'Demarrage inattendu'
            }
            Write-Output 'TP6_INTEGRITE_REFUSEE avant START, aucun journal serveur'
        }
    } finally { Pop-Location }
}
if ((Get-FileHash $source -Algorithm SHA256).Hash -ne $ref) { throw 'Original modifie' }
Write-Output 'Original intact'
