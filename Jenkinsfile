// Pipeline NeoBank (monorepo) : build, tests, secrets, SAST, SCA (dépendances + images), DAST.
// Tourne sur l'agent AWS "agent-1" ou sur le Jenkins local de ci/docker-compose.ci.yml (label "local-ci").
// Les scans de sécurité produisent des rapports (reports/) sans faire échouer le build : seuils à activer ensuite.
pipeline {
    agent { label 'agent-1 || local-ci' }

    parameters {
        string(name: 'BRANCH', defaultValue: 'main', description: 'Branche Git à construire')
        booleanParam(name: 'RUN_TESTS', defaultValue: true, description: 'Tests unitaires et d\'intégration')
        booleanParam(name: 'RUN_DAST', defaultValue: true, description: 'Pile de test + scan OWASP ZAP')
    }

    environment {
        // JDK 21 : celui du nœud local (CI_JAVA_HOME, posé par ci/jenkins/init.groovy.d) ou celui de l'agent ARM64 AWS
        JAVA_HOME = "${env.CI_JAVA_HOME ?: '/usr/lib/jvm/java-21-openjdk-arm64'}"
        PATH = "${JAVA_HOME}/bin:${env.PATH}"
        // Services Maven et base de test de chacun (mêmes noms que ci.yml)
        SERVICES = 'identity-service core-banking-service payment-service notification-service financial-coach-service release-service api-gateway'
        // Images construites par Docker Compose pour la pile de test (préfixe = nom du projet Compose)
        IMAGES = 'identity-service core-banking-service payment-service notification-service financial-coach-service release-service api-gateway frontend'
        COMPOSE_PROJECT = 'neobank-ci'
        TEST_DB_USER = 'postgres'
        TEST_DB_PASSWORD = 'ci-only-password'   // base de test jetable, jamais exposée
        // Dépôt Maven partagé entre les services et les builds (exclu des scans)
        M2_REPO = "${env.WORKSPACE}/.m2-ci"
        // Images des outils : remplacer :latest par une version vérifiée pour figer les résultats
        TRIVY_IMAGE = 'aquasec/trivy:latest'
        GITLEAKS_IMAGE = 'ghcr.io/gitleaks/gitleaks:latest'
        SEMGREP_IMAGE = 'semgrep/semgrep:1.100.0'
        ZAP_IMAGE = 'ghcr.io/zaproxy/zaproxy:stable'
    }

    options {
        disableConcurrentBuilds()
        skipStagesAfterUnstable()
        timestamps()
        timeout(time: 150, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '15'))
    }

    stages {
        stage('Checkout') {
            steps {
                git branch: (params.BRANCH ?: 'main'),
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
                    docker --version
                    docker compose version
                '''
            }
        }

        stage('Clean Build Output') {
            steps {
                // target/ et reports/ peuvent appartenir à root (outils en conteneur) : suppression via un conteneur
                sh '''
                    for s in $SERVICES; do
                        docker run --rm -v "$WORKSPACE/$s:/workspace" alpine:3.21 rm -rf /workspace/target
                    done
                    docker run --rm -v "$WORKSPACE/frontend:/workspace" alpine:3.21 rm -rf /workspace/dist /workspace/node_modules
                    docker run --rm -v "$WORKSPACE:/workspace" alpine:3.21 rm -rf /workspace/reports
                    mkdir -p reports/zap reports/trivy
                '''
            }
        }

        stage('Secrets (Gitleaks)') {
            steps {
                // Tout l'historique Git est analysé ; --redact : aucun secret recopié dans le rapport
                sh '''
                    docker run --rm -v "$WORKSPACE:/repo" -w /repo \
                        -e GIT_CONFIG_COUNT=1 -e GIT_CONFIG_KEY_0=safe.directory -e GIT_CONFIG_VALUE_0=/repo \
                        "$GITLEAKS_IMAGE" \
                        git --redact --no-banner --exit-code 0 \
                        --report-format json --report-path /repo/reports/gitleaks-report.json /repo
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
            when { expression { params.RUN_TESTS != false } }
            steps {
                // Un test en échec fait échouer le build, mais n'empêche pas les scans de sécurité qui suivent
                catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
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
                catchError(buildResult: 'FAILURE', stageResult: 'FAILURE') {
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

        stage('SAST (Semgrep)') {
            steps {
                sh '''
                    docker run --rm -v "$WORKSPACE:/src" -w /src "$SEMGREP_IMAGE" \
                        semgrep scan \
                        --config=p/java \
                        --config=p/typescript \
                        --config=p/react \
                        --config=p/secrets \
                        --exclude=node_modules --exclude=dist --exclude=target --exclude=.m2-ci --exclude=reports \
                        --metrics=off \
                        --json --output=reports/semgrep-report.json . || true
                    docker run --rm -v "$WORKSPACE:/src" -w /src alpine:3.21 sh -c \
                        "grep -o '\\"severity\\": *\\"[A-Z]*\\"' reports/semgrep-report.json | sort | uniq -c" || true
                '''
            }
        }

        stage('SCA - dépendances (Trivy)') {
            steps {
                // Après "Package" : JAR construits (toutes les dépendances embarquées, transitives comprises) et
                // package-lock.json. "rootfs" lit les JAR, "fs" ne lit que les pom.xml. --offline-scan : Trivy
                // n'interroge pas Maven Central (réponses 429 en CI) ; ses bases restent dans le volume trivy-cache.
                sh '''
                    docker run --rm -v "$WORKSPACE:/src:ro" -v trivy-cache:/root/.cache "$TRIVY_IMAGE" \
                        rootfs --offline-scan --scanners vuln --severity HIGH,CRITICAL --exit-code 0 \
                        --skip-dirs /src/.m2-ci --skip-dirs /src/frontend/node_modules --skip-dirs /src/reports \
                        --format table /src
                    docker run --rm -v "$WORKSPACE:/src:ro" -v "$WORKSPACE/reports/trivy:/reports" \
                        -v trivy-cache:/root/.cache "$TRIVY_IMAGE" \
                        rootfs --offline-scan --scanners vuln --exit-code 0 \
                        --skip-dirs /src/.m2-ci --skip-dirs /src/frontend/node_modules --skip-dirs /src/reports \
                        --format json --output /reports/trivy-dependencies.json /src
                '''
            }
        }

        stage('Images Docker') {
            steps {
                // Secrets et clés JWT jetables pour la pile de test (exclus de Git), puis build des 8 images
                sh '''
                    sh ci/gen-test-env.sh
                    docker compose -p "$COMPOSE_PROJECT" -f docker-compose.yml -f ci/docker-compose.dast.yml build --pull
                '''
            }
        }

        stage('SCA - images (Trivy)') {
            steps {
                // Paquets du système (Alpine, Ubuntu) et bibliothèques contenues dans chaque image construite
                sh '''
                    for s in $IMAGES; do
                        image="$COMPOSE_PROJECT-$s"
                        echo "===== Trivy image $image"
                        docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v trivy-cache:/root/.cache \
                            -v "$WORKSPACE/reports/trivy:/reports" "$TRIVY_IMAGE" \
                            image --offline-scan --scanners vuln --exit-code 0 --format json --output "/reports/trivy-image-$s.json" "$image"
                        docker run --rm -v /var/run/docker.sock:/var/run/docker.sock -v trivy-cache:/root/.cache \
                            "$TRIVY_IMAGE" image --offline-scan --scanners vuln --severity HIGH,CRITICAL --exit-code 0 --quiet \
                            --format table "$image" | grep -E "^Total|^Report Summary|│ .*(jar|alpine|ubuntu|debian|node)" || true
                    done
                '''
            }
        }

        stage('DAST (OWASP ZAP)') {
            when { expression { params.RUN_DAST != false } }
            steps {
                // Pile complète sans port publié ; ZAP la scanne depuis son réseau interne
                sh '''
                    docker compose -p "$COMPOSE_PROJECT" -f docker-compose.yml -f ci/docker-compose.dast.yml \
                        up -d --wait --wait-timeout 600 frontend
                    docker compose -p "$COMPOSE_PROJECT" -f docker-compose.yml -f ci/docker-compose.dast.yml ps

                    chmod 777 reports/zap   # ZAP écrit ses rapports avec l'utilisateur "zap" de son image
                    cp ci/zap-rules.tsv reports/zap/zap-rules.tsv   # avertissements voulus ignorés, avec leur raison
                    zap() {   # $1 = nom du rapport, $2 = cible
                        echo "===== ZAP baseline $2"
                        docker run --rm --network "${COMPOSE_PROJECT}_backend" \
                            -v "$WORKSPACE/reports/zap:/zap/wrk:rw" "$ZAP_IMAGE" \
                            zap-baseline.py -t "$2" -c zap-rules.tsv -r "$1.html" -J "$1.json" -I || true
                    }
                    zap zap-frontend http://frontend:8080
                    zap zap-gateway  http://api-gateway:8080
                '''
            }
            post {
                always {
                    sh '''
                        docker compose -p "$COMPOSE_PROJECT" -f docker-compose.yml -f ci/docker-compose.dast.yml logs --no-color > reports/dast-stack.log 2>&1 || true
                        docker compose -p "$COMPOSE_PROJECT" -f docker-compose.yml -f ci/docker-compose.dast.yml down -v || true
                    '''
                }
            }
        }

        stage('Archive Artifacts') {
            steps {
                archiveArtifacts artifacts: '*/target/*.jar, */target/surefire-reports/*.xml, frontend/dist/**, reports/**',
                                 fingerprint: true,
                                 allowEmptyArchive: true
            }
        }
    }

    post {
        always {
            // Secrets jetables de la pile de test : jamais conservés dans le workspace
            sh 'rm -f .env; docker run --rm -v "$WORKSPACE/infra:/infra" alpine:3.21 rm -rf /infra/keys || true'
        }
        success {
            echo 'Build, tests et scans (Gitleaks, Semgrep, Trivy, ZAP) terminés : rapports dans reports/ (artefacts).'
        }
        failure {
            echo 'Échec de la pipeline CI NeoBank.'
        }
    }
}
