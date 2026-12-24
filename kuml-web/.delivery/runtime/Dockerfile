# The image tag is kept in lockstep with "@playwright/test" in kuml-web/package.json. Here the image is
# only a Node + build base, but one Playwright version everywhere keeps dependency bumps simple.
# PlaywrightVersionSyncTest (kuml-web) fails the build when the versions drift apart.
FROM mcr.microsoft.com/playwright:v1.66.1-noble AS build

USER root

RUN apt-get update \
    && apt-get install -y --no-install-recommends openjdk-21-jdk-headless \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /workspace
COPY . .

RUN chmod +x gradlew \
    && ./gradlew :kuml-cli:installDist --no-daemon

FROM eclipse-temurin:21-jre-noble

# Run unprivileged: the code is owned by root and only readable for the service user.
RUN groupadd --system kuml \
    && useradd --system --gid kuml --home-dir /opt/kuml --shell /usr/sbin/nologin kuml

WORKDIR /opt/kuml
COPY --from=build --chown=root:root /workspace/kuml-cli/build/install/kuml/ ./

EXPOSE 8080

# Binding to 0.0.0.0 inside the container requires authentication: set KUML_SERVE_TOKEN (the server refuses to
# start otherwise). The host port mapping stays on loopback in compose.yml.
USER kuml

ENTRYPOINT ["/opt/kuml/bin/kuml", "serve", "--host", "0.0.0.0", "--port", "8080"]
