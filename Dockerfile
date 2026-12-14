FROM maven:3.10-eclipse-temurin-25 AS build
WORKDIR /src

COPY pom.xml .
COPY src ./src
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app

COPY --from=build /src/target/*.jar /app/app.jar

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=65.0", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
