# =============================================================================
# onboarding-service
#
# Multi-stage: Maven and the JDK stay in the build stage, so the runtime image
# ships a JRE and one jar. The runtime is Alpine-based and runs as a non-root
# user with no shell login.
# =============================================================================

# --- Stage 1: build ---------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /build

# Resolve dependencies against the POMs alone first. That layer is cached until
# a dependency changes, so an ordinary code edit does not re-download the world.
COPY backend/pom.xml ./pom.xml
COPY backend/common/pom.xml ./common/pom.xml
COPY backend/onboarding-service/pom.xml ./onboarding-service/pom.xml
COPY backend/screening-service/pom.xml ./screening-service/pom.xml
RUN mvn -B -q dependency:go-offline -DskipTests || true

COPY backend/ ./
# The image build compiles and packages; the test suites run in CI, where a
# failure blocks the pipeline rather than silently producing no image.
RUN mvn -B -pl onboarding-service -am package -DskipTests

# --- Stage 2: run -----------------------------------------------------------
FROM eclipse-temurin:21-jre-alpine AS runtime

# A dedicated unprivileged account. A compromised process should not be able to
# write to the image, so /app is owned by root and merely readable by the user.
RUN addgroup -S kyc && adduser -S -G kyc -H -s /sbin/nologin kyc

WORKDIR /app
COPY --from=build /build/onboarding-service/target/onboarding-service.jar /app/application.jar
RUN chown -R root:kyc /app && chmod -R 750 /app

USER kyc

# MaxRAMPercentage rather than a fixed -Xmx: the heap then tracks whatever the
# container is actually given, instead of being wrong on every host but one.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=70 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8081

ENTRYPOINT ["java", "-jar", "/app/application.jar"]
