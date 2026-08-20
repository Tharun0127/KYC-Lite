// =============================================================================
// KYC-Lite :: declarative pipeline
//
// The same stages as the GitHub Actions workflow, for an on-premises Jenkins.
// Both exist because a bank's internal CI is rarely GitHub-hosted, and a
// project that only builds in one of them is only half portable.
//
// Requires: a JDK 21 tool named 'jdk-21', a Maven tool named 'maven-3.9', a
// NodeJS tool named 'node-22', and a Docker daemon on the agent.
// =============================================================================

pipeline {
    agent any

    tools {
        jdk    'jdk-21'
        maven  'maven-3.9'
        nodejs 'node-22'
    }

    options {
        timeout(time: 60, unit: 'MINUTES')
        // Keep enough history to compare a regression against the last good run,
        // without letting the controller's disk fill up.
        buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
        timestamps()
        disableConcurrentBuilds(abortPrevious: true)
        skipStagesAfterUnstable()
    }

    environment {
        MAVEN_OPTS   = '-Dmaven.repo.local=.m2/repository -Xmx1g'
        REGISTRY     = 'ghcr.io'
        IMAGE_PREFIX = 'kyc-lite'
        IMAGE_TAG    = "${env.GIT_COMMIT?.take(8) ?: env.BUILD_NUMBER}"
    }

    stages {

        stage('Checkout') {
            steps {
                checkout scm
                script {
                    currentBuild.description = "${env.BRANCH_NAME} @ ${env.IMAGE_TAG}"
                }
            }
        }

        stage('Backend build and test') {
            steps {
                // `verify` runs the unit tests, the H2-backed integration tests,
                // the Oracle Testcontainers suite and the JaCoCo coverage gate.
                sh 'mvn -B -f backend/pom.xml verify'
            }
            post {
                always {
                    junit(
                        testResults: 'backend/*/target/surefire-reports/*.xml,backend/*/target/failsafe-reports/*.xml',
                        allowEmptyResults: false,
                        skipPublishingChecks: true
                    )
                    recordCoverage(
                        tools: [[parser: 'JACOCO', pattern: 'backend/*/target/site/jacoco/jacoco.xml']],
                        sourceDirectories: [
                            [path: 'backend/common/src/main/java'],
                            [path: 'backend/onboarding-service/src/main/java'],
                            [path: 'backend/screening-service/src/main/java']
                        ],
                        // Matches the Maven gate, so a coverage drop fails here too
                        // rather than only being reported.
                        qualityGates: [
                            [threshold: 75.0, metric: 'LINE', baseline: 'PROJECT', unstable: false]
                        ]
                    )
                }
            }
        }

        stage('Frontend') {
            stages {
                stage('Install') {
                    steps {
                        dir('frontend') {
                            sh 'npm ci --no-audit --no-fund'
                        }
                    }
                }
                stage('Type check and lint') {
                    steps {
                        dir('frontend') {
                            sh 'npm run lint:types'
                            sh 'npm run lint'
                        }
                    }
                }
                stage('Test') {
                    steps {
                        dir('frontend') {
                            sh 'npm run test:coverage'
                        }
                    }
                    post {
                        always {
                            publishHTML(target: [
                                reportDir: 'frontend/coverage/lcov-report',
                                reportFiles: 'index.html',
                                reportName: 'Frontend coverage',
                                keepAll: true,
                                alwaysLinkToLastBuild: true,
                                allowMissing: true
                            ])
                        }
                    }
                }
                stage('Build bundle') {
                    steps {
                        dir('frontend') {
                            sh 'npm run build'
                        }
                        archiveArtifacts artifacts: 'frontend/dist/**', fingerprint: true
                    }
                }
            }
        }

        stage('SonarQube') {
            when {
                anyOf {
                    branch 'main'
                    branch 'develop'
                }
            }
            steps {
                withSonarQubeEnv('SonarQube') {
                    sh 'mvn -B -f backend/pom.xml sonar:sonar -DskipTests'
                }
            }
        }

        stage('Quality gate') {
            when {
                anyOf {
                    branch 'main'
                    branch 'develop'
                }
            }
            steps {
                // Waits for the Sonar server to call back rather than polling.
                timeout(time: 10, unit: 'MINUTES') {
                    waitForQualityGate abortPipeline: true
                }
            }
        }

        stage('Build images') {
            steps {
                script {
                    def images = [
                        [name: 'onboarding-service', file: 'backend/onboarding-service/Dockerfile'],
                        [name: 'screening-service',  file: 'backend/screening-service/Dockerfile'],
                        [name: 'nginx',              file: 'nginx/Dockerfile']
                    ]
                    images.each { image ->
                        sh """
                            docker build \
                                -f ${image.file} \
                                -t ${IMAGE_PREFIX}/${image.name}:${IMAGE_TAG} \
                                -t ${IMAGE_PREFIX}/${image.name}:${env.BRANCH_NAME.replaceAll('/', '-')} \
                                .
                        """
                    }
                }
            }
        }

        stage('Push images') {
            when {
                anyOf {
                    branch 'main'
                    branch 'develop'
                }
            }
            steps {
                withCredentials([usernamePassword(
                    credentialsId: 'ghcr-credentials',
                    usernameVariable: 'REGISTRY_USER',
                    passwordVariable: 'REGISTRY_TOKEN'
                )]) {
                    sh '''
                        echo "$REGISTRY_TOKEN" | docker login "$REGISTRY" -u "$REGISTRY_USER" --password-stdin
                        for image in onboarding-service screening-service nginx; do
                            docker tag "${IMAGE_PREFIX}/${image}:${IMAGE_TAG}" \
                                       "${REGISTRY}/${REGISTRY_USER}/kyc-lite/${image}:${IMAGE_TAG}"
                            docker push "${REGISTRY}/${REGISTRY_USER}/kyc-lite/${image}:${IMAGE_TAG}"
                        done
                        docker logout "$REGISTRY"
                    '''
                }
            }
        }

        stage('Smoke test the stack') {
            when { branch 'develop' }
            steps {
                sh '''
                    docker compose up -d --build
                    trap 'docker compose logs --no-color > compose-logs.txt; docker compose down -v' EXIT

                    for i in $(seq 1 120); do
                        if curl -sSf http://localhost:8080/healthz >/dev/null 2>&1; then
                            echo "Stack healthy"
                            break
                        fi
                        sleep 2
                    done

                    curl -sSf http://localhost:8080/healthz
                    ./scripts/seed-demo-data.sh http://localhost:8080
                '''
            }
            post {
                always {
                    archiveArtifacts artifacts: 'compose-logs.txt', allowEmptyArchive: true
                }
            }
        }
    }

    post {
        always {
            // Images accumulate fast on a shared agent.
            sh 'docker image prune -f --filter "until=24h" || true'
        }
        success {
            echo "Build ${env.BUILD_NUMBER} passed for ${env.BRANCH_NAME}."
        }
        unstable {
            echo "Build ${env.BUILD_NUMBER} is unstable: tests failed or coverage dropped."
        }
        failure {
            echo "Build ${env.BUILD_NUMBER} failed for ${env.BRANCH_NAME}."
        }
        cleanup {
            cleanWs(deleteDirs: true, notFailBuild: true)
        }
    }
}
