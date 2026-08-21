FROM maven:3.9.8-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/mini-temporal-1.0.0.jar /app/mini-temporal.jar
COPY src/main/resources/public ./public
ENTRYPOINT ["java", "-jar", "/app/mini-temporal.jar"]
