function Assert-OciDigest([string]$Expected, [string]$Candidate) {
    if ($Expected -cnotmatch '^sha256:[0-9a-f]{64}\z' -or $Candidate -cnotmatch '^sha256:[0-9a-f]{64}\z') {
        throw 'Digest OCI absent ou invalide'
    }
    if ($Expected -cne $Candidate) {
        throw "Digest OCI différent : attendu $Expected, candidat $Candidate"
    }
}

function Test-TransientRegistryError([string]$Message) {
    if ($Message -match 'denied|unauthorized|forbidden|insufficient.scope|authentication required|invalid token|\b(401|403)\b') {
        return $false
    }
    return $Message -match 'i/o timeout|context deadline exceeded|TLS handshake timeout|connection reset|unexpected EOF|temporary failure in name resolution|\b(502|503|504)\b'
}
