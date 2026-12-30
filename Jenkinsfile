def jarSha256() {
    def digest = isUnix()
        ? sh(returnStdout: true, script: 'sha256sum target/reservations-1.0.0.jar').trim().tokenize()[0]
        : powershell(returnStdout: true, script: '(Get-FileHash target/reservations-1.0.0.jar -Algorithm SHA256).Hash').trim()
    if (!(digest ==~ /[a-fA-F0-9]{64}/)) {
        error 'SHA-256 du JAR invalide'
    }
    return digest.toLowerCase()
}

pipeline {
    agent any
    options {
        skipDefaultCheckout()
        skipStagesAfterUnstable()
        disableRestartFromStage()
    }
    stages {
        stage('Checkout') {
            steps {
                checkout scm
                echo "Branche=${env.BRANCH_NAME}, PR=${env.CHANGE_ID ?: '-'}, cible=${env.CHANGE_TARGET ?: '-'}"
                script {
                    env.TP6_COMMIT = isUnix()
                        ? sh(returnStdout: true, script: 'git rev-parse HEAD').trim()
                        : bat(returnStdout: true, script: '@git rev-parse HEAD').trim()
                    echo "Job=${env.JOB_NAME} build=${env.BUILD_NUMBER} Git=${env.TP6_COMMIT}"
                }
            }
        }
        stage('Build et tests') {
            steps {
                script {
                    if (isUnix()) {
                        sh 'mvn -B clean verify'
                    } else {
                        bat 'mvn -B clean verify'
                    }
                    env.TP6_SHA256 = jarSha256()
                }
                recordCoverage(
                    failOnError: true,
                    tools: [[
                        parser: 'JACOCO',
                        pattern: 'target/site/jacoco/jacoco.xml'
                    ]]
                )
            }
            post { always { junit 'target/surefire-reports/TEST-*.xml' } }
        }
        stage('Analyse SonarQube') {
            steps {
                script {
                    if (!env.SONAR_INSTALLATION?.trim() ||
                        !env.SONAR_PROJECT_KEY?.trim() ||
                        !env.SONAR_MAVEN_VERSION?.trim()) {
                        error 'Configuration Jenkins requise : SONAR_INSTALLATION, SONAR_PROJECT_KEY, SONAR_MAVEN_VERSION'
                    }
                    if (!(env.SONAR_PROJECT_KEY ==~ /[A-Za-z0-9_.:-]+/) ||
                        !(env.SONAR_MAVEN_VERSION ==~ /[0-9][A-Za-z0-9_.-]*/)) {
                        error 'Clé de projet ou version du scanner invalide'
                    }
                    if (!fileExists('target/classes/ma/uca/code212/Application.class') ||
                        !fileExists('target/site/jacoco/jacoco.xml')) {
                        error 'Classes compilées ou rapport JaCoCo absents du workspace Maven'
                    }
                }
                withSonarQubeEnv(installationName: env.SONAR_INSTALLATION) {
                    script {
                        def scan = "mvn -B org.sonarsource.scanner.maven:sonar-maven-plugin:${env.SONAR_MAVEN_VERSION}:sonar -Dsonar.projectKey=${env.SONAR_PROJECT_KEY} -Dsonar.java.binaries=target/classes -Dsonar.coverage.jacoco.xmlReportPaths=target/site/jacoco/jacoco.xml"
                        if (isUnix()) { sh scan } else { bat scan }
                    }
                }
            }
        }
        stage('Quality Gate') {
            steps {
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }
        stage('Livraison de démonstration') {
            steps {
                echo 'Quality Gate accepté. Livraison simulée sans déploiement.'
            }
        }
        stage('Archivage') {
            steps {
                script {
                    if (jarSha256() != env.TP6_SHA256) { error 'JAR modifié depuis verify' }
                    def provenance = "job=${env.JOB_NAME}\nbuild=${env.BUILD_NUMBER}\ngit=${env.TP6_COMMIT}\nsha256=${env.TP6_SHA256}\n"
                    echo provenance
                    writeFile file: 'target/provenance.txt', text: provenance
                }
                archiveArtifacts artifacts: 'target/reservations-1.0.0.jar,target/provenance.txt', fingerprint: true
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
            input { message "Promouvoir le build ${env.BUILD_NUMBER} de ${env.JOB_NAME} (Git ${env.TP6_COMMIT}, SHA-256 ${env.TP6_SHA256}) ?"; ok 'Approuver' }
            steps { echo 'Promotion approuvée' }
        }
        stage('Démarrage et vérification') {
            when {
                allOf {
                    branch pattern: 'main', comparator: 'EQUALS'
                    not { changeRequest() }
                }
            }
            steps {
                script {
                    if (!(env.TP6_PORT ==~ /[1-9][0-9]{0,4}/) || env.TP6_PORT.toInteger() > 65535) {
                        error 'Définir TP6_PORT avec le port attribué au binôme'
                    }
                    def unix = isUnix()
                    def check = readFile(file: unix ? 'ci/promotion.sh' : 'ci/promotion.ps1', encoding: 'UTF-8')
                    ws("${pwd()}-promotion-${env.BUILD_NUMBER}") {
                        if (fileExists('target/reservations-1.0.0.jar')) { error 'Workspace de promotion déjà utilisé' }
                        unstash 'jar'
                        def received = jarSha256()
                        echo "SHA-256 reçu=${received} référence=${env.TP6_SHA256}"
                        if (received != env.TP6_SHA256) { error 'Intégrité refusée avant démarrage' }
                        if (unix) { sh check } else { powershell check }
                    }
                }
            }
        }
    }
}
