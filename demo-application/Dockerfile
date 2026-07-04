# Multi-Stage Dockerfile for the demo-application

# ---- Build stage ----
FROM eclipse-temurin:17-jdk-alpine AS builder

WORKDIR /build

# Copy root pom and install starter first
COPY pom.xml /project/pom.xml
COPY multitenancy-spring-boot-starter /project/multitenancy-spring-boot-starter
COPY demo-application /project/demo-application

WORKDIR /project

RUN apk add --no-cache maven && \
    mvn clean install -DskipTests

# ---- Runtime stage ----
FROM eclipse-temurin:17-jre-alpine

WORKDIR /app

COPY --from=builder /project/demo-application/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]
