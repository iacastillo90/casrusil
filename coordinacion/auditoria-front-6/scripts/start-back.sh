#!/bin/bash
# Uso: start-back.sh <jar>
export POSTGRES_HOST=localhost POSTGRES_PORT=55450 POSTGRES_DB=siierp_audit6 POSTGRES_USER=postgres POSTGRES_PASSWORD=postgres
export SPRING_DATA_REDIS_HOST=localhost SPRING_DATA_REDIS_PORT=6450 REDIS_HOST=localhost REDIS_PORT=6450
export APP_CRYPTO_KEY=${APP_CRYPTO_KEY:-MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=}
export PGVECTOR_DIMENSION=384 OTLP_TRACING_ENDPOINT=http://localhost:4317 TRACING_SAMPLING_PROBABILITY=0.0 CHAOS_MONKEY_ENABLED=false MAIL_USERNAME=x MAIL_PASSWORD=x SII_CERTIFICATE_PASSWORD=dummy_password_dev
export GEMINI_MODEL_NAME=gemini-1.5-flash GEMINI_API_KEY=invalid-audit-key OPENAI_API_KEY=invalid XAI_API_KEY=invalid
cd /home/user/a6
exec java --enable-preview -jar "$1" --spring.profiles.active=dev --server.port=8150 \
  --app.cors.allowed-origins=http://localhost:3150 --app.frontend.url=http://localhost:3150 \
  --spring.data.redis.host=localhost --spring.data.redis.port=6450 \
  --logging.level.org.springframework.web=INFO --logging.level.org.springframework.security=INFO --logging.level.com.casrusil=INFO --spring.jpa.show-sql=false
