// Command api, Mesajlaş'ın HTTP + WebSocket sunucusudur.
//
// Ayarlar ortam değişkenlerinden okunur:
//
//	DATABASE_URL  PostgreSQL bağlantısı (varsayılan: yerel geliştirme veritabanı)
//	ADDR          dinlenecek adres (varsayılan: :8080)
package main

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"

	"github.com/jackc/pgx/v5/pgxpool"
	"github.com/keremincii/mobilproje/server/internal/api"
)

func main() {
	// main sadece run'ı çağırır ve hatayı raporlar. Böylece run içindeki
	// defer'lar (veritabanını kapatmak gibi) her durumda çalışır;
	// log.Fatal/os.Exit defer'ları atlardı.
	if err := run(); err != nil {
		slog.Error("sunucu durdu", "err", err)
		os.Exit(1)
	}
}

func run() error {
	// SIGINT (Ctrl+C) veya SIGTERM (docker stop) gelince ctx iptal olur.
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	pool, err := pgxpool.New(ctx, env("DATABASE_URL", "postgres://chat:chat@localhost:5432/chat"))
	if err != nil {
		return fmt.Errorf("veritabanı ayarı: %w", err)
	}
	defer pool.Close()
	if err := pool.Ping(ctx); err != nil {
		return fmt.Errorf("veritabanına bağlanılamadı: %w", err)
	}

	srv := api.New(pool)
	httpSrv := &http.Server{
		Addr:    env("ADDR", ":8080"),
		Handler: srv.Routes(),
		// Varsayılan http.Server'da hiç zaman aşımı yoktur: başlığını çok
		// yavaş gönderen istemciler bağlantıları sonsuza dek meşgul edebilir
		// (Slowloris). WriteTimeout bilerek yok: WebSocket bağlantıları
		// saatlerce açık kalır; gövde boyutları ise MaxBytesReader ile sınırlı.
		ReadHeaderTimeout: 5 * time.Second,
		IdleTimeout:       2 * time.Minute,
	}
	// ══ SUNUM 33: Graceful shutdown ══
	//    docker stop gelince yeni istek alınmaz, süren istekler bitirilir, WebSocket'ler kapatılır.

	// Shutdown, devralınmış (hijack) WebSocket bağlantılarını beklemez;
	// onları biz kapatırız, telefonlar da kendiliğinden yeniden bağlanır.
	httpSrv.RegisterOnShutdown(srv.CloseConnections)

	errc := make(chan error, 1)
	go func() {
		slog.Info("dinleniyor", "addr", httpSrv.Addr)
		errc <- httpSrv.ListenAndServe()
	}()

	select {
	case err := <-errc:
		return err // port kullanımda gibi başlangıç hataları
	case <-ctx.Done():
	}

	// Graceful shutdown: yeni istek alma, süren istekleri en fazla 10 sn bekle.
	slog.Info("kapanıyor")
	shutdownCtx, cancel := context.WithTimeout(context.Background(), 10*time.Second)
	defer cancel()
	if err := httpSrv.Shutdown(shutdownCtx); err != nil {
		return fmt.Errorf("kapanış: %w", err)
	}
	if err := <-errc; !errors.Is(err, http.ErrServerClosed) {
		return err
	}
	return nil
}

// env, ortam değişkenini okur; boşsa varsayılanı döndürür.
func env(key, fallback string) string {
	if v := os.Getenv(key); v != "" {
		return v
	}
	return fallback
}
