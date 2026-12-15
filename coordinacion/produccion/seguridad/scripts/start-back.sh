#!/bin/bash
# A1 (v8): levanta el backend contra la pila PROPIA del hilo (bloque de puertos 82xx/65xx/555xx).
# Uso: start-back.sh <jar>
# Las claves se generan con `openssl rand` al armar la pila y viven FUERA del repo ($A1_ENV).
# Las claves de IA son inválidas a propósito; GEMINI_API_KEY es un centinela para detectar fugas en logs.
. "${A1_ENV:-/home/claude/a1stack/env.sh}"
export POSTGRES_HOST=localhost POSTGRES_PORT=55510 POSTGRES_DB=siierp_a1 POSTGRES_USER=postgres POSTGRES_PASSWORD="$PGPASS_A1"
export REDIS_HOST=localhost REDIS_PORT=6510
# Postgres 16 con pgvector (paquete postgresql-16-pgvector). S3 local (moto) en 6511: MinIO no se pudo descargar en el contenedor.
export MINIO_URL=http://localhost:6511 MINIO_ACCESS_KEY=a1audit MINIO_SECRET_KEY=a1audit-secret
export PGVECTOR_DIMENSION=384 OTLP_TRACING_ENDPOINT=http://localhost:4317 TRACING_SAMPLING_PROBABILITY=0.0 CHAOS_MONKEY_ENABLED=false
# Perfil e2e: el correo no sale, queda en el log (LogOnlyMailSender).
export MAIL_USERNAME=x MAIL_PASSWORD=x SII_CERTIFICATE_PASSWORD=dummy_password_dev
export GEMINI_MODEL_NAME=gemini-1.5-flash GEMINI_API_KEY=invalid-centinela-gemini-a1 OPENAI_API_KEY=invalid XAI_API_KEY=invalid
export SII_CERTIFICATE_GLOBAL_FALLBACK=false SII_STATUS_JOB_ENABLED=false SII_STATUS_POLL_ENABLED=false
export JWT_SECRET="$JWT_A1" APP_CRYPTO_KEY="$CRYPTO_A1"
# Sin salida a terceros: todo HTTP(S) saliente de la JVM va a un proxy local muerto (6519),
# así ninguna prueba toca Gemini, OpenAI, Fintoc ni el SII (maullin/palena).
exec java --enable-preview -Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=6519 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=6519 \
  "-Dhttp.nonProxyHosts=localhost|127.0.0.1" -jar "$1" --spring.profiles.active=${A1_PROFILES:-dev,e2e} --server.port=8210 \
  --app.cors.allowed-origins=http://localhost:3210 --app.frontend.url=http://localhost:3210 \
  --spring.data.redis.host=localhost --spring.data.redis.port=6510 \
  --logging.level.com.casrusil=INFO --logging.level.org.springframework.web=INFO --logging.level.org.springframework.security=INFO --spring.jpa.show-sql=false
