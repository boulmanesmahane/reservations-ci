param(
    [string]$Reference = $env:TP6_SHA256,
    [int]$Port = $env:TP6_PORT
)
$ErrorActionPreference = 'Stop'
$jar = 'target/reservations-1.0.0.jar'
$actual = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash
Write-Output "SHA256 reference=$Reference copie=$actual"
if ($Reference -notmatch '^[0-9a-fA-F]{64}$' -or $actual -ne $Reference) {
    throw 'TP6_INTEGRITE_REFUSEE'
}

# Le port 0 est reserve aux essais locaux. Jenkins exige le port du binome.
$log = Join-Path (Get-Location) 'service.log'
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
$bound = $null
$process = Start-Process -FilePath $java -ArgumentList '-jar', $jar, "$Port" -PassThru -WindowStyle Hidden -RedirectStandardOutput $log
try {
    Write-Output "START pid=$($process.Id)"
    for ($i = 1; $i -le 15; $i++) {
        Start-Sleep -Milliseconds 500
        if ($process.HasExited) { throw "Java termine avant verification, code $($process.ExitCode)" }
        # Seul le processus lance ici doit avoir confirme son bind.
        $line = Get-Content -LiteralPath $log -Tail 1
        if ($line -notmatch '^Code 212 : http://127\.0\.0\.1:(\d+)$') { continue }
        $bound = [int]$Matches[1]
        if ($Port -ne 0 -and $Port -ne $bound) { throw 'Port inattendu' }
        try {
            $response = Invoke-WebRequest -UseBasicParsing -TimeoutSec 2 -MaximumRedirection 0 -Uri "http://127.0.0.1:$bound/health"
        } catch { continue }
        if ($response.StatusCode -ne 200 -or $response.Content.TrimEnd([char[]]"`r`n") -cne 'ok') {
            throw 'Reponse /health incorrecte'
        }
        if ($process.HasExited) { throw 'Java termine pendant le controle' }
        Write-Output "GET http://127.0.0.1:$bound/health HTTP 200 ok"
        return
    }
    throw 'Service indisponible apres 15 tentatives'
} finally {
    if (!$process.HasExited) { $process.Kill() }
    if (!$process.WaitForExit(5000)) { throw 'Arret Java non confirme' }
    Write-Output "STOP pid=$($process.Id) exited=$($process.HasExited)"
    $process.Dispose()
    if ($bound) {
        $probe = [Net.Sockets.TcpClient]::new()
        try {
            try { $probe.Connect('127.0.0.1', $bound) }
            catch [Net.Sockets.SocketException] {
                if ($_.Exception.SocketErrorCode -ne 'ConnectionRefused') { throw }
            }
            if ($probe.Connected) { throw "Port $bound encore actif" }
            Write-Output "Port $bound ferme"
        } finally { $probe.Dispose() }
    }
}
