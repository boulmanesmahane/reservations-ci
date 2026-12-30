pipeline {
    agent any
    tools {
        jdk 'JDK21'
        maven 'Maven'
    }
    options { skipDefaultCheckout() }
    environment { PORT = '8085' }


    stages {
        stage('Checkout') {
            steps { checkout scm }
        }
        stage('Verification Docker') {
            steps {
                bat 'docker version'
                bat 'docker info'
            }
        }
        stage('Build et tests') {
            steps {
                bat 'mvn -B clean verify'

                recordCoverage(
                    tools: [[
                        parser: 'JACOCO',
                        pattern: 'target/site/jacoco/jacoco.xml'
                    ]]
                )
            }
            post {
                always {
                    junit 'target/surefire-reports/TEST-*.xml'
                }
            }
        }
        stage('Archivage') {
            steps {
                archiveArtifacts artifacts: 'target/reservations-1.0.0.jar', fingerprint: true
                powershell 'Get-FileHash target\\reservations-1.0.0.jar -Algorithm SHA256 | Format-List'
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
                ws('ws-promotion') {
                    unstash 'jar'
                    powershell '''
                    $jar = "target\\reservations-1.0.0.jar"
                    Write-Output ("SHA-256 : " + (Get-FileHash $jar -Algorithm SHA256).Hash)
                    $p = Start-Process java -ArgumentList "-jar", $jar, $env:PORT -PassThru -WindowStyle Hidden
                    try {
                        $ok = $false
                        for ($i = 1; $i -le 10; $i++) {
                            Start-Sleep -Seconds 2
                            try {
                                $r = Invoke-WebRequest -UseBasicParsing "http://127.0.0.1:$env:PORT/health"
                                if ($r.StatusCode -eq 200 -and $r.Content.Trim() -eq "ok") { $ok = $true; break }
                            } catch { Write-Output "Tentative $i : service pas prêt" }
                        }
                        if (-not $ok) { throw "Le service ne répond pas correctement" }
                        Write-Output "Health OK : 200 et ok"
                    } finally {
                        Stop-Process -Id $p.Id -Force
                    }
                    '''
                }
            }
        }
    }
}