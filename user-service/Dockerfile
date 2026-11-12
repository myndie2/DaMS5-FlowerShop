FROM docker.io/eclipse-temurin:21.0.12.1_1-jre-noble

# Même correctif APT que les autres services Java du projet.
RUN set -eux; \
    apt-get -o Acquire::Retries=0 update; \
    apt-get -o Acquire::Retries=0 install -y --no-install-recommends --only-upgrade apt libapt-pkg6.0t64; \
    dpkg --compare-versions "$(dpkg-query -W -f='${Version}' apt)" ge 2.8.4ubuntu0.1; \
    dpkg --compare-versions "$(dpkg-query -W -f='${Version}' libapt-pkg6.0t64)" ge 2.8.4ubuntu0.1; \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app
# JAR produit et testé par test_user_service, sans recompilation Docker.
COPY --chown=10001:10001 build/libs/user-service.jar /app/app.jar
USER 10001:10001
EXPOSE 8081
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
