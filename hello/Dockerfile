FROM docker.io/nginxinc/nginx-unprivileged:1.30.5-alpine

COPY --chown=101:101 index.html /usr/share/nginx/html/hello/index.html

USER 101:101
EXPOSE 8080