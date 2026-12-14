FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 dependency:go-offline -B

COPY src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -Daether.connector.http.retryHandler.count=10 -Daether.transport.http.retryHandler.count=10 -Daether.connector.basic.threads=2 clean package -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

# curl : pour le HEALTHCHECK ; utilisateur non root (CONTRAT.md §9)
RUN apk upgrade --no-cache \
    && apk add --no-cache curl \
    && addgroup -S app && adduser -S -G app app \
    && mkdir -p /app/uploads/kyc /tmp/app \
    && chown -R app:app /app/uploads /tmp/app
COPY --from=builder /build/target/*.jar app.jar

EXPOSE 8081
USER app:app

# Prêt à recevoir du trafic (base joignable) : utilisé par Docker et Compose
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=3 \
    CMD curl -fsS http://127.0.0.1:8081/actuator/health/readiness || exit 1

ENTRYPOINT ["java", "-Djava.io.tmpdir=/tmp/app", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
