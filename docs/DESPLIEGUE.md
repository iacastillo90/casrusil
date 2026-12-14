# Despliegue en producción — variables de entorno

Inventario de **todo** lo que necesita el sistema para arrancar y operar, extraído
de `SII-ERP-AI-BACK/src/main/resources/application*.properties`, `next.config.mjs`
y `.env.example`.

Convención de esta tabla:

- **Obligatoria**: si falta, el arranque falla (fail-fast) o la funcionalidad queda inoperante.
- **Default**: existe un valor por defecto en el código; el sistema arranca igual.

> Regla de oro: en `application-prod.properties` las variables del SII y
> `APP_CRYPTO_KEY` están declaradas **sin** valor por defecto. Si no se definen, el
> backend no arranca. Es intencional: evita emitir contra el SII con configuración
> de certificación o cifrar certificados con una clave de desarrollo.

---

## 1. Backend — base de datos y caché

| Variable | Obligatoria | Para qué | Ejemplo | Si falta |
|---|---|---|---|---|
| `POSTGRES_HOST` | **Sí** | Host de PostgreSQL | `db.internal` | **No arranca** (prod sin default) |
| `POSTGRES_PORT` | Sí | Puerto de PostgreSQL | `5432` | Default `5432` en prod |
| `POSTGRES_DB` | Sí | Nombre de la base | `sii_erp` | Default `sii_erp_ai` en prod |
| `POSTGRES_USER` | **Sí** | Usuario | `sii_app` | **No arranca** (prod sin default) |
| `POSTGRES_PASSWORD` | **Sí** | Contraseña | `__CAMBIAR__` | **No arranca** (prod sin default) |
| `REDIS_HOST` | Sí (prod) | Host de Redis → `spring.data.redis.host` | `redis` | Default `localhost` (antes `sii-redis`, B25) |
| `REDIS_PORT` | No | Puerto de Redis → `spring.data.redis.port` | `6379` | Default `6379` |
| `REDIS_PASSWORD` | Según infraestructura | Contraseña de Redis → `spring.data.redis.password` | `__CAMBIAR__` | Redis sin auth o conexión rechazada |
| `REDIS_TIMEOUT` / `REDIS_CONNECT_TIMEOUT` | No | Timeouts de Redis | `2s` | Default `2s` |
| `INDICATORS_REFRESH_MINUTES` | No | Minutos que se reutiliza el último valor de UF/USD/UTM antes de volver a consultar mindicador.cl | `60` | Default 60 |

> **Redis (B25).** La conexión usa las propiedades estándar de Spring Boot 3
> `spring.data.redis.*`; cualquier `SPRING_DATA_REDIS_*` del entorno también vale. Las
> antiguas `spring.redis.*` se aceptan solo por compatibilidad. Si Redis cae, la caché
> se salta sin errores (B21); login y logout siguen `SECURITY_REDIS_FAIL_CLOSED`.
>
> **Indicadores (B24).** UF, dólar y UTM se guardan en `economic_indicator_values` con
> la fecha que informa mindicador.cl. Si la fuente no responde, el endpoint entrega el
> último valor guardado con su fecha (`status: ULTIMO_CONOCIDO`) o `null`
> (`status: NO_DISPONIBLE`). Nunca valores fijos. El backend necesita salida HTTPS a
> `mindicador.cl`.

## 2. Backend — seguridad y sesión

| Variable | Obligatoria | Para qué | Ejemplo | Si falta |
|---|---|---|---|---|
| `JWT_SECRET` | **Sí** | Firma de los JWT de sesión | `openssl rand -base64 48` | **No arranca** |
| `JWT_EXPIRATION` | No | Vida del token (ms) | `86400000` | Default 86400000 (24 h) |
| `SECURITY_COOKIE_SECURE` | No | Cookie sólo por HTTPS | `true` (prod) | Default `false` en base, `true` en prod |
| `SECURITY_COOKIE_SAME_SITE` | No | Política SameSite | `Strict` | Default `Strict` |
| `SECURITY_LOGIN_MAX_ATTEMPTS` | No | Intentos de login antes de bloquear | `5` | Default 5 |
| `SECURITY_LOGIN_WINDOW_MINUTES` | No | Ventana del rate limit | `15` | Default 15 |
| `SECURITY_REDIS_FAIL_CLOSED` | No | Sin Redis, logout y login responden 503 en vez de seguir sin blacklist ni rate limit (B04/B05) | `true` | `true` en prod, `false` en dev |
| `APP_FEATURES_ENERGY_ADMIN_ENABLED` | No | Endpoints de energía sin `company_id` (reportes, dashboard, mantención, precios, catálogo) | `false` | Apagados (404) en todos los perfiles hasta la ronda P6 |
| `APP_FEATURES_LEGACY_USER_ADMIN_ENABLED` | No | Módulo `/users`, `/roles`, `/organizations` (esquema `public`, sin `company_id`) | `false` | Apagados (404) en todos los perfiles; el login no depende de él |
| `APP_CRYPTO_KEY` | **Sí** | Clave AES-GCM para cifrar certificados `.p12` y sus contraseñas | `openssl rand -base64 32` | **No arranca** (`SecretCipher` falla si el perfil es `prod` y la clave es la de desarrollo) |

### Generar `APP_CRYPTO_KEY`

```bash
openssl rand -base64 32
```

- Guárdala en el gestor de secretos; **nunca** en el repositorio ni en logs.
- **Rotarla obliga a recargar los certificados**: los `.p12` y sus contraseñas están
  cifrados con la clave anterior. Si cambias la clave sin volver a subir los
  certificados, `CompanyCertificateService` no podrá descifrarlos y la emisión
  fallará hasta que cada empresa cargue de nuevo su certificado por onboarding.

## 3. Backend — SII

| Variable | Obligatoria | Para qué | Ejemplo | Si falta |
|---|---|---|---|---|
| `SII_AMBIENTE` | **Sí** (prod) | Declara el ambiente (`certificacion`/`produccion`) | `produccion` | **No arranca** en prod |
| `SII_URL_AUTH` | **Sí** (prod) | Semilla de autenticación (CrSeed) | `https://palena.sii.cl/DTEWS` | **No arranca** en prod |
| `SII_URL_UPLOAD` | **Sí** (prod) | Subida de envíos DTE | `https://palena.sii.cl/cgi_dte/UPL/DTEUpload` | **No arranca** en prod |
| `SII_URL_RCV` | **Sí** (prod) | Consulta RCV | `https://www4.sii.cl/consulfaliinternetws/reporte/` | **No arranca** en prod |
| `SII_URL_QUERY_EST_UP` | **Sí** (prod) | Estado de envío por TrackID | `https://palena.sii.cl/DTEWS/QueryEstUp.jws` | **No arranca** en prod |
| `SII_URL_QUERY_EST_DTE` | **Sí** (prod) | Estado de un DTE | `https://palena.sii.cl/DTEWS/QueryEstDte.jws` | **No arranca** en prod |
| `SII_CERTIFICATE_PATH` | **Sí** | Certificado por defecto (fallback si la empresa no cargó uno) | `/etc/sii/certificado.p12` | **No arranca** en prod |
| `SII_CERTIFICATE_PASSWORD` | **Sí** | Contraseña de ese certificado | `__CAMBIAR__` | **No arranca** |
| `SII_CAF_UMBRAL_AGOTAMIENTO` | No | Folios restantes para marcar `POR_AGOTARSE` | `10` | Default 10 |
| `SII_STATUS_POLL_ENABLED` | No | Activa el job de estados | `true` | Default `true` |
| `SII_STATUS_POLL_INTERVAL_MS` | No | Intervalo del job | `1800000` (30 min) | Default 30 min |
| `SII_STATUS_POLL_INITIAL_DELAY_MS` | No | Espera inicial del job | `60000` | Default 1 min |
| `SII_STATUS_MAX_ATTEMPTS` | No | Reintentos por factura | `5` | Default 5 |
| `SII_ESTADO_ACEPTADOS` | **Sí** (prod) | Códigos SII que significan aceptado | `EPR,DOK` | **No arranca** en prod |
| `SII_ESTADO_ACEPTADOS_REPAROS` | No | Códigos de aceptado con reparos | vacío | Default vacío |
| `SII_ESTADO_RECHAZADOS` | **Sí** (prod) | Códigos que significan rechazo | `RCT,RFT,RSC,RCI,RCH,RFR,RTC,RCO,FAU` | **No arranca** en prod |
| `SII_ESTADO_ENVIO_PROCESADO` | **Sí** (prod) | Código de envío procesado | `EPR` | **No arranca** en prod |

> En certificación (maullin) el backend trae los defaults apuntando a
> `https://maullin.sii.cl/...`. En producción **hay que declarar explícitamente**
> los endpoints de palena/www4.

## 4. Backend — integraciones

| Variable | Obligatoria | Para qué | Ejemplo | Si falta |
|---|---|---|---|---|
| `MINIO_URL` | No | Endpoint S3/MinIO | `https://s3.internal` | Default `http://localhost:9000` |
| `MINIO_ACCESS_KEY` | **Sí** (prod) | Usuario S3 | `sii-app` | **No arranca** en prod; el compose de MinIO también exige el valor |
| `MINIO_SECRET_KEY` | **Sí** (prod) | Secreto S3 | `__CAMBIAR__` | **No arranca** en prod; el compose de MinIO también exige el valor |
| `MINIO_BUCKET` | No | Bucket de documentos | `sii-erp-documents` | Default `sii-erp-documents` |
| `MAIL_HOST` | No | SMTP | `smtp.gmail.com` | Default `smtp.gmail.com` |
| `MAIL_PORT` | No | Puerto SMTP | `587` | Default `587` |
| `MAIL_USERNAME` | **Sí** para enviar correo | Usuario SMTP | `notificaciones@empresa.cl` | Arranca, pero el despacho por email falla |
| `MAIL_PASSWORD` | **Sí** para enviar correo | Contraseña SMTP | `__CAMBIAR__` | Ídem |
| `OTLP_TRACING_ENDPOINT` | Sí (el compose pone uno local; sin colector las trazas se descartan) | Endpoint OTLP de trazas | `https://otlp.internal/v1/traces` | **No arranca** |
| `TRACING_SAMPLING_PROBABILITY` | Sí (el compose usa `0.0`) | Muestreo de trazas (0–1) | `0.1` | **No arranca** |
| `OPENAI_API_KEY` | No | Asistente IA | `sk-...` | Arranca vacía (verificado con el compose de la sección 7) |
| `GEMINI_API_KEY` | **Sí** | Modelo Gemini | `__CAMBIAR__` | **No arranca** |
| `GEMINI_MODEL_NAME` | **Sí** | Nombre del modelo | `models/gemini-2.5-flash` | **No arranca** |
| `XAI_API_KEY` | No | Integración xAI | `__CAMBIAR__` | Arranca vacía (verificado con el compose de la sección 7) |
| `PGVECTOR_DIMENSION` | **Sí** | Dimensión de embeddings | `1536` | **No arranca** |
| `CHAOS_MONKEY_ENABLED` | **Sí** | Flag de caos | `false` | **No arranca** |
| `RESILIENCE4J_*` | No | Umbrales de circuit breaker | ver properties | Defaults del código |

## 4.1 Migraciones de base de datos (Flyway)

El backend ejecuta Flyway al arrancar (`spring.flyway.enabled=true`). Las migraciones viven en `SII-ERP-AI-BACK/src/main/resources/db/migration`:

- `V1__esquema_base.sql`: DDL del esquema (sin datos).
- `V1.1__compatibilidad_bases_previas.sql`: tablas que faltaban en bases creadas antes de Flyway.
- `V2__datos_maestros.sql`: plan de cuentas detallado, parámetros tributarios y datos maestros.
- `V3__unificar_plan_cuentas.sql`: reasigna movimientos de cuentas canónicas al plan detallado.
- `V4__pay_periods_varchar.sql`: convierte `pay_periods.period` de `bytea` a `varchar(7)`.
- `V5` a `V14`: ver los comentarios de cada archivo.
- `V15__indicadores_economicos_guardados.sql`: tabla `economic_indicator_values` (B24).
- `V16__empleado_vinculo_usuario.sql`: un usuario se vincula a lo más a un empleado por empresa (B15). Falla si una base ya tiene dos fichas con el mismo `user_id` en la misma empresa: deja una antes de reintentar.

El único plan de cuentas válido es el **detallado de 6 dígitos** (por ejemplo
`110101` Caja, `4201` Otros Ingresos, `5204` Servicios Básicos). V3 reasigna los
movimientos de los códigos canónicos con puntos (`1.1.01.001` → `110101`, etc.)
y elimina la cuenta canónica sólo si queda sin movimientos. Los defaults
`app.accounts.*` apuntan a los códigos detallados; el fallback al plan canónico
se conserva temporalmente para bases que aún no hayan migrado.

`spring.sql.init.mode=never` y `ddl-auto=validate` en main/dev/prod. En test se mantiene `ddl-auto=create-drop` y `spring.flyway.enabled=false` para que Hibernate cree el esquema efímero de Testcontainers.

### Base nueva

1. Crear una base PostgreSQL 15 vacía.
2. Configurar `POSTGRES_*` y arrancar el backend.
3. Flyway aplica todas las migraciones (V1 a la última); verificar:

```sql
select version, description, success from public.flyway_schema_history order by installed_rank;
```

### Base existente (creada antes de Flyway)

1. Hacer backup (`pg_dump`) y clonar la base.
2. Arrancar el backend con `spring.flyway.baseline-on-migrate=true` y `baseline-version=1` (ya son los defaults).
3. Flyway crea `flyway_schema_history` con baseline 1 y aplica desde V1.1 en adelante; no recrea tablas existentes.
4. Verificar que la historia tenga baseline + migraciones y que `pay_periods.period` sea `varchar(7)`.

Si una base existente ya tenía datos maestros, V2 es idempotente (`ON CONFLICT DO NOTHING/UPDATE`). No ejecutar `flyway clean` en producción.

## 5. Frontend

| Variable | Obligatoria | Para qué | Ejemplo | Si falta |
|---|---|---|---|---|
| `BACKEND_INTERNAL_URL` | **Sí** (sólo servidor) | Destino del proxy same-origin `/api/v1` | `http://backend:8080` | Default `http://localhost:8092` (no sirve en prod) |
| `NEXT_PUBLIC_API_URL` | No | Base de las llamadas del navegador | `/api/v1` | Default `/api/v1` (recomendado: dejar relativa para la cookie httpOnly) |
| `NEXT_PUBLIC_SII_ENV` | No | Ambiente mostrado por `EnvironmentBanner` | `produccion` | Default `certificacion` (el banner se muestra) |

> `NEXT_PUBLIC_SII_ENV` es la fuente de respaldo del banner. El backend todavía **no
> expone** `ambiente` en `GET /api/v1/sii/status`; cuando lo haga, el banner usará ese
> valor y esta variable pasará a ser opcional.

## 6. Checklist de despliegue

1. Definir todas las variables marcadas **Sí** en el gestor de secretos.
2. Generar `APP_CRYPTO_KEY` y guardarla (ver advertencia de rotación).
3. Verificar que `SII_AMBIENTE=produccion` y los endpoints apunten a palena/www4.
4. `NEXT_PUBLIC_SII_ENV=produccion` para que el banner de certificación no aparezca.
5. `BACKEND_INTERNAL_URL` apuntando al servicio interno del backend.
6. Confirmar `SECURITY_COOKIE_SECURE=true` y HTTPS en el front.
7. Tras el despliegue, validar `GET /actuator/health` (público) y que
   `GET /actuator/metrics` responda **200 sólo a ADMIN**.
8. Los `docker-compose*.yml` ya no traen contraseñas por defecto: `DB_PASSWORD`,
   `JWT_SECRET`, `MINIO_ACCESS_KEY` y `MINIO_SECRET_KEY` deben venir del entorno o
   `docker compose` se niega a arrancar.
9. El login y el registro **no devuelven el JWT en el body**: viaja solo en la cookie
   `access_token` (HttpOnly). Clientes de API que necesiten Bearer deben leerlo del
   `Set-Cookie`.
10. Redis es obligatorio en producción: si cae, login, registro y logout responden 503
    hasta que vuelva (fail-closed). El resto de la aplicación sigue funcionando sin caché (B21).
11. Para levantar la pila completa con Docker, ver la sección 7.
12. Para una pila de **staging** (SII en certificación, puertos en 127.0.0.1), ver
    `docs/despliegue/STAGING.md` y `coordinacion/STAGING.md`.

---

## 7. Primer despliegue con `docker-compose.prod.yml` (B4)

Pila: **Postgres 16 con pgvector, Redis 7, MinIO, backend y front**. Solo el front
publica un puerto (en `127.0.0.1` por defecto); el navegador llega al backend por el
proxy same-origin del front. Delante va un terminador TLS que publica el 443.

Verificado el 2026-12-07 en un servidor de prueba: los cinco servicios quedan
`healthy`, el front sirve `/login` en el puerto 3133, registro y login funcionan por
`/api/v1`, Flyway aplica V1 a V16 sobre una base vacía, Redis recibe los contadores de
login con contraseña, `/integration/indicators/today` responde 200 sin salida a
mindicador.cl (`NO_DISPONIBLE`, y `ULTIMO_CONOCIDO` con un valor guardado) y el alta
de empleados responde 201. Para esa prueba las imágenes del backend y del front se
armaron desde los artefactos compilados con la misma etapa final de los Dockerfile (ver 7.3).

### 7.1 Checklist

**Antes (una vez)**

1. [ ] Servidor con Docker Engine y el plugin `docker compose` v2, 4 GB de RAM como mínimo.
2. [ ] DNS del dominio apuntando al servidor y certificado TLS (Let's Encrypt u otro).
3. [ ] Terminador TLS (nginx, Caddy o balanceador) hacia `127.0.0.1:${FRONTEND_PORT}`. Debe
       **reemplazar** `X-Forwarded-For` con la IP real del cliente (nginx:
       `proxy_set_header X-Forwarded-For $remote_addr;`). El rate limit de login usa la
       primera IP de ese header: sin él, todos los usuarios comparten el contador del
       contenedor del front y 5 intentos fallidos de cualquiera bloquean a todos; si el
       proxy solo agrega, un atacante puede falsear su IP.
4. [ ] Elegir la imagen de MinIO (7.2) y ponerla en `MINIO_IMAGE`.
5. [ ] `cp docs/despliegue/env.prod.example .env.prod`, `chmod 600 .env.prod` y
       reemplazar cada `__CAMBIAR__`. Secretos generados en el servidor, nunca en el repo.
6. [ ] Copiar el certificado `.p12` al servidor (`SII_CERTIFICATE_FILE`, permisos 600).
7. [ ] `SII_AMBIENTE=certificacion` para la primera puesta en marcha; pasar a
       `produccion` (y URLs de palena/www4) solo después de validar la emisión.
8. [ ] Si el backend no se llama `backend` en la red, compilar el front con `--build-arg BACKEND_INTERNAL_URL=...` (7.3).

**Arranque**

9. [ ] `docker compose -f docker-compose.prod.yml --env-file .env.prod config -q`
       (si falta una variable obligatoria lo dice aquí).
10. [ ] `docker compose -f docker-compose.prod.yml --env-file .env.prod up -d --build`
11. [ ] `docker compose -f docker-compose.prod.yml ps`: los cinco servicios `healthy`
        (el backend tarda hasta ~90 s la primera vez por Flyway).
12. [ ] Flyway: `docker compose -f docker-compose.prod.yml exec postgres psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -c "select version, success from flyway_schema_history order by installed_rank"`: todas con `success = t`.

**Verificación**

13. [ ] `https://<dominio>/login` carga y el banner muestra el ambiente correcto.
14. [ ] Registrar la empresa y el ADMIN por el formulario; iniciar sesión; la cookie
        `access_token` llega con `Secure` y `HttpOnly`.
15. [ ] Encabezado: UF/USD/UTM con valores del día. Si dice "no disponible", revisar la
        salida HTTPS del backend a `mindicador.cl`.
16. [ ] Subir un documento (prueba MinIO): el bucket `MINIO_BUCKET` se crea solo.
17. [ ] `GET /actuator/health` responde `UP`; `GET /actuator/metrics` solo a ADMIN.
18. [ ] Cerrar sesión y volver a entrar (prueba Redis: blacklist del token).

**Después**

19. [ ] Respaldo diario de Postgres (`pg_dump`) y del volumen de MinIO, fuera del servidor;
        probar una restauración.
20. [ ] Rotación: `JWT_SECRET` cierra todas las sesiones; `APP_CRYPTO_KEY` obliga a recargar
        los certificados (sección 2).
21. [ ] Actualizar: `git pull`, `up -d --build`; Flyway migra al arrancar. Nunca `flyway clean`.

### 7.2 Imagen de MinIO

MinIO dejó de publicar imágenes y binarios de la edición comunitaria en octubre de
2025; `minio/minio` ya no se puede descargar de Docker Hub. Por eso el compose no fija
una imagen y exige `MINIO_IMAGE`. Opciones (decisión del dueño):

- Una imagen mantenida de MinIO (por ejemplo la de Chainguard o una suscripción con
  soporte), o una propia compilada desde el código fuente.
- Otro almacenamiento compatible con S3 (SeaweedFS, Garage, RustFS) o un S3 gestionado:
  el backend solo usa la API S3 (`MINIO_URL`, credenciales y bucket). Con un servicio
  gestionado se quita el servicio `minio` del compose y se apunta `MINIO_URL` afuera.

El compose espera una imagen cuyo `ENTRYPOINT` sea el binario `minio` y que traiga
`mc` (para el healthcheck); otra imagen puede requerir ajustar `command`, el volumen
y el healthcheck.

### 7.3 Imágenes del backend y del front

- **Front**: el `Dockerfile` declara `ARG BACKEND_INTERNAL_URL=http://backend:8080` antes
  de `npm run build`, porque Next.js fija las rewrites de `/api/v1` **al compilar**
  (`routes-manifest.json`); pasar la variable solo en tiempo de ejecución no sirve. Si
  el backend tiene otro nombre en la red, se compila con
  `--build-arg BACKEND_INTERNAL_URL=...`. Usa `node:22-alpine` (Node 18 está fuera de soporte).
- **Backend**: la imagen final usa `eclipse-temurin:21-jre` (con glibc). El modelo de
  embeddings ONNX del RAG necesita `libstdc++`, que la versión Alpine no trae: con ella el
  backend no arrancaba con RAG encendido. El `ENTRYPOINT` pasa `--enable-preview`.
- **IA**: hoy el backend exige `GEMINI_API_KEY` al arrancar (`GeminiConfig`); queda
  pedido a B5 que arranque sin clave y el asistente responda "no disponible".

Verificado (2026-12-07): con la imagen de ejecución nueva y RAG encendido, el modelo
ONNX carga (384 dimensiones) y los cinco servicios quedan `healthy`. El almacén pgvector
se crea perezosamente (crea la extensión `vector` en el primer uso del RAG). La construcción completa de las imágenes (`docker compose build`) no se
pudo correr en el entorno de prueba porque `npm ci` y Gradle no tienen salida a internet
dentro de `docker build` allí; hay que correrla una vez en el servidor (paso 10).
