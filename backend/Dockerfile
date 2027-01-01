# Build from this folder: docker build -t business-os-backend .
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /app
# Dependencies first, so that a code change does not download them again.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
# Tests need Docker (Testcontainers), so run them before building the image.
RUN mvn -B -q package -Dmaven.test.skip=true && cp target/*.jar app.jar

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system app && mkdir -p /data/files /data/lead-details && chown app /data/files /data/lead-details
COPY --from=build /app/app.jar app.jar
USER app
# Used when FILE_STORAGE=local. Mount a volume here to keep uploaded files.
ENV FILE_LOCAL_DIR=/data/files
# Pictures clients send are always kept on disk. Mount a volume here too.
ENV LEAD_DETAILS_DIR=/data/lead-details
ENV SERVER_PORT=9122
EXPOSE 9122
ENTRYPOINT ["java", "-jar", "app.jar"]
