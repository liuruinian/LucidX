# Build with scripts/quickstart.py or Build-LxImages.ps1 (verified BuildKit context).
FROM nginx:stable-alpine3.24-slim@sha256:2192246648c6f5e77d39051cc572201eca0eb006a4bad0347eeab4768415b682
RUN --mount=type=bind,from=runtime_patches,target=/patch \
    apk --no-network verify /patch/busybox*.apk /patch/ssl_client*.apk /patch/zlib-*.apk && \
    apk --no-network add --no-cache /patch/busybox*.apk /patch/ssl_client*.apk /patch/zlib-*.apk
ARG REVISION
LABEL org.opencontainers.image.revision="${REVISION}"
COPY nginx.conf /etc/nginx/nginx.conf
COPY dist/ /srv/lucidx/
USER 101:101
EXPOSE 8088
STOPSIGNAL SIGQUIT
ENTRYPOINT ["nginx", "-g", "daemon off;"]
