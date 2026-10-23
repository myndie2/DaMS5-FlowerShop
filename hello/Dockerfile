FROM docker.io/nginx/nginx-unprivileged:1.30.6-alpine-slim

COPY --chown=101:101 index.html /usr/share/nginx/html/hello/index.html

USER 101:101
EXPOSE 8080