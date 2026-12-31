# syntax=docker/dockerfile:1
# Builds one image: the React frontend is compiled and served by the Spring Boot application.
# BASE_PATH (such as /openreferee) serves the app under that path instead of the site root; it is
# fixed when the image is built, because the frontend's asset URLs are.

ARG BASE_PATH=

FROM node:24-alpine AS frontend
ARG BASE_PATH
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY frontend/ ./
RUN OPENREFEREE_BASE_PATH="$BASE_PATH" npm run build

FROM maven:3-eclipse-temurin-21 AS backend
WORKDIR /src/backend
COPY backend/pom.xml ./
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
COPY --from=frontend /src/frontend/dist ./src/main/resources/static
RUN mvn -B -q package -DskipTests

FROM eclipse-temurin:21-jre
ARG BASE_PATH
RUN useradd --system --uid 10001 --no-create-home openreferee
WORKDIR /app
COPY --from=backend /src/backend/target/openreferee-*.jar /app/app.jar
USER openreferee
EXPOSE 8080
ENV SPRING_PROFILES_ACTIVE=prod \
    OPENREFEREE_BASE_PATH=$BASE_PATH \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS "http://localhost:8080${OPENREFEREE_BASE_PATH}/actuator/health" || exit 1
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
