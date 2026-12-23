# Build the Spring Boot jar with Maven, then run it on a slim JRE as a non-root user.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
# Dependencies first, so they stay cached until pom.xml changes.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package && cp target/*.jar app.jar

FROM eclipse-temurin:17-jre
RUN groupadd --system app && useradd --system --gid app app
WORKDIR /app
COPY --from=build /app/app.jar app.jar
# The app writes its rolling log to logs/ (mount a volume here to keep logs across rebuilds).
RUN mkdir -p /app/logs && chown app:app /app/logs
USER app
EXPOSE 9090
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
