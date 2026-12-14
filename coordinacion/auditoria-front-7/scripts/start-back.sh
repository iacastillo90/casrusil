#!/bin/bash
# Uso: start-back.sh <jar>
# Las claves (contraseña de Postgres, MinIO, APP_CRYPTO_KEY, JWT_SECRET) se generan al
# armar la pila con `openssl rand` y se leen de un archivo FUERA del repo ($H5_ENV).
# Este script no trae ninguna clave real; las de IA son inválidas a propósito.
. "${H5_ENV:-/home/claude/h5stack/env.sh}"
export POSTGRES_HOST=localhost POSTGRES_PORT=55490 POSTGRES_DB=siierp_audit7 POSTGRES_USER=postgres POSTGRES_PASSWORD="$PGPASS_H5"
export SPRING_DATA_REDIS_HOST=localhost SPRING_DATA_REDIS_PORT=6490 REDIS_HOST=localhost REDIS_PORT=6490
export MINIO_URL=http://localhost:9190 MINIO_ACCESS_KEY=h5audit MINIO_SECRET_KEY="$MINIO_KEY_H5"
export PGVECTOR_DIMENSION=384 OTLP_TRACING_ENDPOINT=http://localhost:4317 TRACING_SAMPLING_PROBABILITY=0.0 CHAOS_MONKEY_ENABLED=false MAIL_USERNAME=x MAIL_PASSWORD=x SII_CERTIFICATE_PASSWORD=dummy_password_dev
export GEMINI_MODEL_NAME=gemini-1.5-flash GEMINI_API_KEY=invalid-audit-key OPENAI_API_KEY=invalid XAI_API_KEY=invalid
export SII_CERTIFICATE_GLOBAL_FALLBACK=false
exec java --enable-preview -jar "$1" --spring.profiles.active=dev --server.port=8190 \
  --app.cors.allowed-origins=http://localhost:3190 --app.frontend.url=http://localhost:3190 \
  --spring.data.redis.host=localhost --spring.data.redis.port=6490 \
  --logging.level.org.springframework.web=INFO --logging.level.org.springframework.security=INFO --logging.level.com.casrusil=INFO --spring.jpa.show-sql=false
