FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 -B -DskipTests package

FROM eclipse-temurin:21-jre

# curl : pour le HEALTHCHECK
RUN apt-get update && apt-get upgrade -y && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build --chown=10001:10001 /workspace/target/financial-coach-service-0.0.1-SNAPSHOT.jar app.jar
USER 10001

EXPOSE 8086

# Prêt à recevoir du trafic (base joignable) : utilisé par Docker et Compose (CONTRAT.md §9)
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8086/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
