# Build with the same Java major version used by the application.
FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# Resolve dependencies first so source-only changes can reuse this layer.
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
RUN mvn -B -ntp -DskipTests package
COPY docker/Healthcheck.java ./docker/Healthcheck.java
RUN mkdir -p /healthcheck && javac -d /healthcheck docker/Healthcheck.java

FROM eclipse-temurin:21.0.7_6-jre-jammy AS runtime
WORKDIR /app
RUN groupadd --system --gid 10001 app \
    && useradd --system --uid 10001 --gid app --home-dir /app app
COPY --from=build --chown=app:app /workspace/target/*.jar /app/app.jar
COPY --from=build --chown=app:app /healthcheck /app/healthcheck
USER 10001:10001
ENV SPRING_PROFILES_ACTIVE=prod
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=65.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 CMD ["java", "-cp", "/app/healthcheck", "Healthcheck"]
