pipeline {
    agent { label 'windows' }
    tools {
        jdk 'JDK21'
        maven 'Maven'
    }
    options {
        skipDefaultCheckout()
        skipStagesAfterUnstable()
        disableConcurrentBuilds()
    }
    environment {
        PORT = '9090'
        IMAGE_REPOSITORY = 'ghcr.io/sihamelasli/code212-projets'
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
                bat '@powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/Test-ReleaseChecks.ps1'
                script {
                    def preparation = powershell(returnStdout: true, script: '''
                        $ErrorActionPreference = 'Stop'
                        $revision = git.exe rev-parse --verify HEAD
                        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
                        if ($revision -isnot [string] -or $revision -cnotmatch '^[0-9a-f]{40}$') {
                            throw 'SHA Git complet absent ou invalide'
                        }

                        if ($env:DOCKER_HOST -and !$env:DOCKER_CONTEXT) { $endpoint = $env:DOCKER_HOST }
                        else {
                            $endpoint = docker.exe context inspect --format '{{.Endpoints.docker.Host}}'
                            if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
                        }
                        if ($endpoint -isnot [string] -or !$endpoint.Trim() -or $endpoint -match '[\\r\\n]') {
                            throw 'Endpoint Docker absent ou invalide'
                        }
                        $endpoint = $endpoint.Trim()
                        $env:DOCKER_CONTEXT = $null
                        $env:DOCKER_HOST = $null
                        $engine = docker.exe --host $endpoint info --format '{{.ID}}'
                        if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
                        if ($engine -isnot [string] -or !$engine.Trim()) { throw 'Identifiant du moteur Docker absent' }

                        $hash = (Get-FileHash -LiteralPath 'target/reservations-1.0.0.jar' -Algorithm SHA256).Hash
                        if (!$hash -or $hash -notmatch '^[0-9a-f]{64}$') { throw 'SHA-256 du JAR absent ou invalide' }
                        # Une ligne par valeur, uniquement apres validation des quatre operations.
                        Write-Output $revision $endpoint $engine.Trim() $hash
                    ''').readLines()
                    if (preparation.size() != 4) { error 'Sortie de preparation OCI invalide' }
                    env.OCI_REVISION = preparation[0]
                    env.OCI_DOCKER_ENDPOINT = preparation[1]
                    env.OCI_ENGINE_ID = preparation[2]
                    env.JAR_SHA256 = preparation[3]
                    if (!(env.OCI_REVISION ==~ /[0-9a-f]{40}/)) {
                        error 'SHA Git complet absent ou invalide'
                    }
                    env.OCI_IMAGE = "${env.IMAGE_REPOSITORY}:${env.OCI_REVISION}"
                    if (!env.OCI_DOCKER_ENDPOINT) { error 'Endpoint Docker absent' }
                    if (!env.OCI_ENGINE_ID) { error 'Identifiant du moteur Docker absent' }
                    if (!(env.JAR_SHA256 ==~ /[0-9A-Fa-f]{64}/)) {
                        error 'SHA-256 du JAR absent ou invalide'
                    }
                }
                powershell '''
                $ErrorActionPreference = 'Stop'
                $env:DOCKER_CONTEXT = $null
                $env:DOCKER_HOST = $null
                docker.exe --host $env:OCI_DOCKER_ENDPOINT build --provenance=false --sbom=false `
                    --label "org.opencontainers.image.revision=$env:OCI_REVISION" `
                    --label "org.opencontainers.image.source=$env:OCI_SOURCE" `
                    --tag $env:OCI_IMAGE .
                if ($LASTEXITCODE -ne 0) { throw "Échec de la construction de l'image OCI" }

                $imageId = docker.exe --host $env:OCI_DOCKER_ENDPOINT image inspect --format '{{.Id}}' $env:OCI_IMAGE
                if ($LASTEXITCODE -ne 0 -or $imageId -cnotmatch '^sha256:[0-9a-f]{64}$') { throw 'ID local OCI invalide' }
                $checksum = docker.exe --host $env:OCI_DOCKER_ENDPOINT run --rm --pull=never --entrypoint sha256sum $imageId /app/reservations.jar
                if ($LASTEXITCODE -ne 0 -or ($checksum -split '\\s+')[0] -ne $env:JAR_SHA256) {
                    throw "Le JAR de l'image ne correspond pas au JAR validé par Maven"
                }
                Set-Content -LiteralPath 'target/oci-image-id.txt' -Encoding Ascii -Value $imageId
                Write-Output "SHA-256 du JAR validé et embarqué : $env:JAR_SHA256"
                '''
                script { env.OCI_LOCAL_ID = readFile('target/oci-image-id.txt').trim() }
            }
        }
        stage('Publication GHCR et preuves OCI') {
            when {
                allOf {
                    not { changeRequest() }
                    anyOf {
                        branch pattern: 'main', comparator: 'EQUALS'
                        branch pattern: 'feat/code212-projets', comparator: 'EQUALS'
                    }
                }
            }
            steps {
                withCredentials([usernamePassword(credentialsId: 'ghcr-credentials-v2',
                    usernameVariable: 'GHCR_USERNAME', passwordVariable: 'GHCR_TOKEN')]) {
                    bat '@powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/Publish-Oci.ps1'
                }
                script { env.OCI_DIGEST = readFile('target/delivery/oci-digest.txt').trim() }
                bat '@powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/New-ImageSbom.ps1 -ImageId "%OCI_LOCAL_ID%"'
                bat '@powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/New-DeliveryManifest.ps1'
                archiveArtifacts artifacts: 'target/delivery/image.cdx.json,target/delivery/provenance.json,target/delivery/oci-digest.txt',
                    fingerprint: true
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
            when {
                beforeInput true
                allOf {
                    branch pattern: 'main', comparator: 'EQUALS'
                    not { changeRequest() }
                }
            }
            options { timeout(time: 5, unit: 'MINUTES') }
            input { message 'Promouvoir le JAR validé ?'; ok 'Approuver' }
            steps { echo 'Promotion approuvée' }
        }
        stage('Contrôle du digest avant promotion') {
            when {
                allOf {
                    branch pattern: 'main', comparator: 'EQUALS'
                    not { changeRequest() }
                }
            }
            steps {
                withCredentials([usernamePassword(credentialsId: 'ghcr-credentials-v2',
                    usernameVariable: 'GHCR_USERNAME', passwordVariable: 'GHCR_TOKEN')]) {
                    bat '@powershell.exe -NoProfile -ExecutionPolicy Bypass -File ci/Publish-Oci.ps1 -VerifyOnly'
                }
            }
        }
        stage('Démarrage et vérification') {
            when {
                allOf {
                    branch pattern: 'main', comparator: 'EQUALS'
                    not { changeRequest() }
                }
            }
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
