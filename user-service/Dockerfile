# Stage 1: Build de l'application
FROM eclipse-temurin:17-jdk AS build
WORKDIR /app
COPY . .
RUN ./gradlew bootJar -x test

# Stage 2: Exécution avec utilisateur non-root (Sécurité)
FROM eclipse-temurin:17-jre
WORKDIR /app

# Copier le JAR exécutable généré par bootJar
COPY --from=build /app/build/libs/user-service.jar app.jar

# Sécurité : Création d'un utilisateur non-privilégié (Debian/Ubuntu syntax)
RUN addgroup --system --gid 10001 appgroup && adduser --system --uid 10001 --ingroup appgroup appuser
USER 10001:10001

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]