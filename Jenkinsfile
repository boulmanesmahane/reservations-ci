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
    environment { PORT = '9090' }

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
        stage('Archivage') {
            steps {
                script {
                    env.JAR_SHA256 = powershell(returnStdout: true, script: '''
                        $ErrorActionPreference = 'Stop'
                        (Get-FileHash -LiteralPath 'target/reservations-1.0.0.jar' -Algorithm SHA256).Hash
                    ''').trim()
                    if (!(env.JAR_SHA256 ==~ /[0-9A-Fa-f]{64}/)) {
                        error 'SHA-256 du JAR absent ou invalide'
                    }
                    echo "SHA-256 avant stash : ${env.JAR_SHA256}"
                }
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
