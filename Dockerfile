# syntax=docker/dockerfile:1
# Multi-stage build for screenwise-app: Maven on JDK 25 builds; a JRE 25 image runs it as a non-root user.
# Base images pinned by digest (multi-arch index), tag kept for reading; Dependabot's docker
# ecosystem proposes updates.
FROM maven:3-eclipse-temurin-26@sha256:c30718f442eb39c55b2d45440bb849d8755ad8d9d6ef67aadefcce150267116f AS build
WORKDIR /src
# Dependencies get their own layer, keyed on the POMs only, so a source-only change reuses it. They
# live in the layer rather than a BuildKit cache mount, so they are cached wherever the layer is.
ENV MAVEN_OPTS="-Dmaven.repo.local=/m2"
COPY pom.xml ./
COPY screenwise-core/pom.xml screenwise-core/
COPY screenwise-app/pom.xml screenwise-app/
RUN mvn -B -q -pl screenwise-app -am dependency:go-offline
COPY screenwise-core screenwise-core
COPY screenwise-app screenwise-app
# The image build only packages. The unit suite and every check run in ./scripts/verify.sh (CI job
# "build"); the e2e suite then runs against this image.
RUN mvn -B -q -pl screenwise-app -am -DskipTests package \
    && cp screenwise-app/target/screenwise-app-*.jar /app.jar

FROM eclipse-temurin:25-jre@sha256:bb036ed6cfdc57e3da7c22634d15f1b840d2caf76183861c80e81ca4b5104abb
RUN useradd --system --uid 10001 --no-create-home screenwise \
    && apt-get update && apt-get install -y --no-install-recommends wget && rm -rf /var/lib/apt/lists/*
# /app is created as root, so the app cannot write next to its own jar.
WORKDIR /app
USER screenwise
COPY --from=build /app.jar /app/app.jar
EXPOSE 8080
# Heap sized from the container's memory limit (the rest is metaspace, threads, direct buffers and
# the snapshot rebuild's peak), and an OutOfMemoryError ends the process so the orchestrator restarts
# it rather than leave a half-working JVM in traffic. Replace the whole variable to change it and
# keep both flags (docs/runbook/deploy.md).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
# Exec form: java is PID 1 and receives SIGTERM itself, so server.shutdown=graceful drains requests
# and the decision writer flushes before the JVM exits.
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
