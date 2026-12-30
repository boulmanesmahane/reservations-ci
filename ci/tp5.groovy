// Un seul checkout par build. Les deux branches reçoivent le même export Git.
def prepare() {
    stage('Révision et images') {
        sh '''
            set -eu
            test "$(uname -s)" = Linux
            echo "Agent=$NODE_NAME job=$JOB_NAME build=$BUILD_NUMBER"
            git rev-parse HEAD
            test "$(git rev-parse HEAD)" = "${TP5_SHA:?SHA complet obligatoire}"
            git archive --format=tar -o tp5.tar HEAD pom.xml src
            sha256sum tp5.tar
        '''
        stash name: 'sources-tp5', includes: 'tp5.tar'
        for (int jdk in [17, 21]) {
            def ref = env["TP5_IMAGE_${jdk}"]
            if (!ref || !(ref ==~ /[a-z0-9][a-z0-9.\/:_-]*(:[A-Za-z0-9_][A-Za-z0-9_.-]*|@sha256:[a-f0-9]{64})/) ||
                ref.endsWith(':latest')) {
                error "TP5_IMAGE_${jdk} doit désigner une image versionnée du labo"
            }
            withEnv(["TP5_REF=${ref}"]) {
                sh '''
                    echo "Image locale attendue : $TP5_REF"
                    docker image inspect --format '{{.Id}}' "$TP5_REF"
                '''
            }
        }
    }
}

def testJdk(int jdk) {
    stage("Tests JDK ${jdk}") {
        long start = System.currentTimeMillis()
        ws("${pwd()}-jdk${jdk}") {
            unstash 'sources-tp5'
            withEnv(["JDK_ATTENDU=${jdk}", "MAVEN_OPTS=-Dmaven.repo.local=${pwd()}/.m2/repository"]) {
                sh '''
                    echo "JDK=$JDK_ATTENDU SHA=$TP5_SHA workspace=$PWD"
                    sha256sum tp5.tar
                    if test -d .m2/repository; then du -sk .m2/repository; else echo "Cache Maven absent"; fi
                '''
                docker.image(env["TP5_IMAGE_${jdk}"]).inside {
                    dir("jdk-${jdk}") {
                        // Ce sous-dossier ne contient que les sources exportées et les sorties de ce JDK.
                        deleteDir()
                        sh '''
                            set -eu
                            tar -xf ../tp5.tar
                            java -version
                            mvn -version > versions.txt
                            cat versions.txt
                            grep -E "Java version: ${JDK_ATTENDU}([., ]|$)" versions.txt
                        '''
                        try {
                            sh 'mvn -B clean verify'
                        } finally {
                            def result = junit testResults: 'target/surefire-reports/TEST-*.xml',
                                allowEmptyResults: false, checksName: "JUnit JDK ${jdk}"
                            if (result.totalCount != 23 || result.skipCount || result.failCount) {
                                error "JDK ${jdk} : 23 tests réussis requis"
                            }
                        }
                        sh '''
                            set -eu
                            for suite in ApplicationTest:8 ReservationLimitesTest:5 ServiceReservationsTest:10; do
                                report="target/surefire-reports/TEST-ma.uca.code212.${suite%:*}.xml"
                                grep -F 'name="java.specification.version" value="'"${JDK_ATTENDU}"'"' "$report"
                                grep -F ' tests="'"${suite#*:}"'"' "$report"
                            done
                        '''
                    }
                }
            }
            archiveArtifacts artifacts: "jdk-${jdk}/versions.txt,jdk-${jdk}/target/surefire-reports/TEST-*.xml"
        }
        echo "TP5 jdk=${jdk} duree_ms=${System.currentTimeMillis() - start}"
    }
}

return this
