# Build: the tests run in CI, the image only packages the application.
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace
# Wrapper and build scripts first: the Gradle layer stays cached while only the sources change.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar -x test

# Run: JRE only, unprivileged user.
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
# Production profile by default; docker compose overrides it with `dev` for the demonstration data.
ENV SPRING_PROFILES_ACTIVE=prod
COPY --from=build /workspace/build/libs/order-management-*.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=3 \
    CMD wget -qO- http://localhost:8080/actuator/health > /dev/null || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
