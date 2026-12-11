pipeline {
    agent any

    options {
        skipDefaultCheckout()
    }
    tools {                      
        maven 'Maven'            
    }                            


    stages {
        stage('Checkout') {
            steps {
                checkout scm
            }
        }

        stage('Vérification Maven') {
            steps {
                bat 'mvn -v' 
                bat 'mvn -B clean verify'
            }
        }
    }
}
