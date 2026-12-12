pipeline {
    agent none
    options { skipDefaultCheckout() }
    stages {
        stage('Tests multi-JDK') {
            parallel {
                stage('JDK 17') {
                    agent { docker { image 'maven:3.9-eclipse-temurin-17' } }
                    steps {
                        ws('ws-jdk17') {
                            checkout scm
                            sh 'java -version'
                            sh 'mvn -version'
                            sh 'mvn -B clean verify'
                            junit 'target/surefire-reports/TEST-*.xml'
                        }
                    }
                }
                stage('JDK 21') {
                    agent { docker { image 'maven:3.9-eclipse-temurin-21' } }
                    steps {
                        ws('ws-jdk21') {
                            checkout scm
                            sh 'java -version'
                            sh 'mvn -version'
                            sh 'mvn -B clean verify'
                            junit 'target/surefire-reports/TEST-*.xml'
                        }
                    }
                }
            }
        }
    }
}