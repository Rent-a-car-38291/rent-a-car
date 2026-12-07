# Wraps the jar from `./kotlin package -m api -f executable-jar`, so run that first (CI does).
FROM eclipse-temurin:25-jre
COPY build/tasks/_api_executableJarJvm/api-jvm-executable.jar /app/api.jar
EXPOSE 8080
CMD ["java", "-jar", "/app/api.jar"]
