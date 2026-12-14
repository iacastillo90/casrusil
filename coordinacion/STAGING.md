# Staging: qué falta para verificar /onboarding, /accounting/audit y /sii/audit

Hilo D5 (`docs/staging-100`), 2026-12-14. Para el dueño del proyecto.

En la auditoría v6 estas tres páginas quedaron ❔ porque la pila de prueba no tenía
certificado ni token del SII, y `/documents` porque no tenía MinIO. Este documento
deja una pila de staging que ya trae MinIO y dice, paso a paso, qué tiene que
conseguir y hacer el dueño para que las otras tres se puedan verificar.

- Pila: `docker-compose.staging.yml` en la raíz.
- Variables: `docs/despliegue/env.staging.example` (plantilla) y la tabla de
  `docs/despliegue/STAGING.md`.
- Ningún archivo del repo trae claves. Las claves van en `.env.staging`, que git ignora.

## Resumen

| Página | Qué necesita | ¿Lo trae la pila? | Qué falta (lo pone el dueño) |
|---|---|---|---|
| `/documents` | MinIO | **Sí** (bucket creado al arrancar) | Nada. Ya se puede verificar en staging |
| `/onboarding` | Certificado `.p12` de la empresa o de una persona natural que la representa o firma por ella (con D8) | No | El `.p12` y su contraseña (paso 1). Ver el paso 2 sobre el RUT |
| `/accounting/audit` | Token SII de la empresa y salida a `maullin.sii.cl` | La salida sí, el token no | El certificado cargado en `/onboarding` y una sincronización (paso 6) |
| `/sii/audit` | Lo mismo que `/accounting/audit` (los dos llaman a `GET /accounting/audit/sii-mirror`) | Ídem | Ídem |

Sin certificado, las dos auditorías responden hoy **409 `SII_TOKEN_MISSING`** con el
mensaje en español "No hay una sesión activa con el SII para esta empresa: carga el
certificado digital y conéctate con el SII…" (comprobado en la pila de staging). Eso
ya no es un error crudo, pero no prueba la comparación.

## Lo que el dueño tiene que conseguir (fuera del repo)

1. **Certificado digital de firma electrónica** (`.p12` o `.pfx`) vigente, emitido por
   un proveedor acreditado, y su contraseña. Es el mismo tipo de certificado con que se
   firman los DTE. El backend lee el RUT del titular del certificado (campo
   `SERIALNUMBER` del sujeto o la extensión chilena `1.3.6.1.4.1.8321.1`).

2. **RUT del certificado.** Un certificado de firma siempre es de una persona natural.
   - **Con D8 integrado:** `/onboarding` acepta el `.p12` de una persona natural
     (representante legal o firmante autorizado) para una persona jurídica (SpA,
     Ltda., S.A.). Con `SII_CERTIFICATE_GLOBAL_FALLBACK=false` (default de esta pila),
     cada empresa usa solo su propio certificado y nunca el global.
   - **Antes de D8:** `CompanyCertificateService` exige que el RUT del titular sea
     igual al de la empresa, así que solo se puede completar con una empresa
     individual (persona natural con giro) registrada con ese mismo RUT.

3. **Empresa postulada al ambiente de certificación del SII**, con la persona del
   certificado como usuario autorizado. Se hace en sii.cl, en Factura electrónica →
   Sistema de facturación de mercado → Postulación ([proceso de certificación del SII](https://www.sii.cl/factura_electronica/factura_mercado/proceso_certificacion.htm),
   [procedimiento de postulación](https://www.sii.cl/factura_electronica/factura_mercado/proc_postulacion.htm)).
   Con eso el SII entrega el token en `maullin.sii.cl` y deja consultar el registro de
   compras y ventas de esa empresa. No sé si el RCV de certificación devuelve
   documentos para una empresa recién postulada: si responde vacío, la comparación se
   verá con 0 documentos del lado del SII y se marca así en la auditoría, no como error.

4. **Salida a internet del backend** a `https://maullin.sii.cl` (token y RCV) y a
   `https://mindicador.cl` (UF, dólar, UTM). En la nube de Claude esa salida está
   bloqueada; por eso esto se corre en una máquina del dueño o en un servidor.

## Paso a paso en la pila de staging

Requisitos: Docker Engine con `docker compose` v2, 4 GB de RAM libres y el repo en la
rama `integracion` (o la que se quiera probar).

```bash
# 1) Variables (una vez)
cp docs/despliegue/env.staging.example .env.staging
chmod 600 .env.staging
# Reemplaza los 5 __CAMBIAR__ con valores generados en tu máquina:
#   POSTGRES_PASSWORD, REDIS_PASSWORD, MINIO_SECRET_KEY: openssl rand -hex 24
#   JWT_SECRET: openssl rand -base64 48
#   APP_CRYPTO_KEY: openssl rand -base64 32

# 2) Revisar y arrancar
docker compose -f docker-compose.staging.yml --env-file .env.staging config -q
docker compose -f docker-compose.staging.yml --env-file .env.staging up -d --build
docker compose -f docker-compose.staging.yml --env-file .env.staging ps
# Espera a que los 5 servicios digan "healthy" (el backend tarda 1 a 2 minutos).
```

3. Abre `http://127.0.0.1:3100/register`. Registra la empresa con su RUT y un ADMIN
   (antes de D8, con **el RUT del titular del certificado**; ver el paso 2 de arriba). El formulario lleva a
   `/onboarding`.
4. En `/onboarding` completa razón social, giro, acteco y comuna.
5. En el paso del certificado sube el `.p12` y su contraseña. **Esperado:** se muestra
   el RUT del titular y la fecha de vencimiento. La contraseña no queda en el
   navegador; el backend guarda el `.p12` y la contraseña cifrados con `APP_CRYPTO_KEY`.
   Comprobación opcional (no muestra el certificado):
   ```bash
   docker compose -f docker-compose.staging.yml --env-file .env.staging exec postgres \
     psql -U siierp -d siierp_staging -c "select company_id, valid_until from sso.company_certificates"
   ```
   → `/onboarding` pasa de ❔ a verificable.
6. Ve a `/sii` y pulsa **Sincronizar** (`POST /api/v1/sii/sync`). Con el certificado de
   la empresa, el backend pide la semilla y el token a maullin y lo guarda en
   `sii_tokens`. **Esperado:** `GET /api/v1/sii/status` muestra `environment:
   certificacion` y sin `lastError`. Comprobación:
   ```bash
   docker compose -f docker-compose.staging.yml --env-file .env.staging exec postgres \
     psql -U siierp -d siierp_staging -c "select company_id, expiration from sii_tokens"
   ```
   Si falla, el mensaje del error dice si fue la red (no hay salida a maullin), el
   certificado o la postulación.
7. Abre `/accounting/audit` y `/sii/audit` con un período que tenga documentos en el
   RCV de certificación. **Esperado:** la tabla compara SII contra ERP en lugar del
   409 `SII_TOKEN_MISSING`. → las dos páginas pasan de ❔ a verificables.
8. **El token dura alrededor de una hora.** Con D8 integrado, `TokenRefreshScheduler`
   (cada 55 min) lo renueva con el certificado de la empresa. Antes de D8 no lo hace:
   si las auditorías vuelven a dar 409, repite el paso 6.
9. `/documents`: sube un PDF. **Esperado:** aparece en la lista y en la consola de
   MinIO (`http://127.0.0.1:9101`, usuario `MINIO_ACCESS_KEY`, contraseña
   `MINIO_SECRET_KEY`), bucket `sii-erp-documents`.

Para apagar: `docker compose -f docker-compose.staging.yml --env-file .env.staging down`
(agrega `-v` para borrar la base, Redis y MinIO y partir de cero).

## Lo que se comprobó en la nube (2026-12-14)

En el contenedor del hilo D5, con Docker y las imágenes de Docker Hub, sobre
`integracion` en `ef4443f`:

- Los cinco servicios quedan `healthy`: Postgres 16 con pgvector, Redis 7 con
  contraseña, MinIO (`chainguard/minio`), backend y front.
- Flyway aplica V1 a V19 sobre una base vacía; `ddl-auto=validate` pasa.
- `/login` responde 200; registro y login por `/api/v1` del front responden 200 y la
  cookie `access_token` llega.
- `GET /api/v1/sii/status` → `environment: certificacion`.
- `GET /api/v1/accounting/audit/sii-mirror` → 409 `SII_TOKEN_MISSING` (sin certificado, esperado).
- Subir un certificado vacío → 400 "El archivo del certificado está vacío".
- MinIO: el backend creó el bucket `sii-erp-documents`; la consola responde en 127.0.0.1.
- `/documents` por API: `POST /api/v1/dms` con un PDF responde 200, el documento aparece en
  `GET /api/v1/dms` y el archivo queda en MinIO bajo el prefijo del id de la empresa.
- Postgres responde a `psql` desde el host en 127.0.0.1.
- Indicadores: `NO_DISPONIBLE` (sin salida a mindicador.cl en la nube, esperado).

Lo que **no** se pudo comprobar aquí: `docker compose build` (dentro de `docker build`
no hay salida a npm ni a Maven en este entorno; las imágenes se armaron con la etapa
final de los Dockerfile a partir de los artefactos compilados, igual que en la sección
7.3 de `docs/DESPLIEGUE.md`), la conexión a maullin y todo lo que necesita un
certificado real.

## Dependencias anotadas (fuera de D5)

- **Backend, certificado (D8):** aceptar el certificado de una persona natural que
  representa o firma por una persona jurídica, y `SII_CERTIFICATE_GLOBAL_FALLBACK`
  para que cada empresa use solo su certificado. La pila de staging ya trae la
  variable en `false`; sin D8, `/onboarding` solo se completa con una empresa individual.
- **Backend, token (lo resuelve D8, PR 79):** antes de D8, `TokenRefreshScheduler`
  solo usa el certificado global y no renueva el token con el de cada empresa. Con D8
  usa `SiiCertificateProvider` (certificado de cada empresa) y respeta
  `SII_CERTIFICATE_GLOBAL_FALLBACK=false`.
- **Backend, mensajes:** `POST /sii/sync` sin certificado responde 200 con
  `success:false` y el texto en inglés "No SII certificate found for company …"
  (resto de F35).
- **Backend, estado:** `GET /sii/status` informa un `lastSync` con la hora actual
  aunque la empresa nunca sincronizó (módulos en `PENDING`).
- **Perfil `staging`:** no existe `application-staging.properties`. La pila usa
  `prod,staging` y todas las diferencias van por variables. Si se quiere un archivo
  de perfil, es un cambio de backend.
