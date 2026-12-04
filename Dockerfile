# Build the Java app and generated gRPC classes, then copy only the runnable jar into a smaller JRE image.
FROM maven:3.9.8-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/mini-temporal-1.0.0.jar /app/mini-temporal.jar
COPY src/main/resources/public ./public
# RDS sslmode=verify-full needs the AWS CA bundle; pull the current official bundle at image build time.
RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates curl \
    && curl -fsSL https://truststore.pki.rds.amazonaws.com/global/global-bundle.pem -o /app/rds-global-bundle.pem \
    && chown 10001:10001 /app/rds-global-bundle.pem \
    && apt-get purge -y --auto-remove curl \
    && rm -rf /var/lib/apt/lists/*
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/mini-temporal.jar"]
