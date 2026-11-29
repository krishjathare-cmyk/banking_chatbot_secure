FROM maven:3-eclipse-temurin-17-noble AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn --batch-mode --no-transfer-progress verify

FROM eclipse-temurin:17-jre-noble
WORKDIR /app
COPY --from=build /app/target/spring-boot-bankapp-docker.jar app.jar
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=50.0"
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
