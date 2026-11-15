FROM docker.io/nginx/nginx-unprivileged:1.30.6-alpine-slim

# Artifact compilé et vérifié par build_storefront, servi au même chemin public.
COPY --chown=101:101 dist/ /usr/share/nginx/html/hello/

USER 101:101
EXPOSE 8080
