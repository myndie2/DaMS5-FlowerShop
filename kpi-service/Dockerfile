FROM docker.io/eclipse-temurin:21.0.12.1_1-jre-noble

# CVE-2026-109518 : corriger APT avant de passer à l'utilisateur applicatif.
# Désactiver les retries pendant la mise à jour du client APT vulnérable.
RUN set -eux; \
    apt-get -o Acquire::Retries=0 update; \
    apt-get -o Acquire::Retries=0 install -y --no-install-recommends --only-upgrade apt libapt-pkg6.0t64; \
    dpkg --compare-versions "$(dpkg-query -W -f='${Version}' apt)" ge 2.8.4ubuntu0.1; \
    dpkg --compare-versions "$(dpkg-query -W -f='${Version}' libapt-pkg6.0t64)" ge 2.8.4ubuntu0.1; \
    rm -rf /var/lib/apt/lists/*

WORKDIR /app
COPY --chown=10001:10001 build/libs/app.jar /app/app.jar

USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
