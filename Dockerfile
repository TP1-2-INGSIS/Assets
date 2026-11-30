# syntax=docker/dockerfile:1

# ---- Build stage ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

COPY gradlew .
COPY gradle gradle
COPY build.gradle settings.gradle ./
COPY config config
COPY src src

RUN chmod +x ./gradlew && ./gradlew bootJar --no-daemon

# ---- Run stage ----
# Imagen base de Monitoring: JRE 21 (eclipse-temurin, Ubuntu) + agente de New Relic en /opt/newrelic.
FROM ghcr.io/tp1-2-ingsis/monitoring-config:latest
WORKDIR /app

# Usuario no-root por seguridad (la imagen base es Ubuntu/Debian, no Alpine).
# En runtime solo se escribe en /tmp (java.io.tmpdir): directorios de trabajo de Tomcat, librerías
# nativas que extrae Netty (cliente HTTP del SDK de Azure) y los jars que desempaca el agente de
# New Relic. El log del agente va a STDOUT (NEW_RELIC_LOG_FILE_NAME=STDOUT en la imagen base).
# /app y /opt/newrelic quedan de root y este usuario solo los lee.
RUN groupadd --system spring && useradd --system --gid spring spring
USER spring:spring

COPY --from=build /workspace/build/libs/*.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
