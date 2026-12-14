FROM maven:3.10.0-eclipse-temurin-21-alpine AS build

WORKDIR /workspace

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 -B -ntp dependency:go-offline

COPY src ./src
# Les tests tournent dans la CI, pas pendant docker build
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 -B -ntp package -DskipTests

FROM eclipse-temurin:21-jre-noble

# curl : pour le HEALTHCHECK
RUN apt-get update && apt-get upgrade -y && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --from=build /workspace/target/release-service-0.0.1-SNAPSHOT.jar /app/app.jar

# Volume des APK : créé ici avec le bon propriétaire, pour qu'un volume Docker nommé en hérite
RUN mkdir -p /app/data/tmp && chown -R 10001:10001 /app/data

USER 10001:10001
EXPOSE 8087

# Prêt à recevoir du trafic (base joignable) : utilisé par Docker et Compose (CONTRAT.md §9)
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8087/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
