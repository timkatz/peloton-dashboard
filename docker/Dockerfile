# Build the phone page, then keep only it and the server.
FROM oven/bun:1 AS web
WORKDIR /app/web
COPY web/package.json web/bun.lock ./
RUN bun install --frozen-lockfile
COPY web ./
COPY shared ../shared
RUN bun run companion

FROM oven/bun:1-slim
WORKDIR /app
COPY server server
COPY shared shared
COPY --from=web /app/dist-companion dist-companion
ENV DATA_DIR=/data BACKUP_DIR=/backups WEB_DIR=/app/dist-companion PORT=8787 TABLET_PORT=8788
EXPOSE 8787 8788
CMD ["bun", "server/index.ts"]
