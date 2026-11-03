FROM docker.io/eclipse-temurin:21.0.12.1_1-jre-noble

WORKDIR /app
COPY --chown=10001:10001 build/libs/app.jar /app/app.jar

USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
