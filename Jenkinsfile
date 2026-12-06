pipeline {
    agent { label 'agent-1' }

    environment {
        JAVA_HOME = '/usr/lib/jvm/java-21-openjdk-arm64'
        PATH = "${env.JAVA_HOME}/bin:${env.PATH}"
        // Services Maven et base de test de chacun (mêmes noms que ci.yml)
        SERVICES = 'identity-service core-banking-service payment-service notification-service financial-coach-service release-service api-gateway'
        TEST_DB_USER = 'postgres'
        TEST_DB_PASSWORD = 'ci-only-password'
        // Dépôt Maven partagé entre les services et les builds (exclu des scans)
        M2_REPO = "${env.WORKSPACE}/.m2-ci"
    }

    options {
        disableConcurrentBuilds()
        skipStagesAfterUnstable()
        timestamps()
        timeout(time: 90, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '15'))
    }

    stages {
        stage('Checkout') {
            steps {
                git branch: 'main',
                    url: 'https://github.com/salouadd/bank-app.git'
            }
        }

        stage('Environment Check') {
            steps {
                sh '''
                    echo "Checking Jenkins agent for NeoBank monorepo..."
                    java -version
                    javac -version
                    mvn -version
                    trivy --version
                    docker --version
                '''
            }
        }

        stage('Clean Build Output') {
            steps {
                // target/ peut appartenir à root (anciens builds en conteneur) : suppression via un conteneur
                sh '''
                    for s in $SERVICES; do
                        docker run --rm -v "$WORKSPACE/$s:/workspace" alpine:3.21 rm -rf /workspace/target
                    done
                    docker run --rm -v "$WORKSPACE/frontend:/workspace" alpine:3.21 rm -rf /workspace/dist /workspace/node_modules
                '''
            }
        }

        stage('Compile') {
            steps {
                sh '''
                    for s in $SERVICES; do
                        echo "===== Compile $s"
                        (cd "$s" && mvn --batch-mode --no-transfer-progress -Dmaven.repo.local="$M2_REPO" clean compile)
                    done
                '''
            }
        }

        stage('Unit Tests') {
            steps {
                script {
                    def network = "neobank-test-${env.BUILD_NUMBER}"
                    def database = "neobank-test-db-${env.BUILD_NUMBER}"

                    withEnv(["TEST_NETWORK=${network}", "TEST_DATABASE=${database}"]) {
                        sh '''
                            docker network rm "$TEST_NETWORK" >/dev/null 2>&1 || true
                            docker rm -f "$TEST_DATABASE" >/dev/null 2>&1 || true
                            docker network create "$TEST_NETWORK"
                            docker run -d --name "$TEST_DATABASE" \
                                --network "$TEST_NETWORK" \
                                --memory=256m --memory-swap=256m \
                                -e POSTGRES_USER="$TEST_DB_USER" \
                                -e POSTGRES_PASSWORD="$TEST_DB_PASSWORD" \
                                postgres:16-alpine

                            ready=0
                            for i in $(seq 1 30); do
                                if docker exec "$TEST_DATABASE" pg_isready -U "$TEST_DB_USER" >/dev/null 2>&1; then
                                    ready=1
                                    break
                                fi
                                sleep 2
                            done
                            if [ "$ready" -ne 1 ]; then
                                docker logs "$TEST_DATABASE"
                                exit 1
                            fi

                            # Une base jetable par service
                            for db in identity_test core_banking_test payments_test notification_test coach_test release_test; do
                                docker exec "$TEST_DATABASE" createdb -U "$TEST_DB_USER" "$db"
                            done

                            run_tests() {
                                service="$1"; db="$2"
                                echo "===== Tests $service (base $db)"
                                docker run --rm --network "$TEST_NETWORK" \
                                    --memory=1152m --memory-swap=1152m \
                                    --user "$(id -u):$(id -g)" \
                                    -v "$WORKSPACE:/workspace" -w "/workspace/$service" \
                                    -e 'MAVEN_OPTS=-Xms128m -Xmx640m -XX:MaxMetaspaceSize=256m' \
                                    -e SPRING_DATASOURCE_URL="jdbc:postgresql://${TEST_DATABASE}:5432/${db}" \
                                    -e SPRING_DATASOURCE_USERNAME="$TEST_DB_USER" \
                                    -e SPRING_DATASOURCE_PASSWORD="$TEST_DB_PASSWORD" \
                                    maven:3.9.9-eclipse-temurin-21-alpine \
                                    mvn --batch-mode --no-transfer-progress \
                                        -Dmaven.repo.local=/workspace/.m2-ci \
                                        -DforkCount=0 test
                            }

                            run_tests identity-service        identity_test
                            run_tests core-banking-service    core_banking_test
                            run_tests payment-service         payments_test
                            run_tests notification-service    notification_test
                            run_tests financial-coach-service coach_test
                            run_tests release-service         release_test
                        '''
                    }

                    // api-gateway : pas de base, mais un vrai Redis via Testcontainers -> tests lancés sur l'agent (Docker disponible)
                    sh '''
                        echo "===== Tests api-gateway (Redis via Testcontainers)"
                        cd api-gateway
                        mvn --batch-mode --no-transfer-progress -Dmaven.repo.local="$M2_REPO" test
                    '''
                }
            }
            post {
                always {
                    sh 'docker rm -f neobank-test-db-$BUILD_NUMBER >/dev/null 2>&1 || true; docker network rm neobank-test-$BUILD_NUMBER >/dev/null 2>&1 || true'
                    junit testResults: '*/target/surefire-reports/*.xml', allowEmptyResults: true
                }
            }
        }

        stage('Frontend (lint, tests, build)') {
            steps {
                sh '''
                    docker run --rm \
                        --user "$(id -u):$(id -g)" \
                        -v "$WORKSPACE/frontend:/app" -w /app \
                        -e npm_config_cache=/tmp/.npm \
                        node:24-alpine \
                        sh -c "npm ci && npm run lint && npm run test -- --run && npm audit --audit-level=high && npm run build"
                '''
            }
        }

        stage('Package') {
            steps {
                sh '''
                    for s in $SERVICES; do
                        echo "===== Package $s"
                        (cd "$s" && mvn --batch-mode --no-transfer-progress -Dmaven.repo.local="$M2_REPO" package -DskipTests)
                    done
                '''
            }
        }

        stage('SAST Scan (Semgrep)') {
            steps {
                sh '''
                    docker run --rm -v "$PWD:/src" -w /src semgrep/semgrep:1.100.0 \
                        semgrep scan \
                        --config=p/java \
                        --config=p/typescript \
                        --config=p/react \
                        --config=p/secrets \
                        --exclude=node_modules --exclude=dist --exclude=target --exclude=.m2-ci \
                        --metrics=off \
                        --json --output=semgrep-report.json .
                '''
            }
        }

        stage('Security Scan (Trivy)') {
            steps {
                sh '''
                    trivy fs --scanners vuln --severity HIGH,CRITICAL --exit-code 0 \
                        --skip-dirs .m2-ci --skip-dirs frontend/node_modules --format table .
                    trivy fs --scanners vuln \
                        --skip-dirs .m2-ci --skip-dirs frontend/node_modules --format json --output trivy-report.json .
                '''
            }
        }

        stage('Archive Artifacts') {
            steps {
                archiveArtifacts artifacts: '*/target/*.jar, */target/surefire-reports/*.xml, frontend/dist/**, semgrep-report.json, trivy-report.json',
                                 fingerprint: true,
                                 allowEmptyArchive: true
            }
        }
    }

    post {
        success {
            echo 'Build, tests, Semgrep et Trivy réussis pour la plateforme NeoBank.'
        }
        failure {
            echo 'Échec de la pipeline CI NeoBank.'
        }
    }
}
