# Builds the application inside Docker (no local JDK or Gradle needed) and runs it on a JRE.
FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
# Gradle and the dependencies first: cached as long as the build files don't change.
COPY gradlew settings.gradle.kts build.gradle.kts ./
COPY gradle gradle
RUN ./gradlew --no-daemon dependencies > /dev/null
COPY src src
RUN ./gradlew --no-daemon bootJar

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /build/build/libs/mock-smarty.jar mock-smarty.jar
# The port is set per instance with SERVER_PORT (see compose.yaml).
ENTRYPOINT ["java", "-jar", "/app/mock-smarty.jar"]
