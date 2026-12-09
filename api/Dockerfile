# Wraps the jar from `./kotlin package -m api -f executable-jar` and the web portal's release build,
# copied to build/web (see the Package steps in .github/workflows/build.yml), so build those first.
FROM eclipse-temurin:25-jre
COPY build/tasks/_api_executableJarJvm/api-jvm-executable.jar /app/api.jar
COPY build/web /app/web
ENV WEB_DIRECTORY=/app/web
EXPOSE 8080
CMD ["java", "-jar", "/app/api.jar"]
