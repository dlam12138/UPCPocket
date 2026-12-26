FROM golang:1.24-alpine AS build

WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download

COPY . .
RUN CGO_ENABLED=0 GOOS=linux go build -trimpath -ldflags="-s -w" -o /out/dining-server ./cmd/server

FROM alpine:3.21 AS runtime

RUN apk add --no-cache ca-certificates wget \
    && addgroup -S -g 10002 dining \
    && adduser -S -u 10002 -G dining -H -s /sbin/nologin dining \
    && mkdir -p /var/lib/upcpocket-dining/catalog-photos /var/lib/upcpocket-dining/review-images \
    && chown -R 10002:10002 /var/lib/upcpocket-dining

COPY --from=build --chown=10002:10002 /out/dining-server /usr/local/bin/dining-server

USER 10002:10002
ENV LISTEN_ADDR=0.0.0.0:8081
ENV DATA_DIR=/var/lib/upcpocket-dining
ENV GOMEMLIMIT=384MiB
EXPOSE 8081

HEALTHCHECK --interval=30s --timeout=3s --start-period=5s --retries=3 \
    CMD wget -qO- http://127.0.0.1:8081/healthz >/dev/null 2>&1 || exit 1

ENTRYPOINT ["/usr/local/bin/dining-server"]
