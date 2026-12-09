# Контейнер «Серверний застосунок» (Лаб. 9) — модуль «Найм» SearchTalent
# Етап 1: збирання (образ з Maven і JDK 21); тести виконує етап test конвеєра
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src ./src
RUN mvn -B -q -DskipTests package

# Етап 2: мінімальний образ для запуску (лише JRE і jar)
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /src/target/searchtalent.jar /app/searchtalent.jar
RUN addgroup -S app && adduser -S app -G app
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --retries=5 CMD wget -qO- http://localhost:8080/health || exit 1
ENTRYPOINT ["java", "-jar", "/app/searchtalent.jar"]
