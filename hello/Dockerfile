FROM docker.io/nginxinc/nginx-unprivileged:1.30.5-alpine-slim

COPY --chown=101:101 index.html /usr/share/nginx/html/hello/index.html

USER 101:101
EXPOSE 8080