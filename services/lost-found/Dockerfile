FROM golang:1.24-alpine AS build

WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download

COPY . .
RUN CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o /out/lost-found-server ./cmd/server

FROM alpine:3.21 AS runtime

RUN apk add --no-cache ca-certificates wget \
    && addgroup -S -g 10001 lostfound \
    && adduser -S -u 10001 -G lostfound -H -s /sbin/nologin lostfound \
    && mkdir -p /var/lib/lostfound/images \
    && chown -R 10001:10001 /var/lib/lostfound

COPY --from=build --chown=10001:10001 /out/lost-found-server /usr/local/bin/lost-found-server

USER 10001:10001
ENV LISTEN_ADDR=0.0.0.0:8080
ENV DATA_DIR=/var/lib/lostfound
ENV GOMEMLIMIT=512MiB
EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8080/healthz >/dev/null 2>&1 || exit 1

ENTRYPOINT ["/usr/local/bin/lost-found-server"]
