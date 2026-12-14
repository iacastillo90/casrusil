# Pila de staging (`docker-compose.staging.yml`)

Referencia técnica de la pila de staging. El paso a paso para el dueño (certificado y
token del SII) está en `coordinacion/STAGING.md`; producción, en `docs/DESPLIEGUE.md`.

```bash
cp docs/despliegue/env.staging.example .env.staging && chmod 600 .env.staging
# reemplaza los __CAMBIAR__
docker compose -f docker-compose.staging.yml --env-file .env.staging config -q
docker compose -f docker-compose.staging.yml --env-file .env.staging up -d --build
```

## Servicios y puertos

Todos los puertos publicados escuchan solo en `127.0.0.1` y se pueden cambiar. Ninguno
usa 8080/8081 ni los puertos por omisión del host (3000, 5432, 6379), así que la pila
convive con una de desarrollo.

| Servicio | Imagen | Host (default) | Para qué |
|---|---|---|---|
| `frontend` | `SII-ERP-AI-FRONT/Dockerfile` | `127.0.0.1:3100` (`STAGING_FRONT_PORT`) | La aplicación; `/api/v1` va al backend por el proxy same-origin |
| `backend` | `SII-ERP-AI-BACK/Dockerfile` | `127.0.0.1:8090` (`STAGING_BACKEND_PORT`) | API directa, `/actuator/health` |
| `postgres` | `pgvector/pgvector:pg16` | `127.0.0.1:55432` (`STAGING_POSTGRES_PORT`) | Base vacía la primera vez; Flyway crea el esquema |
| `minio` | `chainguard/minio:latest` (`MINIO_IMAGE`) | `127.0.0.1:9101` (`STAGING_MINIO_CONSOLE_PORT`) | Documentos (`/documents`); la consola web |
| `redis` | `redis:7-alpine` | no se publica | Caché, blacklist de tokens y rate limit de login |

Diferencias con `docker-compose.prod.yml`:

- Perfil `prod,staging`. No hay `application-staging.properties`: el perfil `staging`
  queda reservado y las diferencias van por variables.
- SII en **certificación** (maullin) por omisión.
- Sin certificado SII por defecto (`SII_CERTIFICATE_PATH` vacío): cada empresa sube su
  `.p12` en `/onboarding`, y `SII_CERTIFICATE_GLOBAL_FALLBACK=false` (D8) impide usar
  el certificado global para otra empresa.
- Cookie sin `Secure` (`SECURITY_COOKIE_SECURE=false`) para entrar por HTTP en 127.0.0.1.
- `GEMINI_API_KEY` opcional: sin clave se usa el marcador `sin-clave-staging`, que no
  es una clave; la pila arranca y el asistente responde con error.
- MinIO con imagen por omisión, correo opcional y la red `backend` sin `internal`
  (Docker no publica puertos de un contenedor que solo está en una red internal).

## Variables

**Obligatorias** (sin ellas `docker compose` no arranca y dice cuál falta):

| Variable | Para qué | Cómo generarla |
|---|---|---|
| `POSTGRES_PASSWORD` | Contraseña de Postgres | `openssl rand -hex 24` |
| `REDIS_PASSWORD` | Contraseña de Redis | `openssl rand -hex 24` |
| `MINIO_SECRET_KEY` | Contraseña de MinIO y del backend hacia MinIO (8+ caracteres) | `openssl rand -hex 24` |
| `JWT_SECRET` | Firma de la sesión | `openssl rand -base64 48` |
| `APP_CRYPTO_KEY` | Cifra los `.p12` y sus contraseñas. Si cambia, hay que volver a subir los certificados | `openssl rand -base64 32` |

**Con default** (se cambian en `.env.staging`):

| Variable | Default | Nota |
|---|---|---|
| `STAGING_FRONT_PORT` / `STAGING_FRONT_BIND` | `3100` / `127.0.0.1` | Si cambia el puerto, ajusta `APP_CORS_ALLOWED_ORIGINS` |
| `STAGING_BACKEND_PORT` | `8090` | |
| `STAGING_POSTGRES_PORT` | `55432` | |
| `STAGING_MINIO_CONSOLE_PORT` | `9101` | |
| `APP_CORS_ALLOWED_ORIGINS` | `http://127.0.0.1:3100,http://localhost:3100` | |
| `POSTGRES_DB` / `POSTGRES_USER` | `siierp_staging` / `siierp` | |
| `MINIO_ACCESS_KEY` / `MINIO_BUCKET` | `siierp-staging` / `sii-erp-documents` | El backend crea el bucket al arrancar |
| `MINIO_IMAGE` | `chainguard/minio:latest` | Para fijarla: `chainguard/minio@sha256:<digest>` (ver la plantilla) |
| `POSTGRES_IMAGE` / `REDIS_IMAGE` | `pgvector/pgvector:pg16` / `redis:7-alpine` | |
| `BACKEND_IMAGE` / `FRONTEND_IMAGE` | `siierp-backend:staging` / `siierp-frontend:staging` | Para usar imágenes ya construidas con `up --no-build` |
| `SPRING_PROFILES_ACTIVE` | `prod,staging` | |
| `SII_AMBIENTE` | `certificacion` | También alimenta el banner del front |
| `SII_URL_*` | endpoints de `maullin.sii.cl` | Los mismos defaults del backend |
| `SII_CERTIFICATE_PATH` / `SII_CERTIFICATE_PASSWORD` | vacíos | Certificado de respaldo compartido; en staging se deja vacío |
| `SII_CERTIFICATE_GLOBAL_FALLBACK` | `false` | D8 (`sii.certificate.global-fallback`): cada empresa usa solo su propio certificado, nunca el global. También es el default del backend |
| `SII_STATUS_*`, `SII_ESTADO_*` | los de prod | |
| `SECURITY_COOKIE_SECURE` | `false` | `true` si staging se publica detrás de HTTPS |
| `GEMINI_API_KEY` / `GEMINI_MODEL_NAME` | `sin-clave-staging` / `gemini-2.5-flash` | Pon tu clave solo en `.env.staging` |
| `OPENAI_API_KEY`, `XAI_API_KEY` | vacías | |
| `MAIL_HOST` / `MAIL_PORT` / `MAIL_USERNAME` / `MAIL_PASSWORD` | `smtp.gmail.com` / `587` / vacías | Sin usuario, los correos no salen |
| `PGVECTOR_DIMENSION` / `LANGCHAIN4J_RAG_ENABLED` | `384` / `true` | |
| `TRACING_SAMPLING_PROBABILITY` / `OTLP_TRACING_ENDPOINT` | `0.0` / `http://localhost:4318/v1/traces` | |

## Salida a internet

El backend necesita HTTPS hacia `maullin.sii.cl` (token y RCV de certificación) y
`mindicador.cl` (UF, dólar, UTM). Postgres, Redis y MinIO no la necesitan.

## Construir las imágenes

`up --build` compila el backend con Gradle y el front con `npm ci` dentro de
`docker build`, así que la máquina necesita salida a Maven Central y a npm. Si no la
tiene (como el entorno de prueba en la nube), se compilan los artefactos fuera y se
arman las imágenes con la etapa final de cada Dockerfile (ver `docs/DESPLIEGUE.md`,
7.3); luego se ponen en `BACKEND_IMAGE` y `FRONTEND_IMAGE` y se usa `up -d --no-build`.

## Comprobaciones rápidas

```bash
C="docker compose -f docker-compose.staging.yml --env-file .env.staging"
$C ps                                                   # 5 servicios healthy
curl -s http://127.0.0.1:8090/actuator/health           # {"status":"UP"}
curl -s -o /dev/null -w '%{http_code}\n' http://127.0.0.1:3100/login   # 200
$C exec postgres psql -U siierp -d siierp_staging \
  -c "select version, success from flyway_schema_history order by installed_rank"
$C logs -f backend
$C down        # apagar (agrega -v para borrar la base, Redis y MinIO)
```
