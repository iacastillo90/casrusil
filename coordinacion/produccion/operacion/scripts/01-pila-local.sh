#!/bin/bash
# A5 — pila local PROPIA para las pruebas de carga (puertos del hilo A5: 8250, 55550, 6550, 6551).
# Uso: 01-pila-local.sh <ruta del bootJar>     (./gradlew bootJar -x test en SII-ERP-AI-BACK)
# - Postgres 16 + pgvector (misma imagen que docker-compose.prod.yml) con pg_stat_statements.
# - Redis 7 con contraseña y MinIO (chainguard/minio, como D5).
# - Backend con perfil prod. Todas las claves se generan al vuelo (openssl rand): nada real.
# - Las URL del SII apuntan a 127.0.0.1:65535 (cerrado) y la salida HTTPS del JVM a un proxy
#   inexistente: el backend no puede llegar al SII ni a Gemini/mindicador desde esta pila.
set -euo pipefail
JAR=$1
PG=$(openssl rand -hex 12); RD=$(openssl rand -hex 12); MN=$(openssl rand -hex 12)
docker run -d --name a5-pg -p 127.0.0.1:55550:5432 -e POSTGRES_DB=a5 -e POSTGRES_USER=a5 -e POSTGRES_PASSWORD=$PG \
  --memory=2g --shm-size=256m pgvector/pgvector:pg16 -c shared_buffers=256MB -c log_min_duration_statement=200 \
  -c shared_preload_libraries=pg_stat_statements -c pg_stat_statements.track=all
docker run -d --name a5-redis -p 127.0.0.1:6550:6379 redis:7-alpine redis-server --requirepass $RD
docker run -d --name a5-minio -p 127.0.0.1:6551:9000 -e MINIO_ROOT_USER=a5minio -e MINIO_ROOT_PASSWORD=$MN chainguard/minio server /data
until docker exec a5-pg pg_isready -U a5 -d a5 >/dev/null 2>&1; do sleep 1; done
echo "PGPASSWORD=$PG" > /tmp/a5-pila.env; chmod 600 /tmp/a5-pila.env
keytool -genkeypair -alias a5 -keyalg RSA -keysize 2048 -dname "CN=Firmante Sintetico A5, SERIALNUMBER=11111111-1, C=CL" \
  -validity 30 -storetype PKCS12 -keystore /tmp/a5-cert.p12 -storepass "$MN" -keypass "$MN" >/dev/null 2>&1
export SPRING_PROFILES_ACTIVE=prod SERVER_PORT=8250 TZ=America/Santiago \
  POSTGRES_HOST=127.0.0.1 POSTGRES_PORT=55550 POSTGRES_DB=a5 POSTGRES_USER=a5 POSTGRES_PASSWORD=$PG \
  REDIS_HOST=127.0.0.1 REDIS_PORT=6550 REDIS_PASSWORD=$RD \
  MINIO_URL=http://127.0.0.1:6551 MINIO_ACCESS_KEY=a5minio MINIO_SECRET_KEY=$MN \
  JWT_SECRET=$(openssl rand -base64 48) APP_CRYPTO_KEY=$(openssl rand -base64 32) \
  SECURITY_COOKIE_SECURE=false APP_CORS_ALLOWED_ORIGINS=http://127.0.0.1:3250 \
  SII_AMBIENTE=certificacion SII_ENVIRONMENT=certificacion \
  SII_URL_AUTH=http://127.0.0.1:65535/DTEWS SII_URL_UPLOAD=http://127.0.0.1:65535/up SII_URL_RCV=http://127.0.0.1:65535/rcv \
  SII_URL_QUERY_EST_UP=http://127.0.0.1:65535/qeu SII_URL_QUERY_EST_DTE=http://127.0.0.1:65535/qed \
  SII_CERTIFICATE_PATH=/tmp/a5-cert.p12 SII_CERTIFICATE_PASSWORD=$MN \
  SII_STATUS_POLL_ENABLED=true SII_STATUS_POLL_INTERVAL_MS=1800000 SII_STATUS_POLL_INITIAL_DELAY_MS=600000 SII_STATUS_MAX_ATTEMPTS=5 \
  SII_ESTADO_ACEPTADOS=EPR,DOK SII_ESTADO_RECHAZADOS=RCT,RFT SII_ESTADO_ENVIO_PROCESADO=EPR \
  MAIL_USERNAME=a5@example.invalid MAIL_PASSWORD=x MAIL_HOST=127.0.0.1 MAIL_PORT=65534 \
  GEMINI_API_KEY=sintetica-no-valida GEMINI_MODEL_NAME=gemini-2.5-flash OPENAI_API_KEY= XAI_API_KEY= \
  PGVECTOR_DIMENSION=384 LANGCHAIN4J_RAG_ENABLED=false \
  TRACING_SAMPLING_PROBABILITY=0.0 OTLP_TRACING_ENDPOINT=http://127.0.0.1:65533/v1/traces CHAOS_MONKEY_ENABLED=false
export JAVA_TOOL_OPTIONS="-Dhttps.proxyHost=127.0.0.1 -Dhttps.proxyPort=9 -Dhttp.proxyHost=127.0.0.1 -Dhttp.proxyPort=9 -Dhttp.nonProxyHosts=localhost|127.0.0.1"
nohup java -Xmx1g -XX:+UseG1GC --enable-preview -jar "$JAR" > /tmp/a5-backend.log 2>&1 &
echo "backend pid $!  log /tmp/a5-backend.log"
until curl -sf 127.0.0.1:8250/actuator/health >/dev/null; do sleep 2; done; echo "backend UP"
