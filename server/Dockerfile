# 1) Derleme aşaması: Go ile tek bir statik binary üret.
FROM golang:1.27-alpine AS build
WORKDIR /src
COPY go.mod go.sum ./
RUN go mod download
COPY . .
RUN CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/api ./cmd/api \
 && CGO_ENABLED=0 go build -trimpath -ldflags="-s -w" -o /out/bot ./cmd/bot

# 2) Çalıştırma aşaması: içinde sadece binary'ler olan küçük bir imaj
#    (Go derleyicisi ve kaynak kod sunucuya gitmez).
FROM alpine:3.22
# /data: botun kimlik dosyası için; boş volume bu sahipliği devralır.
RUN adduser -D -H app && mkdir /data && chown app /data
USER app
COPY --from=build /out/ /usr/local/bin/
EXPOSE 8080
CMD ["api"]
