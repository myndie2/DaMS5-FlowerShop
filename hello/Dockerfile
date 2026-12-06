FROM docker.io/nginx/nginx-unprivileged:1.30.7-alpine-slim

USER root
RUN apk upgrade --no-cache busybox busybox-binsh ssl_client libcrypto3 libssl3

# Artifact compilé et vérifié par build_storefront, servi au même chemin public.
COPY --chown=101:101 dist/ /usr/share/nginx/html/hello/
COPY nginx.conf /etc/nginx/conf.d/default.conf

USER 101:101
EXPOSE 8080