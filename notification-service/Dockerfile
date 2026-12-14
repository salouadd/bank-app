# ---- Étape 1 : build ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
# retryHandler : relance un téléchargement interrompu (réseau instable)
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 -q -Dmaven.wagon.http.retryHandler.count=5 clean package -DskipTests

# ---- Étape 2 : runtime ----
FROM eclipse-temurin:21-jre
WORKDIR /app
# curl : pour le HEALTHCHECK ; utilisateur non root (CONTRAT.md §9)
RUN apt-get update && apt-get upgrade -y && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd -r app && useradd -r -g app app
COPY --from=build /app/target/notification-service-0.0.1-SNAPSHOT.jar app.jar
USER app
EXPOSE 8084

# Prêt à recevoir du trafic (base joignable) : utilisé par Docker et Compose
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8084/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-jar", "app.jar"]
