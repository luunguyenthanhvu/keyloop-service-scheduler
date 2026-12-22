# syntax=docker/dockerfile:1
# Docker-first build (P-7): running the app and running the tests need only Docker.
#   App:   docker compose up --build            (stop with: docker compose down -v)
#   Tests: docker compose run --rm test         (Testcontainers talks to the host Docker daemon)

# ---- build: JDK 21 + the project's Maven wrapper (same Maven version as local builds) -------------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Dependencies first, so this layer is reused until pom.xml changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -q dependency:go-offline

# lombok.config makes @RequiredArgsConstructor copy @Qualifier (TransactionConfig templates); without it the
# context cannot choose between the two TransactionTemplate beans.
COPY lombok.config ./
COPY src src
RUN ./mvnw -B -q package -DskipTests

# ---- test: same toolchain and sources; runs ./mvnw verify on demand (compose service "test") -------
FROM build AS test
CMD ["./mvnw", "-B", "verify"]

# ---- runtime: JRE only, non-root -----------------------------------------------------------------
FROM eclipse-temurin:21-jre AS runtime
RUN groupadd --system spring && useradd --system --gid spring spring
WORKDIR /app
COPY --from=build /workspace/target/keyloop-service-scheduler-*.jar app.jar
USER spring
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
