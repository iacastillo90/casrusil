#!/bin/bash
# Levanta el backend para los evals de IA (agente B5: puerto 8134).
# Uso: GEMINI_API_KEY=... ./start-back.sh <jar>
# Puertos por variable (por omisión los del agente B5): BACK_PORT=8134 FRONT_PORT=3134 POSTGRES_PORT=55434 REDIS_PORT=6434
# La clave se toma SOLO del entorno del proceso; nunca se escribe en archivos ni logs.
# Sin GEMINI_API_KEY arranca igual (con una clave inválida) para probar el arranque,
# las herramientas por API y el comportamiento ante fallo del proveedor.
set -euo pipefail
JAR="$1"
export POSTGRES_HOST=${POSTGRES_HOST:-localhost} POSTGRES_PORT=${POSTGRES_PORT:-55434}
export POSTGRES_DB=${POSTGRES_DB:-siierp_b5} POSTGRES_USER=${POSTGRES_USER:-postgres} POSTGRES_PASSWORD=${POSTGRES_PASSWORD:-postgres}
export SPRING_DATA_REDIS_HOST=localhost SPRING_DATA_REDIS_PORT=${REDIS_PORT:-6434} REDIS_HOST=localhost REDIS_PORT=${REDIS_PORT:-6434}
export APP_CRYPTO_KEY=${APP_CRYPTO_KEY:-MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=}
export PGVECTOR_DIMENSION=384 OTLP_TRACING_ENDPOINT=http://localhost:4317 TRACING_SAMPLING_PROBABILITY=0.0
export CHAOS_MONKEY_ENABLED=false MAIL_USERNAME=x MAIL_PASSWORD=x SII_CERTIFICATE_PASSWORD=dummy_password_dev
export GEMINI_MODEL_NAME=${GEMINI_MODEL_NAME:-gemini-1.5-flash}
if [ -z "${GEMINI_API_KEY:-}" ]; then
  echo "AVISO: sin GEMINI_API_KEY; el chat responderá con el mensaje de error seguro (evals ❔)." >&2
  export GEMINI_API_KEY=invalid-eval-key
fi
export OPENAI_API_KEY=${OPENAI_API_KEY:-invalid} XAI_API_KEY=${XAI_API_KEY:-invalid}
exec java --enable-preview -jar "$JAR" --spring.profiles.active=dev --server.port=${BACK_PORT:-8134} \
  --app.cors.allowed-origins=http://localhost:${FRONT_PORT:-3134} --app.frontend.url=http://localhost:${FRONT_PORT:-3134} \
  --spring.data.redis.host=localhost --spring.data.redis.port=${REDIS_PORT:-6434} \
  --spring.redis.host=localhost --spring.redis.port=${REDIS_PORT:-6434} \
  --logging.level.com.casrusil=INFO --spring.jpa.show-sql=false
