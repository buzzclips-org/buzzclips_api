# Runtime only needs a JRE; the jar is built by Maven before docker build.
FROM eclipse-temurin:25-jre

WORKDIR /app

VOLUME /tmp

EXPOSE 8080

# Pull in OS security patches, then the runtime tools the app shells out to.
RUN apt-get update && \
    apt-get upgrade -y && \
    apt-get install -y --no-install-recommends ffmpeg gettext-base curl && \
    apt-get clean && \
    rm -rf /var/lib/apt/lists/*

# Run as an unprivileged user instead of root.
RUN groupadd --system app && useradd --system --gid app --home-dir /app --shell /usr/sbin/nologin app

ARG JAR_FILE=target/project_video-0.0.1-SNAPSHOT.jar
COPY ${JAR_FILE} app.jar

COPY entrypoint.sh /entrypoint.sh
COPY service-account.template.json /app/secrets/service-account.template.json

RUN chmod 0755 /entrypoint.sh && \
    chown -R app:app /app && \
    chmod 0700 /app/secrets

USER app

ENTRYPOINT ["/entrypoint.sh"]
