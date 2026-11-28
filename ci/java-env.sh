#!/bin/sh
# Source this file (". ci/java-env.sh") to make sure a Temurin JDK of REQUIRED_JAVA_MAJOR
# is on PATH. Installs it if the current JDK is older:
#   - via apt (Adoptium repo) when running as root on Debian/Ubuntu (cloud VM / root Jenkins image)
#   - otherwise as a checksum-verified tarball under $HOME/.jdks (non-root Jenkins image)

REQUIRED_JAVA_MAJOR="${REQUIRED_JAVA_MAJOR:-25}"

java_major() {
    "$1" -XshowSettings:properties -version 2>&1 | awk -F'= ' '/java.specification.version/ {print $2}' | cut -d. -f1
}

current_java_ok() {
    command -v java >/dev/null 2>&1 || return 1
    [ "$(java_major java)" -ge "$REQUIRED_JAVA_MAJOR" ] 2>/dev/null
}

install_with_apt() {
    echo "☕ Installing temurin-${REQUIRED_JAVA_MAJOR}-jdk via apt..."
    apt-get update -qq
    apt-get install -y -qq wget apt-transport-https gpg ca-certificates
    install -d -m 0755 /etc/apt/keyrings
    wget -qO - https://packages.adoptium.net/artifactory/api/gpg/key/public | gpg --dearmor --yes -o /etc/apt/keyrings/adoptium.gpg
    CODENAME=$(. /etc/os-release && echo "${VERSION_CODENAME:-$UBUNTU_CODENAME}")
    echo "deb [signed-by=/etc/apt/keyrings/adoptium.gpg] https://packages.adoptium.net/artifactory/deb ${CODENAME} main" > /etc/apt/sources.list.d/adoptium.list
    apt-get update -qq
    apt-get install -y -qq "temurin-${REQUIRED_JAVA_MAJOR}-jdk"
    JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")
    for candidate in /usr/lib/jvm/temurin-${REQUIRED_JAVA_MAJOR}-jdk-*; do
        [ -x "$candidate/bin/java" ] && JAVA_HOME="$candidate" && break
    done
    export JAVA_HOME
}

install_tarball() {
    case "$(uname -m)" in
        x86_64|amd64) ARCH=x64 ;;
        aarch64|arm64) ARCH=aarch64 ;;
        *) echo "❌ Unsupported architecture $(uname -m)"; return 1 ;;
    esac
    TARGET="${HOME}/.jdks/temurin-${REQUIRED_JAVA_MAJOR}"
    if [ ! -x "${TARGET}/bin/java" ]; then
        echo "☕ Downloading Temurin ${REQUIRED_JAVA_MAJOR} JDK into ${TARGET}..."
        # Read download link + SHA-256 from the Adoptium assets API (no jq/python needed)
        API="https://api.adoptium.net/v3/assets/latest/${REQUIRED_JAVA_MAJOR}/hotspot?architecture=${ARCH}&image_type=jdk&os=linux&vendor=eclipse"
        PACKAGE_JSON=$(curl -fsSL "$API" | tr -d '\n' | grep -o '"package"[[:space:]]*:[[:space:]]*{[^}]*}' | head -1)
        URL=$(echo "$PACKAGE_JSON" | sed -n 's/.*"link"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p')
        EXPECTED=$(echo "$PACKAGE_JSON" | sed -n 's/.*"checksum"[[:space:]]*:[[:space:]]*"\([0-9a-f]\{64\}\)".*/\1/p')
        if [ -z "$URL" ] || [ -z "$EXPECTED" ]; then
            echo "❌ Could not read JDK download info from Adoptium API"
            return 1
        fi
        TMP=$(mktemp -d)
        curl -fsSL -o "${TMP}/jdk.tar.gz" "$URL"
        ACTUAL=$(sha256sum "${TMP}/jdk.tar.gz" | awk '{print $1}')
        if [ -z "$EXPECTED" ] || [ "$EXPECTED" != "$ACTUAL" ]; then
            echo "❌ JDK checksum mismatch (expected ${EXPECTED:-none}, got ${ACTUAL})"
            rm -rf "$TMP"
            return 1
        fi
        mkdir -p "$TARGET"
        tar -xzf "${TMP}/jdk.tar.gz" -C "$TARGET" --strip-components=1
        rm -rf "$TMP"
    fi
    export JAVA_HOME="$TARGET"
}

if current_java_ok; then
    if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/java" ]; then
        JAVA_HOME=$(dirname "$(dirname "$(readlink -f "$(command -v java)")")")
        export JAVA_HOME
    fi
elif [ -x "${HOME}/.jdks/temurin-${REQUIRED_JAVA_MAJOR}/bin/java" ]; then
    export JAVA_HOME="${HOME}/.jdks/temurin-${REQUIRED_JAVA_MAJOR}"
elif [ "$(id -u)" = "0" ] && command -v apt-get >/dev/null 2>&1; then
    install_with_apt || install_tarball
else
    install_tarball
fi

export PATH="${JAVA_HOME}/bin:${PATH}"
echo "☕ Using JDK at ${JAVA_HOME}: $(java -version 2>&1 | head -1)"
