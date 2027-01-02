# syntax=docker/dockerfile:1

FROM golang:1.27-alpine AS builder
WORKDIR /src

ENV CGO_ENABLED=0
COPY go.mod go.sum ./
RUN go mod download

COPY . .
RUN go build -trimpath -ldflags="-s -w" -o /out/raaga-jam-server .

FROM alpine:3.21
RUN apk add --no-cache ca-certificates wget \
    && adduser -D -u 10001 raaga

USER raaga
WORKDIR /app
COPY --from=builder /out/raaga-jam-server /app/raaga-jam-server

ENV PORT=8000 \
    JAM_TRUST_PROXY=true \
    JAM_MAX_PARTIES=500 \
    JAM_CREATE_RATE_PER_MINUTE=5

EXPOSE 8000

HEALTHCHECK --interval=30s --timeout=5s --start-period=5s --retries=3 \
    CMD wget -qO- "http://127.0.0.1:${PORT}/healthz" >/dev/null || exit 1

ENTRYPOINT ["/app/raaga-jam-server"]
