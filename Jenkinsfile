pipeline {
    agent { label 'windows' }
    tools {
        jdk 'JDK21'
        maven 'Maven'
    }
    options {
        skipDefaultCheckout()
        skipStagesAfterUnstable()
    }
    environment {
        PORT = '9090'
        IMAGE_REPOSITORY = 'ghcr.io/boulmanesmahane/code212-projets'
        OCI_SOURCE = 'https://github.com/boulmanesmahane/reservations-ci'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                dir('target') { deleteDir() }
            }
        }
        stage('Vérification Docker') {
            steps {
                powershell '''
                $ErrorActionPreference = 'Stop'
                $serverOs = docker.exe version --format '{{.Server.Os}}'
                if ($LASTEXITCODE -ne 0) {
                    throw "Le compte de l'agent Jenkins ne peut pas joindre le moteur Docker"
                }
                if ($serverOs -ne 'linux') {
                    throw "Testcontainers PostgreSQL requiert un moteur de conteneurs Linux (détecté : $serverOs)"
                }
                Write-Output 'Moteur Docker Linux accessible'
                '''
            }
        }
        stage('Build et tests') {
            steps {
                bat '''
                @echo off
                call mvn.cmd -version || exit /b 1
                call mvn.cmd -B clean verify
                '''
            }
            post {
                always {
                    script {
                        def buildSucceeded = currentBuild.currentResult == 'SUCCESS'
                        def unitResults
                        def integrationResults
                        try {
                            unitResults = junit testResults: 'target/surefire-reports/TEST-*.xml',
                                allowEmptyResults: true, checksName: 'Surefire'
                        } finally {
                            integrationResults = junit testResults: 'target/failsafe-reports/TEST-*.xml',
                                allowEmptyResults: true, checksName: 'Failsafe'
                        }
                        if (buildSucceeded) {
                            for (def results : [Surefire: unitResults, Failsafe: integrationResults]) {
                                def summary = results.value
                                if (summary.totalCount == 0 || summary.skipCount > 0 || summary.failCount > 0) {
                                    error "${results.key} invalide : ${summary.totalCount} tests, ${summary.skipCount} ignorés, ${summary.failCount} en échec"
                                }
                            }
                        }
                    }
                }
            }
        }
        stage('Archivage du contrat Pact') {
            steps {
                archiveArtifacts artifacts: 'target/pacts/code212-projets-simulated-build-api.json', fingerprint: true
            }
        }
        stage('Construction OCI') {
            steps {
                script {
                    env.OCI_REVISION = powershell(returnStdout: true, script: '''
                        $ErrorActionPreference = 'Stop'
                        git.exe rev-parse --verify HEAD
                        exit $LASTEXITCODE
                    ''').trim()
                    if (!(env.OCI_REVISION ==~ /[0-9a-f]{40}/)) {
                        error 'SHA Git complet absent ou invalide'
                    }
                    env.OCI_IMAGE = "${env.IMAGE_REPOSITORY}:${env.OCI_REVISION}"
                    env.JAR_SHA256 = powershell(returnStdout: true, script: '''
                        $ErrorActionPreference = 'Stop'
                        (Get-FileHash -LiteralPath 'target/reservations-1.0.0.jar' -Algorithm SHA256).Hash
                    ''').trim()
                    if (!(env.JAR_SHA256 ==~ /[0-9A-Fa-f]{64}/)) {
                        error 'SHA-256 du JAR absent ou invalide'
                    }
                }
                powershell '''
                $ErrorActionPreference = 'Stop'
                docker.exe build --provenance=false --sbom=false `
                    --label "org.opencontainers.image.revision=$env:OCI_REVISION" `
                    --label "org.opencontainers.image.source=$env:OCI_SOURCE" `
                    --tag $env:OCI_IMAGE .
                if ($LASTEXITCODE -ne 0) { throw "Échec de la construction de l'image OCI" }

                $checksum = docker.exe run --rm --entrypoint sha256sum $env:OCI_IMAGE /app/reservations.jar
                if ($LASTEXITCODE -ne 0 -or ($checksum -split '\\s+')[0] -ne $env:JAR_SHA256) {
                    throw "Le JAR de l'image ne correspond pas au JAR validé par Maven"
                }
                Write-Output "SHA-256 du JAR validé et embarqué : $env:JAR_SHA256"
                '''
            }
        }
        stage('Publication GHCR') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'ghcr-credentials',
                    usernameVariable: 'GHCR_USERNAME', passwordVariable: 'GHCR_TOKEN')]) {
                    powershell '''
                    $ErrorActionPreference = 'Stop'

                    function Connect-Ghcr($config, $endpoint) {
                        $username = $env:GHCR_USERNAME
                        if ([string]::IsNullOrEmpty($username) -or $username -match '[^A-Za-z0-9-]') {
                            throw 'Nom GitHub absent ou invalide dans ghcr-credentials'
                        }
                        if ([string]::IsNullOrEmpty($env:GHCR_TOKEN) -or $env:GHCR_TOKEN -match '[^!-~]') {
                            throw 'Jeton absent ou contenant un espace, un caractère de contrôle ou non ASCII dans ghcr-credentials'
                        }
                        Write-Output "Identifiant Jenkins conforme au compte du test local : $($username -ieq 'SihamElasli')"
                        if ($config.Contains('"') -or $endpoint.Contains('"')) { throw 'Configuration Docker invalide' }

                        $start = New-Object System.Diagnostics.ProcessStartInfo
                        $start.FileName = (Get-Command docker.exe -CommandType Application -TotalCount 1).Source
                        $start.Arguments = '--config "{0}" --host "{1}" login ghcr.io --username "{2}" --password-stdin' -f $config, $endpoint, $username
                        $start.UseShellExecute = $false
                        $start.CreateNoWindow = $true
                        $start.RedirectStandardInput = $true
                        $start.RedirectStandardOutput = $true
                        $start.RedirectStandardError = $true
                        $start.EnvironmentVariables.Remove('GHCR_TOKEN')

                        $bytes = [Text.Encoding]::ASCII.GetBytes($env:GHCR_TOKEN)
                        $env:GHCR_TOKEN = $null
                        $process = New-Object System.Diagnostics.Process
                        $process.StartInfo = $start
                        try {
                            if (!$process.Start()) { throw 'Impossible de lancer docker login' }
                            $stdout = $process.StandardOutput.ReadToEndAsync()
                            $stderr = $process.StandardError.ReadToEndAsync()
                            $stdin = $process.StandardInput.BaseStream
                            try {
                                $stdin.Write($bytes, 0, $bytes.Length)
                            } finally {
                                $stdin.Close()
                            }
                            $process.WaitForExit()
                            $output = $stdout.GetAwaiter().GetResult() + $stderr.GetAwaiter().GetResult()
                            if ($process.ExitCode -ne 0) {
                                $reason = if ($output -match 'denied|unauthorized') { 'accès refusé par le registre' } else { 'erreur Docker ou réseau' }
                                throw "Échec de la connexion à GHCR ($reason, code $($process.ExitCode))"
                            }
                        } finally {
                            [Array]::Clear($bytes, 0, $bytes.Length)
                            $process.Dispose()
                        }
                    }

                    Write-Output "Compte Windows de l'agent : $([Security.Principal.WindowsIdentity]::GetCurrent().Name)"
                    Write-Output "Version PowerShell : $($PSVersionTable.PSVersion)"
                    # Conserver le moteur courant avec une configuration Docker isolée pour le registre.
                    if ($env:DOCKER_HOST -and !$env:DOCKER_CONTEXT) {
                        $endpoint = $env:DOCKER_HOST
                    } else {
                        $endpoint = docker.exe context inspect --format '{{.Endpoints.docker.Host}}'
                        if ($LASTEXITCODE -ne 0 -or !$endpoint) { throw 'Endpoint Docker inaccessible' }
                    }
                    $env:DOCKER_CONTEXT = $null
                    $config = Join-Path ([IO.Path]::GetTempPath()) ('code212-ghcr-' + [guid]::NewGuid().ToString('N'))
                    [IO.Directory]::CreateDirectory($config) | Out-Null
                    $dockerOptions = @('--config', $config, '--host', $endpoint)

                    try {
                        # Une entrée auths explicite évite d'utiliser le gestionnaire partagé de Docker Desktop.
                        Set-Content -LiteralPath (Join-Path $config 'config.json') -Encoding Ascii -Value '{"auths":{"ghcr.io":{}}}'
                        Connect-Ghcr $config $endpoint
                        Write-Output 'Connexion à GHCR acceptée'

                        $pushOutput = docker.exe @dockerOptions push $env:OCI_IMAGE
                        $pushExitCode = $LASTEXITCODE
                        Write-Output $pushOutput
                        if ($pushExitCode -ne 0) { throw "Échec de la publication de $env:OCI_IMAGE" }

                        $published = [regex]::Match(($pushOutput -join [Environment]::NewLine), 'digest: (sha256:[0-9a-f]{64})')
                        $manifest = docker.exe @dockerOptions buildx imagetools inspect $env:OCI_IMAGE --format '{{json .Manifest}}'
                        if ($LASTEXITCODE -ne 0) { throw "Lecture du manifeste GHCR impossible pour $env:OCI_IMAGE" }
                        $digest = ($manifest | ConvertFrom-Json).digest
                        if ($digest -cnotmatch '^sha256:[0-9a-f]{64}$') {
                            throw "Digest distant absent ou invalide pour $env:OCI_IMAGE"
                        }
                        if (!$published.Success -or $digest -cne $published.Groups[1].Value) {
                            throw "Le digest lu dans GHCR diffère du résultat de docker push"
                        }
                        Write-Output "Commit Git : $env:OCI_REVISION"
                        Write-Output "Build Jenkins : $env:BUILD_NUMBER"
                        Write-Output "Image publiée : $env:IMAGE_REPOSITORY@$digest"
                    } finally {
                        try {
                            docker.exe @dockerOptions logout ghcr.io
                            if ($LASTEXITCODE -ne 0) { throw 'Échec de la déconnexion GHCR' }
                        } finally {
                            $resolved = (Resolve-Path -LiteralPath $config).ProviderPath
                            if ($resolved -ne $config) { throw 'Chemin temporaire Docker inattendu' }
                            Remove-Item -LiteralPath $resolved -Recurse -Force
                        }
                    }
                    '''
                }
            }
        }
        stage('Archivage') {
            steps {
                powershell '''
                $ErrorActionPreference = 'Stop'
                $checksum = (Get-FileHash -LiteralPath 'target/reservations-1.0.0.jar' -Algorithm SHA256).Hash
                if ($checksum -ne $env:JAR_SHA256) { throw 'Le JAR a changé depuis la construction OCI' }
                Write-Output "SHA-256 avant stash : $checksum"
                '''
                archiveArtifacts artifacts: 'target/reservations-1.0.0.jar', fingerprint: true
                stash name: 'jar', includes: 'target/reservations-1.0.0.jar'
            }
        }
        stage('Approbation') {
            when { branch 'main'; beforeInput true }
            options { timeout(time: 5, unit: 'MINUTES') }
            input { message 'Promouvoir le JAR validé ?'; ok 'Approuver' }
            steps { echo 'Promotion approuvée' }
        }
        stage('Démarrage et vérification') {
            when { branch 'main' }
            steps {
                ws("${env.WORKSPACE}-promotion") {
                    unstash 'jar'
                    powershell '''
                    $ErrorActionPreference = 'Stop'
                    $jar = 'target/reservations-1.0.0.jar'
                    $sha256 = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash
                    Write-Output "SHA-256 après unstash : $sha256"
                    if ($sha256 -ne $env:JAR_SHA256) {
                        throw 'Le SHA-256 du JAR restauré diffère du SHA-256 archivé'
                    }

                    $java = Join-Path $env:JAVA_HOME 'bin/java.exe'
                    $port = [int]$env:PORT
                    $probe = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $port)
                    $probe.ExclusiveAddressUse = $true
                    try {
                        $probe.Start()
                    } finally {
                        $probe.Stop()
                    }

                    $p = Start-Process -FilePath $java -ArgumentList '-jar', $jar, $port -PassThru -WindowStyle Hidden
                    try {
                        $ok = $false
                        for ($i = 1; $i -le 10; $i++) {
                            if ($p.WaitForExit(2000)) {
                                throw "Java s'est arrêté avant le health check (code $($p.ExitCode))"
                            }
                            try {
                                $r = Invoke-WebRequest -UseBasicParsing -TimeoutSec 3 -MaximumRedirection 0 -Uri "http://127.0.0.1:$port/health"
                            } catch {
                                Write-Output "Tentative $i : $($_.Exception.Message)"
                                continue
                            }
                            if ($r.StatusCode -eq 200 -and $r.Content.Trim() -ceq 'ok' -and !$p.HasExited) {
                                $ok = $true
                                break
                            }
                        }
                        if (-not $ok) { throw "Le service ne répond pas correctement" }
                        Write-Output "Health OK : 200 et ok"
                    } finally {
                        if (!$p.HasExited) {
                            Stop-Process -InputObject $p -Force
                        }
                        if (!$p.WaitForExit(5000)) {
                            throw "Le processus Java $($p.Id) ne s'est pas arrêté"
                        }
                        Write-Output "Processus Java $($p.Id) arrêté"
                    }
                    '''
                }
            }
        }
    }
}
