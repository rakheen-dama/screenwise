# syntax=docker/dockerfile:1
# Multi-stage build for screenwise-app. Draft: T-014 proves it and fixes tags that do not exist.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /src
COPY pom.xml ./
COPY screenwise-core/pom.xml screenwise-core/
COPY screenwise-app/pom.xml screenwise-app/
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl screenwise-app -am dependency:go-offline || true
COPY screenwise-core screenwise-core
COPY screenwise-app screenwise-app
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -pl screenwise-app -am -DskipTests package \
    && cp screenwise-app/target/*.jar /app.jar
# Tests are NOT skipped in general: this image is built by scripts/e2e.sh after ./scripts/verify.sh
# has run the unit suite. The image build only packages.

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 --no-create-home screenwise \
    && apt-get update && apt-get install -y --no-install-recommends wget && rm -rf /var/lib/apt/lists/*
USER screenwise
WORKDIR /app
COPY --from=build /app.jar /app/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
