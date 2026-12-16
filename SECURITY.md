# 🔐 SECURITY.md — Gestión de secretos y rotación

Este documento cubre la **Fase 1** de [`plan-produccion.md`](./plan-produccion.md): externalización y rotación de secretos.

## ⚠️ Acción inmediata requerida: rotar claves comprometidas

Las siguientes credenciales estuvieron en archivos `.env` en texto plano y deben considerarse **comprometidas**. Deben rotarse **cuanto antes** (esto solo puede hacerlo el propietario de cada cuenta):

| Secreto | Dónde estaba | Acción |
| :--- | :--- | :--- |
| **Google Gemini API Key** (`AIzaSy...ZDYU`) | `SII-ERP-AI-BACK/.env` y `SII-ERP-AI-FRONT/.env` | Revocar en [Google AI Studio](https://aistudio.google.com/app/apikey) / Google Cloud y generar una nueva. |
| **API key usada como `MAIL_PASSWORD`** (`AIzaSy...Mu0AQ`) | `SII-ERP-AI-BACK/.env` | Revocarla. Configurar una **App Password** real del proveedor de correo (no una API key). |
| **`POSTGRES_PASSWORD=admin`** | `SII-ERP-AI-BACK/.env` | Cambiar por una contraseña fuerte y única. |
| **`POSTGRES_PASSWORD` / `REDIS_PASSWORD` "de prod"** | raíz `.env` | Rotar; nunca reutilizar entre entornos. |
| **`JWT_SECRET`** | raíz `.env` (placeholder) | Generar uno nuevo: `openssl rand -hex 64`. |

> Rotar una clave la **invalida**, por lo que las copias filtradas dejan de servir. Hazlo aunque el `.env` no esté en git.

## ✅ Cambios ya aplicados en el repositorio

- **`.gitignore`** endurecido: se ignoran `*.p12`, `*.pfx`, `*.jks`, `*.keystore`, `*.key`, `*.b64` (con excepción del `dummy.p12` de tests) y se preservan los `.env.example`.
- **Plantillas `.env.example`** creadas para raíz, backend, frontend y B2B (sin secretos, con placeholders).
- **Escaneo de secretos** en CI con **gitleaks** (`.github/workflows/security-scan.yml` + `.gitleaks.toml`). El pipeline falla si detecta un secreto.
- **`.env` del frontend** deduplicado (`NEXT_PUBLIC_API_URL` estaba dos veces).

## 📋 Buenas prácticas a partir de ahora

1. **Nunca** poner secretos reales en el repo ni en `.env` versionables. Usar `.env.example` como plantilla.
2. En **producción**, inyectar secretos desde un **gestor** (AWS Secrets Manager / SSM / HashiCorp Vault) como variables de entorno en runtime.
3. **Una clave por entorno** (dev/staging/prod) y por servicio. No reutilizar la misma clave en frontend y backend.
4. Las llamadas a IA (Gemini/OpenAI) deben ir **desde el backend**; el frontend no debe portar claves de IA.
5. Los **certificados SII** (`.p12`) se cargan por ruta externa (`SII_CERTIFICATE_PATH=file:/...`), nunca desde `classpath` ni versionados.

## 🚀 Despliegue: llave de cifrado, verificación y módulos opcionales

- **`APP_CRYPTO_SECRET_KEY`**: cifra en base de datos los certificados digitales y las claves de terceros. Se genera una vez en el servidor con `openssl rand -hex 32` (o `openssl rand -base64 32`) y se guarda en un `.env` con permisos `0600` o en el gestor de secretos, nunca en el repositorio. Si se pierde, lo cifrado no se recupera: respaldarla aparte. En producción el backend no arranca sin ella (`APP_CRYPTO_REQUIRE_KEY=true`). Más adelante puede moverse a KMS o Vault sin cambiar la aplicación.
- **Certificado digital**: lo sube el administrador técnico en el panel, el de la empresa o el de su representante legal ante el SII, una vez que la sociedad tenga inicio de actividades.
- **Verificación de empresas** (`APP_COMPANY_REQUIRE_VERIFICATION=true`): el registro exige declarar facultades para actuar por la empresa, y la empresa queda en revisión. Un ADMIN de una empresa listada en `APP_PLATFORM_ADMIN_COMPANY_IDS` la aprueba o rechaza en `/api/v1/platform/companies` (la lista marca si el correo es corporativo). Hasta entonces no se sube certificado, no se consulta el SII ni se envían DTE.
- **Fintoc** (`FINTOC_ENABLED=false`) y **OCPP** (`OCPP_ENABLED=false`) quedan apagados hasta tener credenciales y operador reales. Fintoc se prueba con una llave `sk_test_` de sandbox.
- **Pasarela B2B**: mientras no se configure una, el pago en línea responde que no está disponible y el administrador registra el pago con `POST /api/v1/b2b/orders/{id}/confirm-payment`. Recomendado: Transbank Webpay Plus, primero en su ambiente de integración.

## 🧪 Ejecutar el escáner localmente (opcional)

```bash
# Requiere gitleaks instalado (https://github.com/gitleaks/gitleaks)
gitleaks detect --config .gitleaks.toml --verbose
```

## 📣 Reporte de vulnerabilidades

Si encuentras una vulnerabilidad, no abras un issue público: contacta al equipo de seguridad por el canal interno definido por la organización.
