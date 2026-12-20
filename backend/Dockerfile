# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN --mount=type=cache,target=/root/.m2/repository mvn -B -ntp -DskipTests -Dmaven.wagon.http.retryHandler.count=3 package
FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/aquarent-api-0.1.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
