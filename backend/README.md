# Business OS Backend

Java 21 / Spring Boot 3 modular monolith backend built with Maven.

## Prerequisites

- **Java**: JDK 21
- **Maven**: 3.9+
- **Docker**: Docker Engine and Docker Compose v2 (for local PostgreSQL)

## 1. Start PostgreSQL

From the `infrastructure/` directory, start the PostgreSQL container:

```bash
cd ../infrastructure
docker compose up -d
```

Wait until the database health check reports `healthy`:

```bash
docker compose ps
```

Default local database settings (override via environment variables as needed):
- `SPRING_DATASOURCE_URL` (default: `jdbc:postgresql://localhost:5433/business_os`)
- `SPRING_DATASOURCE_USERNAME` (default: `business_os`)
- `SPRING_DATASOURCE_PASSWORD` (default: `business_os`)

## 2. Run Tests

Run the test suite independently from the `backend/` directory:

```bash
mvn test
```

## 3. Run Spring Boot

Start the application using the `local` profile:

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

Or build the executable JAR and run it:

```bash
mvn clean package
java -jar target/business-os-backend-0.1.0-SNAPSHOT.jar --spring.profiles.active=local
```

## 4. Verify the Health Endpoint

Once the application is running (default port `8080`), query Spring Boot Actuator:

```bash
curl -s http://localhost:8080/actuator/health
```

Expected response when running with the `local` profile and PostgreSQL connected:

```json
{"status":"UP","components":{"db":{"status":"UP","details":{"database":"PostgreSQL","validationQuery":"isValid()"}},"diskSpace":{"status":"UP",...},"ping":{"status":"UP"}}}
```
