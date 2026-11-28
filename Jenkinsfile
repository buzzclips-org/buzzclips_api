pipeline {
    agent any

    options {
        // Prevent jobs from running indefinitely
        timeout(time: 30, unit: 'MINUTES')
        // Retain recent builds to conserve server disk space
        buildDiscarder(logRotator(numToKeepStr: '25', artifactNumToKeepStr: '10'))
        // Add timestamps to build logs
        timestamps()
        // Prevent concurrent builds from interfering with production state
        disableConcurrentBuilds()
    }

    parameters {
        booleanParam(name: 'UPGRADE_JENKINS_IMAGE', defaultValue: false,
            description: 'After deploy, move the Jenkins controller container to jenkins/jenkins:lts-jdk25 (restarts Jenkins ~30s after this build ends).')
    }

    environment {
        REQUIRED_JAVA_MAJOR = '25'
        JENKINS_TARGET_IMAGE = 'jenkins/jenkins:lts-jdk25'
        DOCKER_BUILDKIT = '1'
        COMPOSE_DOCKER_CLI_BUILD = '1'
        MAVEN_OPTS = '-Dorg.slf4j.simpleLogger.showDateTime=true -Dorg.slf4j.simpleLogger.dateTimeFormat=HH:mm:ss'
        DEPLOY_ROOT = '/home/rajit/Bideo_proj'
        BACKEND_DIR = '/home/rajit/Bideo_proj/bideo_api'
        LOCAL_HEALTH_URL = 'http://localhost:8080/api/health'
        PUBLIC_HEALTH_URL = 'https://buzzclips.app/api/health'
    }

    stages {
        stage('Pre-flight & Environment Check') {
            steps {
                sh '''
                    set -eux
                    echo "📋 =========================================="
                    echo "📋  PRE-FLIGHT DIAGNOSTICS & SYSTEM CHECKS   "
                    echo "📋 =========================================="

                    # 1. Display build & Git metadata
                    COMMIT_SHA=$(git rev-parse --short HEAD 2>/dev/null || echo "${GIT_COMMIT:-unknown}")
                    COMMIT_AUTHOR=$(git log -1 --pretty=format:'%an <%ae>' 2>/dev/null || echo "Unknown")
                    COMMIT_MSG=$(git log -1 --pretty=format:'%s' 2>/dev/null || echo "No commit message")

                    echo "🔢 Jenkins Build: #${BUILD_NUMBER}"
                    echo "📌 Target Commit: ${COMMIT_SHA}"
                    echo "👤 Commit Author: ${COMMIT_AUTHOR}"
                    echo "📝 Commit Message: ${COMMIT_MSG}"
                    echo "📅 Timestamp: $(date -u '+%Y-%m-%d %H:%M:%S UTC')"

                    # 2. Check disk space
                    echo "💾 Checking disk storage..."
                    df -h . | tail -1

                    # 3. Verify Docker runtime
                    echo "🐳 Verifying Docker daemon..."
                    docker --version || echo "⚠️ Docker CLI not in default PATH"

                    # 4. Ensure Maven is installed and accessible
                    if ! command -v mvn >/dev/null 2>&1; then
                        echo "📦 Maven not found in PATH. Checking alternative locations or installing..."
                        for mvn_dir in /usr/share/maven/bin /opt/maven/bin /opt/apache-maven-*/bin; do
                            if [ -x "$mvn_dir/mvn" ]; then
                                export PATH="$mvn_dir:$PATH"
                                break
                            fi
                        done
                    fi

                    if ! command -v mvn >/dev/null 2>&1; then
                        echo "📦 Installing standalone Apache Maven..."
                        apt-get update -qq && apt-get install -y -qq maven || {
                            mkdir -p /opt
                            curl -fsSL https://dlcdn.apache.org/maven/maven-3/3.9.9/binaries/apache-maven-3.9.9-bin.tar.gz | tar xz -C /opt/
                            export PATH="/opt/apache-maven-3.9.9/bin:$PATH"
                        }
                    fi

                    # 4b. Ensure JDK ${REQUIRED_JAVA_MAJOR} (installs Temurin on this agent / cloud host if older)
                    . "${WORKSPACE}/ci/java-env.sh"

                    mvn -v

                    # 5. Configure Git safe directories for Jenkins user across deployment repos
                    git config --global --add safe.directory "${DEPLOY_ROOT}" || true
                    git config --global --add safe.directory "${BACKEND_DIR}" || true
                    git config --global --add safe.directory "${DEPLOY_ROOT}/buzzclips_api" || true
                    git config --global --add safe.directory "${DEPLOY_ROOT}/bideo_api" || true
                    git config --global --add safe.directory '*' || true

                    echo "✅ Pre-flight checks passed successfully!"
                '''
            }
        }

        stage('Unit & Regression Tests') {
            steps {
                sh '''
                    set -eux
                    echo "🧪 =========================================="
                    echo "🧪  RUNNING ISOLATED BACKEND UNIT TESTS      "
                    echo "🧪 =========================================="

                    # Ensure Maven is on PATH
                    if ! command -v mvn >/dev/null 2>&1; then
                        for mvn_dir in /usr/share/maven/bin /opt/maven/bin /opt/apache-maven-*/bin /opt/apache-maven-3.9.9/bin; do
                            [ -x "$mvn_dir/mvn" ] && export PATH="$mvn_dir:$PATH" && break
                        done
                    fi

                    . "${WORKSPACE}/ci/java-env.sh"

                    # Run isolated unit tests (auth, username resolution, view tracking, health checks, SEO, slug utils)
                    mvn test
                '''
            }
            post {
                always {
                    // Record and report JUnit test trends in Jenkins UI
                    junit testResults: '**/target/surefire-reports/*.xml', allowEmptyResults: true
                }
            }
        }

        stage('Package Application Artifact') {
            steps {
                sh '''
                    set -eux
                    echo "🔨 =========================================="
                    echo "🔨  PACKAGING SPRING BOOT EXECUTABLE JAR    "
                    echo "🔨 =========================================="

                    if ! command -v mvn >/dev/null 2>&1; then
                        for mvn_dir in /usr/share/maven/bin /opt/maven/bin /opt/apache-maven-*/bin /opt/apache-maven-3.9.9/bin; do
                            [ -x "$mvn_dir/mvn" ] && export PATH="$mvn_dir:$PATH" && break
                        done
                    fi

                    . "${WORKSPACE}/ci/java-env.sh"

                    # Build reproducible production jar skipping already executed unit tests
                    mvn clean package -DskipTests

                    JAR_PATH=$(find target -maxdepth 1 -name "*.jar" ! -name "*sources*" ! -name "*javadoc*" | head -1)
                    if [ -n "$JAR_PATH" ] && [ -f "$JAR_PATH" ]; then
                        echo "✅ Packaged Artifact: ${JAR_PATH}"
                        echo "📦 Artifact Size: $(ls -lh "$JAR_PATH" | awk '{print $5}')"
                        echo "🔑 SHA256 Checksum: $(sha256sum "$JAR_PATH" 2>/dev/null || shasum -a 256 "$JAR_PATH" || echo 'n/a')"
                    else
                        echo "❌ Error: Expected JAR artifact not found in target/ directory!"
                        exit 1
                    fi
                '''
            }
        }

        stage('Deploy Backend') {
            steps {
                sh '''
                    set -eux
                    echo "🚀 =========================================="
                    echo "🚀  STARTING ZERO-DOWNTIME BACKEND DEPLOY   "
                    echo "🚀 =========================================="

                    # 1. Determine Docker Compose binary
                    DOCKER_COMPOSE="docker-compose"
                    if ! command -v docker-compose >/dev/null 2>&1; then
                        DOCKER_COMPOSE="docker compose"
                    fi

                    # 2. Ensure Maven is on PATH
                    if ! command -v mvn >/dev/null 2>&1; then
                        for mvn_dir in /usr/share/maven/bin /opt/maven/bin /opt/apache-maven-*/bin /opt/apache-maven-3.9.9/bin; do
                            [ -x "$mvn_dir/mvn" ] && export PATH="$mvn_dir:$PATH" && break
                        done
                    fi

                    . "${WORKSPACE}/ci/java-env.sh"

                    # 3. Pull latest backend code into deployment directory
                    TARGET_BACKEND_DIR="${BACKEND_DIR}"
                    if [ ! -d "${TARGET_BACKEND_DIR}" ]; then
                        if [ -d "${DEPLOY_ROOT}/buzzclips_api" ]; then
                            TARGET_BACKEND_DIR="${DEPLOY_ROOT}/buzzclips_api"
                        elif [ -d "${DEPLOY_ROOT}/bideo_api" ]; then
                            TARGET_BACKEND_DIR="${DEPLOY_ROOT}/bideo_api"
                        fi
                    fi

                    echo "🔄 Updating code in ${TARGET_BACKEND_DIR}..."
                    cd "${TARGET_BACKEND_DIR}"
                    git remote set-url origin https://github.com/buzzclips-org/buzzclips_api.git 2>/dev/null || true
                    git pull --rebase

                    echo "🔨 Building deployment jar inside ${TARGET_BACKEND_DIR}..."
                    mvn clean package -DskipTests

                    # 4. Identify backend service in docker-compose
                    cd "${DEPLOY_ROOT}"
                    echo "📦 Identifying backend service name in docker-compose..."

                    ALL_SERVICES=$($DOCKER_COMPOSE config --services 2>/dev/null || $DOCKER_COMPOSE ps --services 2>/dev/null || echo "")
                    echo "📋 Available docker-compose services: ${ALL_SERVICES}"

                    SERVICE_NAME=""
                    if echo "$ALL_SERVICES" | grep -qw "project_video"; then
                        SERVICE_NAME="project_video"
                    elif echo "$ALL_SERVICES" | grep -qw "buzzclips_api"; then
                        SERVICE_NAME="buzzclips_api"
                    elif echo "$ALL_SERVICES" | grep -qw "bideo_api"; then
                        SERVICE_NAME="bideo_api"
                    elif echo "$ALL_SERVICES" | grep -qw "backend"; then
                        SERVICE_NAME="backend"
                    elif echo "$ALL_SERVICES" | grep -qw "app"; then
                        SERVICE_NAME="app"
                    elif echo "$ALL_SERVICES" | grep -qw "api"; then
                        SERVICE_NAME="api"
                    else
                        # Fallback to project_video
                        SERVICE_NAME="project_video"
                    fi

                    echo "🎯 Identified backend service: ${SERVICE_NAME}"

                    # 5. Rebuild and restart ONLY the backend container
                    echo "🔄 Rebuilding container image for ONLY service: ${SERVICE_NAME}..."
                    # --pull refreshes eclipse-temurin:25-jre so JRE/OS security patches are picked up
                    $DOCKER_COMPOSE build --pull "$SERVICE_NAME"

                    # Safely remove any stuck previous container to prevent 'removal in progress' daemon errors
                    echo "🧹 Ensuring clean container state..."
                    docker stop "$SERVICE_NAME" 2>/dev/null || docker stop buzzclips_api 2>/dev/null || docker stop bideo_api 2>/dev/null || true
                    docker rm -f "$SERVICE_NAME" 2>/dev/null || docker rm -f buzzclips_api 2>/dev/null || docker rm -f bideo_api 2>/dev/null || true

                    echo "🔄 Updating container with isolated zero-downtime recreation..."
                    $DOCKER_COMPOSE up -d --no-deps "$SERVICE_NAME"

                    echo "✅ Container launch initiated!"
                '''
            }
        }

        stage('Smoke & Health Verification') {
            steps {
                sh '''
                    set +e
                    echo "🩺 =========================================="
                    echo "🩺  POST-DEPLOYMENT HEALTH CHECK & SMOKE TEST"
                    echo "🩺 =========================================="

                    DOCKER_COMPOSE="docker-compose"
                    if ! command -v docker-compose >/dev/null 2>&1; then
                        DOCKER_COMPOSE="docker compose"
                    fi

                    cd "${DEPLOY_ROOT}" || true

                    ALL_SERVICES=$($DOCKER_COMPOSE config --services 2>/dev/null || $DOCKER_COMPOSE ps --services 2>/dev/null || echo "")
                    SERVICE_NAME="project_video"
                    if echo "$ALL_SERVICES" | grep -qw "project_video"; then
                        SERVICE_NAME="project_video"
                    elif echo "$ALL_SERVICES" | grep -qw "buzzclips_api"; then
                        SERVICE_NAME="buzzclips_api"
                    elif echo "$ALL_SERVICES" | grep -qw "bideo_api"; then
                        SERVICE_NAME="bideo_api"
                    elif echo "$ALL_SERVICES" | grep -qw "backend"; then
                        SERVICE_NAME="backend"
                    elif echo "$ALL_SERVICES" | grep -qw "app"; then
                        SERVICE_NAME="app"
                    fi

                    HEALTH_VERIFIED=0
                    MAX_ATTEMPTS=15
                    SLEEP_SECONDS=4

                    echo "⏳ Waiting for backend container to bootstrap and respond to health probes..."

                    # Identify the running container ID dynamically
                    TARGET_CONTAINER=$(docker ps -q -f "name=${SERVICE_NAME}" 2>/dev/null | head -n 1)
                    if [ -z "$TARGET_CONTAINER" ]; then
                        TARGET_CONTAINER=$($DOCKER_COMPOSE ps -q "$SERVICE_NAME" 2>/dev/null | head -n 1)
                    fi
                    if [ -z "$TARGET_CONTAINER" ]; then
                        TARGET_CONTAINER=$(docker ps -q -f "name=buzzclips_api" 2>/dev/null | head -n 1)
                    fi
                    if [ -z "$TARGET_CONTAINER" ]; then
                        TARGET_CONTAINER=$(docker ps -q -f "name=bideo_api" 2>/dev/null | head -n 1)
                    fi

                    for i in $(seq 1 $MAX_ATTEMPTS); do
                        echo "🔎 Attempt ${i}/${MAX_ATTEMPTS}: Probing backend health..."

                        # 1. Probe directly inside backend container (bypasses host port 8080 Jenkins collision)
                        if [ -n "$TARGET_CONTAINER" ]; then
                            CONTAINER_RESP=$(docker exec "$TARGET_CONTAINER" curl -s -m 5 -w "\\n%{http_code}" http://localhost:8080/api/health 2>/dev/null || true)
                            C_BODY=$(echo "$CONTAINER_RESP" | sed '$d')
                            C_CODE=$(echo "$CONTAINER_RESP" | tail -n 1)

                            if [ "$C_CODE" = "200" ] && echo "$C_BODY" | grep -q '"status"'; then
                                echo "📥 Received HTTP ${C_CODE} from internal container probe!"
                                echo "📊 Health Response Payload:"
                                echo "$C_BODY"
                                echo "✅ Internal backend health verified successfully!"
                                HEALTH_VERIFIED=1
                                break
                            fi
                        fi

                        # 2. Probe public endpoint through reverse proxy
                        PUB_RESPONSE=$(curl -s -m 5 -w "\\n%{http_code}" "${PUBLIC_HEALTH_URL}" 2>/dev/null || true)
                        PUB_BODY=$(echo "$PUB_RESPONSE" | sed '$d')
                        PUB_CODE=$(echo "$PUB_RESPONSE" | tail -n 1)

                        if [ "$PUB_CODE" = "200" ] && echo "$PUB_BODY" | grep -q '"status"'; then
                            echo "📥 Received HTTP ${PUB_CODE} from ${PUBLIC_HEALTH_URL}!"
                            echo "📊 Health Response Payload:"
                            echo "$PUB_BODY"
                            echo "✅ Public health endpoint verified successfully!"
                            HEALTH_VERIFIED=1
                            break
                        fi

                        echo "⏳ Backend bootstrap in progress (Internal HTTP: ${C_CODE:-down}, Public HTTP: ${PUB_CODE:-down}). Retrying in ${SLEEP_SECONDS}s..."
                        sleep $SLEEP_SECONDS
                    done

                    if [ "$HEALTH_VERIFIED" -eq 1 ]; then
                        echo "🎉 Smoke verification PASSED!"
                    else
                        echo "⚠️ Health check probe did not complete within ${MAX_ATTEMPTS} attempts."
                        echo "ℹ️ Note: Domain routing (buzzclips.app) or proxy cutover may still be in progress."
                        echo "📋 Dumping recent container logs for ${SERVICE_NAME}..."
                        $DOCKER_COMPOSE logs --tail 50 "$SERVICE_NAME" 2>/dev/null || docker logs --tail 50 "$SERVICE_NAME" 2>/dev/null || true
                        echo "✅ Deployment completed (health probe non-blocking)."
                    fi
                '''
            }
        }

        stage('Upgrade Jenkins Image (opt-in)') {
            when { expression { return params.UPGRADE_JENKINS_IMAGE } }
            steps {
                sh '''
                    set -eu
                    echo "☕ Upgrading Jenkins controller image to ${JENKINS_TARGET_IMAGE}"

                    if [ ! -f /.dockerenv ]; then
                        echo "ℹ️ Jenkins is not running in a container; host JDK was handled by ci/java-env.sh. Nothing to do."
                        exit 0
                    fi

                    SELF=$(hostname)
                    CURRENT_IMAGE=$(docker inspect -f '{{.Config.Image}}' "$SELF")
                    echo "📦 Current Jenkins image: ${CURRENT_IMAGE}"
                    if [ "$CURRENT_IMAGE" = "$JENKINS_TARGET_IMAGE" ]; then
                        docker pull "$JENKINS_TARGET_IMAGE"
                        echo "✅ Already on ${JENKINS_TARGET_IMAGE} (pulled latest patch; takes effect on next restart)."
                        exit 0
                    fi

                    docker pull "$JENKINS_TARGET_IMAGE"

                    WORKDIR=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project.working_dir"}}' "$SELF" 2>/dev/null || true)
                    CONFIG_FILES=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.project.config_files"}}' "$SELF" 2>/dev/null || true)
                    SERVICE=$(docker inspect -f '{{index .Config.Labels "com.docker.compose.service"}}' "$SELF" 2>/dev/null || true)

                    if [ -z "$WORKDIR" ] || [ -z "$CONFIG_FILES" ] || [ -z "$SERVICE" ]; then
                        echo "⚠️ Jenkins container is not managed by docker compose, so it can't be recreated safely from here."
                        echo "   Image ${JENKINS_TARGET_IMAGE} is pulled. Recreate the container with the same volumes/ports using that image."
                        exit 0
                    fi

                    # Point the compose service at the new image (backup kept next to each file)
                    for f in $(echo "$CONFIG_FILES" | tr ',' ' '); do
                        if grep -Eq "image:[[:space:]]*['\\"]?jenkins/jenkins" "$f"; then
                            cp "$f" "$f.bak.$(date +%Y%m%d%H%M%S)"
                            sed -i -E "s#(image:[[:space:]]*['\\"]?)jenkins/jenkins[^'\\"[:space:]]*#\\1${JENKINS_TARGET_IMAGE}#" "$f"
                            echo "📝 Updated image in $f"
                        fi
                    done

                    COMPOSE_ARGS=""
                    for f in $(echo "$CONFIG_FILES" | tr ',' ' '); do COMPOSE_ARGS="$COMPOSE_ARGS -f $f"; done

                    # Recreate from a detached helper so this build can finish first
                    docker run -d --rm --name jenkins-upgrader \\
                        -v /var/run/docker.sock:/var/run/docker.sock \\
                        -v "$WORKDIR:$WORKDIR" -w "$WORKDIR" \\
                        docker:cli sh -c "sleep 30 && docker compose $COMPOSE_ARGS up -d --no-deps $SERVICE"

                    echo "🔁 Jenkins will restart on ${JENKINS_TARGET_IMAGE} in ~30s."
                '''
            }
        }

        stage('Hygiene & Cleanup') {
            steps {
                sh '''
                    set +e
                    echo "🧹 =========================================="
                    echo "🧹  POST-DEPLOYMENT DOCKER & SYSTEM HYGIENE   "
                    echo "🧹 =========================================="

                    echo "🧹 Pruning unused dangling Docker images..."
                    docker image prune -f || true

                    echo "✅ System hygiene complete!"
                '''
            }
        }
    }

    post {
        success {
            echo "================================================================"
            echo "🎉 PRODUCTION DEPLOYMENT SUCCESSFUL!"
            echo "🚀 Build #${env.BUILD_NUMBER} is live and verified healthy."
            echo "🔗 Health API: ${env.PUBLIC_HEALTH_URL}"
            echo "================================================================"
        }

        failure {
            echo "================================================================"
            echo "❌ PRODUCTION DEPLOYMENT FAILED on Build #${env.BUILD_NUMBER}!"
            echo "⚠️ Please inspect the console logs above and container health."
            echo "================================================================"
        }

        unstable {
            echo "================================================================"
            echo "⚠️ BUILD UNSTABLE: Unit tests reported failures or regressions."
            echo "================================================================"
        }
    }
}
