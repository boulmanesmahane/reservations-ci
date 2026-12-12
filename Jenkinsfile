pipeline {
    agent none
    options { skipDefaultCheckout() }
    stages {
        stage('Tests multi-JDK') {
            parallel {
                stage('JDK 17') {
                    agent any
                    steps {
                        ws('ws-jdk17') {
                            checkout scm
                            bat 'docker run --rm -v "%WORKSPACE%:/app" -w /app maven:3.9-eclipse-temurin-17 sh -c "java -version 2>&1 && mvn -version && mvn -B clean verify"'
                            junit 'target/surefire-reports/TEST-*.xml'
                        }
                    }
                }
                stage('JDK 21') {
                    agent any
                    steps {
                        ws('ws-jdk21') {
                            checkout scm
                            bat 'docker run --rm -v "%WORKSPACE%:/app" -w /app maven:3.9-eclipse-temurin-21 sh -c "java -version 2>&1 && mvn -version && mvn -B clean verify"'
                            junit 'target/surefire-reports/TEST-*.xml'
                        }
                    }
                }
            }
        }
    }
}