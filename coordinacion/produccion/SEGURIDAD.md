# A1 · Seguridad de la aplicación (ronda v8, Fase A)

Rama `docs/audit-v8-seguridad` desde `origin/integracion` (`5ebb1b5`). Fecha: 2026-12-15.
Marco: OWASP ASVS 4.0.3 nivel 2, OWASP API Security Top 10 (2023) y OWASP Top 10 para aplicaciones con LLM (2025).
Fase A: **solo lectura del código**. No se corrigió nada; este informe y sus scripts son la entrega.

## Resumen

| Severidad | Cantidad | Hallazgos |
|---|---:|---|
| P0 bloquea producción | **0** | — |
| P1 corregir antes de salir | **7** | SEC-01 a SEC-07 |
| P2 primeras semanas | **12** | SEC-08 a SEC-19 |
| P3 mejora | **9** | SEC-20 a SEC-28 |
| **Total** | **28** | 11 confirmados en vivo, 17 por lectura de código o fuente oficial |

Lo más importante:

1. **Aislamiento entre empresas: sin fugas en los 199 endpoints.** La matriz en vivo (199 endpoints × 9 roles × 2 empresas) no encontró ninguna respuesta con datos de otra empresa, y los roles sin permiso reciben 403 en todos los casos verificados con peticiones bien formadas. La búsqueda RAG también filtra por empresa.
2. **La excepción es el almacenamiento de documentos (SEC-01, P1).** `POST /api/v1/dms` acepta en JSON una ruta de almacenamiento arbitraria, y "Analizar" descarga ese objeto del bucket compartido sin comprobar que sea de la empresa. Se confirmó que la empresa B descarga un documento de A (llega hasta el paso de Gemini).
3. **El registro abierto es la puerta de varios abusos (SEC-02, SEC-03, SEC-04).** Cualquiera crea una empresa con cualquier RUT y contraseña "x", pone HTML en la razón social y manda invitaciones: el correo sale desde Casrusil con un enlace del atacante, sin escapar (confirmado).
4. **IA sin límites de costo ni de uso (SEC-05, P1).** Conversaciones y acciones pendientes viven en memoria sin tope ni vencimiento, sin cuota por empresa ni límite de frecuencia: 300 conversaciones en 1,6 s y 20 mensajes de 4.000 caracteres seguidos, todos 200.
5. **Dependencias:** Tomcat 10.1.50 tiene CVE publicados corregidos en 10.1.53 (SEC-06). No hay análisis de dependencias en CI y Dependabot está desactivado (SEC-18).

## Cómo se verificó

- **Pila propia del hilo**, sin terceros: Postgres 16 + pgvector en 55510, Redis en 6510, S3 local (moto) en 6511 en lugar de MinIO (el contenedor no pudo descargar MinIO), backend `bootJar` de `integracion` en 8210 con perfiles `dev,e2e` (el perfil `e2e` deja los correos en el log en vez de enviarlos). Toda salida HTTP(S) de la JVM apunta a un proxy local muerto (6519), así que **ninguna prueba tocó Gemini, OpenAI, Fintoc ni el SII**. Claves generadas con `openssl rand` fuera del repo; la de Gemini es un centinela inválido.
- **Datos sintéticos**: dos empresas (A y B), un usuario por cada uno de los 9 roles en cada una, facturas, caja, inventario, CRM, nómina, activos, OC, proyectos, cartola, documentos y base de conocimiento. Todo lo de A lleva la marca `SECRETO-A` para detectar fugas.
- **Scripts** en `coordinacion/produccion/seguridad/scripts/` y **resultados** en `coordinacion/produccion/seguridad/resultados/` (ids reemplazados por `<id>`).

```bash
# con Postgres(55510) + pgvector, Redis(6510) y S3(6511) arriba y las claves en $A1_ENV
scripts/start-back.sh SII-ERP-AI-BACK/build/libs/SII-ERP-AI-0.0.1-SNAPSHOT.jar &
node scripts/seed.mjs seed.json
node scripts/matriz.mjs seed.json coordinacion/MATRIZ-PERMISOS.md matriz.tsv
node scripts/denegados-bien-formados.mjs seed.json
node scripts/pruebas.mjs seed.json back.log
```

## Hallazgos P1 (corregir antes de salir)

### SEC-01 · P1 · Documentos de otra empresa por ruta de almacenamiento elegida por el cliente (BOLA) · ✅ confirmado
- **Dónde:** `DmsController.java:30` (`POST /api/v1/dms` en JSON con `storageUrl`), `DmsServiceImpl.java:60-66` (guarda `storageUrl` tal cual) y `DmsServiceImpl.java:167` (`analyzeDocumentWithAi` descarga esa clave del bucket compartido). `MinioStorageAdapter.java:43` no valida el prefijo de empresa.
- **Reproducir:** `scripts/pruebas.mjs` (SEC-01). La empresa B registra un documento con la clave de un documento de A (`<companyA>/<uuid>-contrato-A.pdf`) y lo analiza. Log (`resultados/extractos-log.txt`): con la clave de A el error es en Gemini ("I/O error on POST … generativelanguage"), es decir, **la descarga del objeto de A funcionó**; con una clave inexistente el error es "The specified key does not exist".
- **Impacto:** con Gemini configurado, B recibe en su pantalla el resumen del documento de A (contratos, etc.). La clave tiene un UUID aleatorio, así que hace falta conocerla (exusuarios, contadores con varias empresas, claves que vuelven en `GET /dms` y en la respuesta de `/ai/knowledge`). OWASP API1 (BOLA), ASVS 4.2.1.
- **Arreglo:** quitar el alta por JSON con `storageUrl` (solo multipart, clave generada por el servidor) o validar que la clave empiece por `<companyId>/` de la sesión; nunca devolver la clave cruda al cliente.
- **Prueba de cierre:** test de integración: B registra la clave de A → 400/404 y `downloadDocument` nunca se llama; repetir SEC-01 → "NO REPRODUCE".

### SEC-02 · P1 · Correos de la plataforma con HTML del atacante (invitaciones) · ✅ confirmado
- **Dónde:** `EmailTemplateProvider.java:56` (`<img src='` + logoUrl + `' alt='` + companyName …) y `:81` (`formatted(... companyName, companyRut, inviterName, inviteLink)` sin escapar). El asunto también lleva la razón social (`EmailService.java:30`). El briefing diario hace lo mismo con la respuesta del LLM y la razón social (`FinancialAdvisorScheduler.java:122` y la plantilla HTML que sigue).
- **Reproducir:** SEC-02 en `pruebas.mjs`: registro público con razón social `<a href="https://phish.example/login">Confirma tu cuenta aquí</a>` y `logoUrl` con `' onerror='alert(1)`, luego `POST /sso/users/invite` a `victima@a1.test`. El correo generado (log del perfil e2e, `resultados/extractos-log.txt`) contiene el enlace y el atributo `onerror` tal cual.
- **Impacto:** cualquiera, sin ser cliente, envía correos de phishing con el remitente y la reputación de Casrusil a direcciones arbitrarias (no hay límite de invitaciones). ASVS 5.3.1/5.3.3.
- **Arreglo:** escapar todo valor en las plantillas (`HtmlUtils.htmlEscape` o un motor con auto-escape como Thymeleaf); validar `logoUrl` como URL https; quitar CR/LF del asunto; limitar invitaciones por empresa y por día.
- **Prueba de cierre:** test unitario de `EmailTemplateProvider` con `<`, `'` y `"` en cada campo → salida escapada; repetir SEC-02.

### SEC-03 · P1 · Registro abierto sin verificación: RUT de terceros, sin verificación de correo ni anti-bots · 🔎 código + vivo
- **Dónde:** `SecurityConfig.java:67` deja público `/api/v1/auth/**`; `AuthController.java:211` (`register`) y `AuthController.java:178` (`POST /auth/companies`, cualquier sesión) crean empresas; `CompanyManagementService.java:44-45` solo verifica que el RUT no exista.
- **Reproducir:** `pruebas.mjs` SEC-02 y SEC-09: se registra la empresa 76333333-0 con un correo cualquiera y queda como ADMIN al instante (200, cookie de sesión). Repetir el registro con un RUT ya usado devuelve 400 ("La solicitud tiene datos inválidos.").
- **Impacto:** (a) un tercero puede **ocupar el RUT de una empresa real** antes que ella (la empresa legítima ya no puede registrarse); (b) el registro sirve de base para SEC-02 y para crear cuentas en masa (el único freno es 10 registros por minuto por IP); (c) el correo del ADMIN nunca se verifica. El certificado del SII exige un firmante válido, así que **no** permite emitir DTE en nombre de otro (❔ no verificado contra el SII, regla de la ronda).
- **Arreglo:** verificación del correo antes de activar la cuenta; alta de empresa "pendiente" hasta subir un certificado cuyo firmante esté autorizado o hasta validación manual; CAPTCHA o alta por invitación de ventas; mensaje neutro ante RUT ya registrado (ver SEC-09).
- **Prueba de cierre:** test: registro → cuenta inactiva hasta confirmar el correo; un segundo registro del mismo RUT no revela si existe.

### SEC-04 · P1 · Sin política de contraseñas · ✅ confirmado
- **Dónde:** `AuthController.java:314` (`@NotBlank String adminPassword`), `SsoUserController.java:140` (`CreateUserRequest` sin validación). Solo la aceptación de invitaciones pide 8 caracteres (`InvitationController.java:54`).
- **Reproducir:** `pruebas.mjs` SEC-04: `POST /auth/register` con `adminPassword: "x"` → 200. La siembra crea usuarios por `/sso/users` sin restricción.
- **Impacto:** cuentas de un ERP contable con datos tributarios y de remuneraciones protegidas por contraseñas triviales. ASVS 2.1.1 (mínimo 12), 2.1.7 (contraseñas filtradas).
- **Arreglo:** un validador único (mínimo 12, máximo ≥ 64, lista de contraseñas comunes o consulta k-anónima de filtradas) aplicado en registro, alta por ADMIN, invitación y cambio de contraseña.
- **Prueba de cierre:** tests de los 4 endpoints con "x" y "password123" → 400 con mensaje en español.

### SEC-05 · P1 · IA sin límites de costo ni de uso, y estado en memoria sin tope · ✅ confirmado
- **Dónde:** `ConversationService.java:95-96` (`conversations` y `pendingActions` en `ConcurrentHashMap`, nunca se borran; `PendingAction` vence a los 15 min pero sigue en el mapa); cada mensaje reenvía toda la conversación al modelo (`answer`, mismo archivo) y hace hasta 2 × 6 llamadas al LLM por mensaje (`MAX_TOOL_ROUNDS = 5` más la corrección). No hay límite de frecuencia fuera de login (`RateLimitFilter.java:56` solo cubre credenciales). `FinancialAdvisorScheduler` llama al LLM una vez al día por **cada** empresa (`companyRepository.findAll()`, incluidas inactivas).
- **Reproducir:** `pruebas.mjs` SEC-05: 300 conversaciones nuevas en 1,6 s → 300 × 200; 20 mensajes de 4.000 caracteres seguidos → todos 200, ningún 429.
- **Impacto:** un usuario (o un token robado) puede generar un gasto ilimitado en el proveedor de IA y agotar la memoria del backend (OOM) con conversaciones que nunca se liberan. OWASP LLM10 (consumo sin límites), API4.
- **Arreglo:** límite por usuario y por empresa (por minuto y presupuesto diario de tokens) en `/ai/**`, `/dms/{id}/analyze`, `/dms/ai-invoicing/process`, `/period-close/audit` y `/treasury/ai-forecast`; tope de mensajes y de tamaño de historial por conversación; vencimiento y purga de conversaciones y acciones (o persistirlas); briefing solo para empresas activas que lo pidan.
- **Prueba de cierre:** repetir SEC-05 → 429 al pasar el límite; test que verifica la purga del mapa.

### SEC-06 · P1 · Tomcat embebido 10.1.50 con CVE publicados · 📚 fuente oficial
- **Dónde:** `tomcat-embed-core-10.1.50.jar` dentro del `bootJar` (Spring Boot 3.4.13, `build.gradle:3`).
- **Evidencia:** Tenable plugin 307001 (consultado 2026-12-15) lista CVE-2026-32990 (validación de entrada incompleta, arreglo parcial de CVE-2025-66614), CVE-2026-29146, CVE-2026-29145 y CVE-2026-25854 para 10.1.0–10.1.52, corregidos en **10.1.53**; ver también la página oficial https://tomcat.apache.org/security-10.html. ❔ No se verificó cuáles de esos componentes (EncryptInterceptor, CLIENT_CERT, LoadBalancerDrainingValve) usa esta app: probablemente ninguno salvo CVE-2026-32990, que requiere confirmar su alcance.
- **Arreglo:** fijar `tomcat.version` ≥ 10.1.53 (o subir Spring Boot a una versión que lo traiga). Spring Boot 3.4.x está al final de su soporte libre: planificar el paso a 3.5.x (❔ fechas por confirmar en spring.io).
- **Prueba de cierre:** `unzip -l` del jar muestra `tomcat-embed-core-10.1.53` o superior; `scripts/cve-back.sh` sin avisos de Tomcat donde la red lo permita.

### SEC-07 · P1 (antes de activar Fintoc) · Número de cuenta del cliente concatenado a la URL de Fintoc con la clave de la plataforma · 🔎 código + vivo
- **Dónde:** `BankingSyncController.java:109` (`ConnectBankRequest(String bankName, String accountNumber)` sin validación) y `FintocOpenBankingClient.java:53` (`"https://api.fintoc.com/v1/accounts/" + accountNumber + "/movements"` con la clave secreta global de la plataforma).
- **Reproducir:** `pruebas.mjs` SEC-07: `POST /banking/connections` con `accountNumber: "../../v1/links?x="` → 200 (se guarda); `POST /banking/sync` → 422 porque Fintoc no está configurado en este servidor. ❔ No se probó contra Fintoc (regla de la ronda).
- **Impacto:** si se configura `FINTOC_API_KEY`, cualquier empresa podría leer movimientos de cuentas Fintoc de **otra** empresa con solo conocer su id, y alterar la ruta del API con `../`, porque la autorización ante Fintoc es la de la plataforma, no la del cliente. Hoy está apagado.
- **Arreglo:** guardar por empresa el `link_token` propio de Fintoc (cifrado) y usarlo en cada llamada; validar el id con una expresión estricta y construir la URL con `UriComponentsBuilder` (codifica segmentos).
- **Prueba de cierre:** test: `accountNumber` con `/`, `..` o `?` → 400; test con un cliente HTTP simulado que verifica que se envía el token de la empresa de la sesión.

## Hallazgos P2 (primeras semanas)

### SEC-08 · P2 · El bloqueo de login se reinicia con un login correcto propio, y no hay bloqueo por cuenta · ✅ confirmado
- **Dónde:** `AuthController.java:233` (`loginRateLimiter.reset(clientId)` tras cualquier login exitoso desde esa IP); el contador es solo por IP (`LoginRateLimiter`).
- **Reproducir:** `pruebas.mjs` SEC-08 desde la IP fija 10.200.0.1: 4 fallos contra otra cuenta, 1 login correcto con una cuenta propia, 4 fallos más → `400,400,400,400,200,400,400,400,400`, ningún 429 (el límite es 5 fallos en 15 min). Como el registro es abierto (SEC-03), cualquiera tiene una cuenta propia. El único freno que queda es `RateLimitFilter` (10 peticiones por minuto por IP, en memoria de cada instancia).
- **Arreglo:** contador adicional por cuenta (email normalizado) con bloqueo progresivo; `reset` solo del contador de esa cuenta; mover `RateLimitFilter` a Redis para que valga con varias instancias.
- **Prueba de cierre:** repetir SEC-08 → 429 en el sexto fallo.

### SEC-09 · P2 · Enumeración de cuentas y de RUT registrados · ✅ confirmado
- **Dónde:** `AuthService.java:63` ("El usuario con email X ya existe"), `SsoUserManagementService.java:65` ("Ese email ya tiene una cuenta", visible para el ADMIN de cualquier empresa), `CompanyManagementService.java:45` (RUT ya registrado: el mensaje no llega al cliente, que recibe un 400 genérico, pero el 400 frente al alta exitosa igual distingue un RUT ya registrado). Login: `AuthService.java:99` corta antes de bcrypt si el email no existe.
- **Reproducir:** `pruebas.mjs` SEC-09: los dos mensajes salen tal cual; login promedio 3 ms con email inexistente contra 69 ms con email existente (diferencia por bcrypt).
- **Impacto:** se puede confirmar qué personas y qué empresas son clientes de Casrusil, insumo para phishing dirigido. ASVS 2.2.x / 3.x (enumeración).
- **Arreglo:** respuestas neutras en registro y alta ("si el correo es válido, te enviaremos un enlace"); comparar contra un hash ficticio cuando el email no existe para igualar tiempos.
- **Prueba de cierre:** test de tiempos (diferencia < 20 %) y de mensajes idénticos.

### SEC-10 · P2 · Sesión de 24 h sin renovación ni cierre por inactividad; revocación que falla abierta · ✅ / 🔎
- **Dónde:** `application-prod.properties:22` (`jwt.expiration` por omisión 86400000); no hay refresh token ni "cerrar todas las sesiones"; `TokenBlacklistService.java:84-89` devuelve "no revocado" si Redis no responde **también en prod** (`fail-closed` solo protege el logout y el login).
- **Reproducir:** `pruebas.mjs` SEC-10: el token dura 24 h; logout sí lo invalida (401 después); firma alterada y `alg: none` → 401; cookie `HttpOnly; SameSite=Strict` (en dev sin `Secure`; en prod `security.cookie.secure` vale `true`).
- **Positivo:** el rol y la membresía se leen de la base en cada petición (`SecurityFilter.java:121`), así que quitar a alguien de la empresa corta su sesión al instante.
- **Arreglo:** token de acceso de 15–30 min con renovación por cookie aparte y vencimiento por inactividad; con `security.redis.fail-closed=true`, que `isBlacklisted` responda 503 si Redis falla; endpoint para cerrar todas las sesiones de un usuario.
- **Prueba de cierre:** test de `isBlacklisted` con Redis caído en perfil prod → 503; test de vencimiento por inactividad.

### SEC-11 · P2 · Subidas: el tipo lo declara el cliente; la base de conocimiento acepta cualquier formato · ✅ confirmado
- **Dónde:** `DmsServiceImpl.java:92` compara el `Content-Type` del cliente con la lista permitida; `analyzeDocumentWithAi` manda todo a Gemini como `application/pdf`. `KnowledgeBaseController.java:52-73` no tiene lista de tipos y pasa el archivo completo a Tika (cualquier formato, hasta 20 MB). El nombre se usa sin sanear en la clave (`KnowledgeBaseController.java:66`).
- **Reproducir:** `pruebas.mjs` SEC-11: un HTML con `<script>` declarado `application/pdf` → 200 en `/dms`; nombre `../../../otra-empresa/x.txt` en `/ai/knowledge` → 500 (lo frenó el cliente de MinIO: "object name with '.' or '..' path segment is not supported", no la aplicación).
- **Impacto:** archivos activos guardados como PDF (riesgo si algún día se sirven por URL firmada), parsers de Tika expuestos a formatos complejos (bombas zip, parsers de Office), y una ruta que hoy solo detiene la librería. ❔ No se probaron bombas de descompresión.
- **Arreglo:** detectar el tipo por contenido (`Tika.detect` sobre los bytes) y comparar con la lista; lista de tipos también en la base de conocimiento; sanear el nombre igual que en DMS; límites de Tika (`maxStringLength`, tiempo).
- **Prueba de cierre:** repetir SEC-11 → 400 en ambos casos.

### SEC-12 · P2 · Archivo Previred: un `;` en el nombre del trabajador corre las columnas · ✅ confirmado
- **Dónde:** `PreviredFileGenerator.java:65` (`set(f, 3, names[0])` sin sanear) y `:113` (`String.join(";", f)`). El RUT sí se valida (un RUT `=2+5-1` se rechaza con 400) y el nombre pierde los saltos de línea al dividirse por espacios.
- **Reproducir:** `pruebas.mjs` SEC-12: trabajador `PEREZ;GOMEZ;999999;INYECTADO` → la línea Previred queda con 108 campos en vez de 105.
- **Impacto:** quien tenga rol HR o ADMIN puede producir un archivo de cotizaciones con valores corridos de columna (montos o códigos falsos) que el empleador sube a Previred. ❔ No se probó cómo reacciona Previred (tercero).
- **Arreglo:** quitar `;`, comillas y caracteres de control de todo campo de texto en Previred y LRE; validar nombres con una expresión de letras, espacios y guiones al crear o editar empleados.
- **Prueba de cierre:** test del generador: cada línea tiene exactamente 105 campos con cualquier nombre.

### SEC-13 · P2 · Configuración de correo fija en código y con `mail.debug` encendido · 🔎 código + vivo
- **Dónde:** `MailConfig.java:19` (`setHost("smtp.gmail.com")`, usuario y contraseña de ejemplo) y `MailConfig.java:29` (`mail.debug=true`). El bean ignora `MAIL_HOST`, `MAIL_USERNAME` y `MAIL_PASSWORD` de `application.properties`.
- **Reproducir:** con `MAIL_HOST=localhost` la app intentó igual `smtp.gmail.com:587` (log: `UnknownHostException: smtp.gmail.com` en `sendWelcomeEmail`).
- **Impacto:** en producción las invitaciones y avisos no salen (operación) y, si alguien pone credenciales reales en el código, `mail.debug` las escribiría en el log durante el AUTH SMTP.
- **Arreglo:** borrar el bean y usar la autoconfiguración de Spring Boot (`spring.mail.*`), con `mail.debug=false`.
- **Prueba de cierre:** test de contexto con `spring.mail.host=localhost` → el `JavaMailSender` usa ese host.

### SEC-14 · P2 · Clave de Gemini en la URL (query string) · ✅ confirmado en dev
- **Dónde:** `GeminiApiClient.java:113` (`ENDPOINT + apiKey`).
- **Reproducir:** con el perfil dev (que pone `RestTemplate` en DEBUG) el log trae `HTTP POST https://generativelanguage.googleapis.com/...:generateContent?key=SENTINEL-GEMINI-KEY-A1-0000` (`resultados/extractos-log.txt`; el centinela se renombró después a `invalid-centinela-gemini-a1` para que gitleaks no lo tome por una clave real). En prod el nivel es WARN y el mensaje de error de Spring no incluye la query, así que no se vio la clave en errores.
- **Impacto:** la clave queda en logs de depuración, en proxies de salida y en trazas; basta subir el nivel de log en producción para filtrarla.
- **Arreglo:** enviarla en la cabecera `x-goog-api-key`; un `ClientHttpRequestInterceptor` que enmascare `key=` en cualquier log.
- **Prueba de cierre:** test con un servidor HTTP simulado que verifica la cabecera y que la URL no lleva `key=`.

### SEC-15 · P2 · Cabeceras de seguridad incompletas (HSTS, CSP) · ✅ back / 🔎 front
- **Back** (`pruebas.mjs` SEC-15): `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY` y `Cache-Control: no-store` presentes (valores por defecto de Spring Security); **sin** `Strict-Transport-Security` (Spring solo la pone sobre HTTPS) ni `Content-Security-Policy`. CORS correcto: un `Origin` no permitido recibe 403 sin `Access-Control-Allow-Origin`.
- **Front:** `SII-ERP-AI-FRONT/next.config.mjs` no define `headers()`: el navegador recibe las páginas sin CSP, HSTS, `X-Frame-Options`, `Referrer-Policy` ni `Permissions-Policy`. ❔ No se levantó el front en vivo, y no se sabe qué agrega el terminador TLS de producción.
- **CSRF:** CSRF desactivado (`SecurityConfig.java:49`) con sesión en cookie; queda mitigado por `SameSite=Strict` y la lista cerrada de orígenes CORS. Mantener `SameSite=Strict` es obligatorio mientras sea así.
- **Arreglo:** `headers()` en `next.config.mjs` con CSP (sin `unsafe-eval`), HSTS, `frame-ancestors 'none'`, `Referrer-Policy: strict-origin-when-cross-origin`; HSTS también en el terminador TLS.
- **Prueba de cierre:** test E2E que revisa las cabeceras de `/login` y de `/api/v1/auth/me`.

### SEC-16 · P2 · Cifrado de certificados y secretos: una sola clave global, sin versión ni rotación · 🔎 código
- **Dónde:** `SecretCipher.java:52` (clave AES = SHA-256 del texto de `APP_CRYPTO_KEY`, AES-GCM con IV aleatorio, sin AAD). El `.p12` y su contraseña se guardan cifrados por empresa (`CompanyCertificateService.java:115-116`), bien. Pero:
  - la misma clave cifra todo, no hay identificador de versión en el texto cifrado, así que rotarla exige re-cifrar todo de una vez;
  - sin AAD, alguien con acceso a la base puede intercambiar el certificado cifrado entre empresas sin que falle el descifrado;
  - el token de sesión del SII se guarda en claro (`SiiTokenEntity.java:18`, vida corta);
  - con otro perfil distinto de `prod` (por ejemplo, solo `staging`) se usa la clave de desarrollo (`SecretCipher.java:33-38`); `docker-compose.staging.yml` usa `prod,staging`, así que hoy no aplica.
- **Positivo:** el log de alta del certificado no escribe la contraseña ni el archivo; el error de lectura solo informa la clase de la excepción.
- **Arreglo:** prefijo de versión de clave en el cifrado y soporte de dos claves durante la rotación; `companyId` como AAD; claves por empresa derivadas con HKDF (o un KMS); exigir `APP_CRYPTO_KEY` fuera del perfil `dev`.
- **Prueba de cierre:** test: descifrar con la clave anterior tras rotar; descifrar con otro `companyId` falla.

### SEC-17 · P2 · `langchain4j-pgvector` 0.35.0 afectado por CVE-2026-55405 (inyección SQL en filtros de metadatos) · 📚 fuente oficial
- **Evidencia:** GitLab Advisory Database, CVE-2026-55405 (CVSS 7.6, consultado 2026-12-15): versiones anteriores a 1.2.1-beta8 concatenan la **clave** del filtro de metadatos en el SQL.
- **Alcance aquí:** la app solo filtra por la clave fija `"companyId"` (`DocumentIndexingService.java:149`) y el valor sale de la sesión, así que hoy **no es explotable** (❔ por diseño, no se probó la inyección). Lo sería en cuanto alguien filtre por un campo que venga del usuario.
- **Arreglo:** subir langchain4j y sus módulos a una versión corregida (todo el stack sigue en 0.35.0).
- **Prueba de cierre:** el jar contiene `langchain4j-pgvector` ≥ versión corregida; la búsqueda RAG sigue filtrando por empresa (repetir OK-RAG).

### SEC-18 · P2 · Sin análisis de dependencias en CI; Dependabot desactivado · ✅ verificado
- **Evidencia:** `.github/workflows/security-scan.yml` solo ejecuta gitleaks; `gh api repos/iacastillo90/casrusil/dependabot/alerts` → "Dependabot alerts are disabled for this repository".
- **Back:** el `bootJar` trae 266 librerías (`scripts/cve-back.sh` las lista con sus coordenadas). ❔ El escaneo automático no se pudo hacer: la red de este entorno bloquea api.osv.dev y la API global de avisos de GitHub. Se revisaron a mano las de mayor riesgo (SEC-06, SEC-17, SEC-26). Versiones relevantes: Spring Boot 3.4.13, Spring Framework 6.2.15, Spring Security 6.4.13, Tomcat 10.1.50, Jackson 2.18.5, Tika 3.2.2 (corrige CVE-2025-66516), BouncyCastle 1.81, POI 5.2.5 (con `poi-scratchpad` 5.4.1 mezclado), jjwt 0.11.5, MinIO 8.5.7, xmlsec 3.0.4, OpenPDF 1.3.30, springdoc 2.3.0.
- **Front** (`npm audit`, `package-lock.json`): 0 críticas; 1 alta y 1 moderada en producción (`postcss` 8.4.31 incluido por `next` 15.5.29, GHSA-qx2v-qp2m-jg93 y otros, se usa al compilar CSS propio); 5 moderadas solo de desarrollo (eslint 8, glob, rimraf). E2E: 0.
- **Arreglo:** Dependabot (o Renovate) para Gradle, npm y Docker; paso de SCA en CI (OWASP Dependency-Check u OSV-Scanner) que falle con CVSS ≥ 7; licencias con un reporte (❔ licencias no revisadas en esta auditoría).
- **Prueba de cierre:** el workflow de seguridad falla con una dependencia vulnerable de prueba.

### SEC-19 · P2 · Contenedores como root e imágenes sin fijar por digest · 🔎 código
- **Dónde:** `SII-ERP-AI-BACK/Dockerfile` (runtime `eclipse-temurin:21-jre` sin `USER`), `SII-ERP-AI-FRONT/Dockerfile` (`node:22-alpine` sin `USER`), `docker-compose.prod.yml` con etiquetas móviles (`redis:7-alpine`, `pgvector/pgvector:pg16`). ❔ No se escanearon las imágenes (sin Docker en el entorno).
- **Arreglo:** usuario sin privilegios en ambos Dockerfile, sistema de archivos de solo lectura, imágenes fijadas por digest y escaneadas (Trivy) en CI.
- **Prueba de cierre:** `docker run … id -u` ≠ 0; el job de Trivy en verde.

## Hallazgos P3 (mejora)

| Id | Hallazgo | Dónde / evidencia | Arreglo y prueba de cierre |
|---|---|---|---|
| SEC-20 | `GET /ai/knowledge/search` acepta `max` sin tope (✅ `max=2000000000` → 200) | `KnowledgeBaseController.java:96` | Tope (p. ej. 20) con `@Max`; test → 400 |
| SEC-21 | Parsers XML sin endurecer: `RcvXmlParser.java:40`, `SiiDteStatusSoapClient.java:140`, `XmlDsigSigner` y `DteXmlParser.java:28` (este último no se usa) aceptan DOCTYPE. Hoy solo procesan respuestas del SII o XML propio. El CAF sí está protegido (✅ OK-XXE: DOCTYPE externo → 400 "DOCTYPE is disallowed") | código | Fábrica XML segura común (la de `CafParser.java:130-135`); borrar `DteXmlParser`; test con DOCTYPE → excepción |
| SEC-22 | La validación del cuerpo ocurre antes que `@PreAuthorize`: en 31 endpoints un rol sin permiso recibe 400/415/500 y el servidor procesa el multipart (hasta 25 MB) antes de negar. Con peticiones bien formadas sí recibe 403 (✅ `resultados/denegados.txt`, 13 de 13) | matriz en vivo | Reglas por prefijo de URL en `SecurityConfig` además de `@PreAuthorize`; repetir `matriz.mjs` → sin filas `REVISAR` |
| SEC-23 | Swagger UI disponible en prod para cualquier usuario autenticado (✅ USER → 200); `/v3/api-docs` responde 500 (springdoc 2.3.0 no es compatible con Spring 6.2) | `build.gradle` (springdoc 2.3.0), sin `springdoc.*.enabled=false` en prod | Desactivar en `application-prod.properties` o restringir a ADMIN; test → 404 en prod |
| SEC-24 | Respuestas engañosas con recursos ajenos: `DELETE /inventory/products/{id}` de otra empresa → 204 sin borrar nada (✅ SEC-24); `complete` de MRP y WMS → 200 sin efecto | `InventoryServiceImpl.java:71`, `MrpServiceImpl.java:81`, `WmsServiceImpl.java:78` | Responder 404 si no existe en la empresa; test con id ajeno → 404 |
| SEC-25 | El artefacto de producción incluye Chaos Monkey, H2, el driver MySQL, `dummy.p12` y valores por omisión `admin`/`password123` de MinIO | `build.gradle`, `src/main/resources/dummy.p12`, `MinioConfig.java:23`, `application.properties` | Mover a `developmentOnly`/tests; sin valores por omisión de credenciales; test de contexto prod falla sin `MINIO_*` |
| SEC-26 | `poi-ooxml` 5.2.5 afectado por CVE-2025-31672 (entradas zip duplicadas, corregido en 5.4.0, fuente: security.apache.org/projects/poi, consultado 2026-12-15); se usa para generar Excel, no para leer archivos de usuarios (❔ confirmar) | `build.gradle` | Subir POI a ≥ 5.4.0 (alinear con `poi-scratchpad` 5.4.1) |
| SEC-27 | Token de invitación en la URL (`/register?token=`, queda en historial y Referer) y guardado en claro en la base | `UserInvitationService.java:126` | Guardar el hash del token; enviarlo en el fragmento (`#token=`) y `Referrer-Policy: no-referrer` en `/register` |
| SEC-28 | `SecurityFilter`: si la cadena lanza una excepción dentro del `ScopedValue`, el `catch` general la registra como "Error procesando token JWT" y vuelve a ejecutar `filterChain.doFilter` sin autenticación (líneas 132 y 87). ❔ No reproducido: el `DispatcherServlet` normalmente maneja la excepción antes | `SecurityFilter.java:126-146` | Separar el `try` de validación del token de la ejecución de la cadena; test con un controlador que lanza `ServletException` → una sola ejecución |

## Lo que se verificó y está bien

- **Multiempresa** (✅ `MATRIZ-SEGURIDAD.md`): 199 endpoints con el ADMIN de B usando ids de A: ninguna respuesta con `SECRETO-A`. De 178 llamadas ejecutadas: 77 × 200 (listados o acciones sobre datos propios de B), 39 × 404, 33 × 400, 17 × 500, 5 × 422, 5 × 415, 1 × 409 y 1 × 204 (SEC-24); 21 no se ejecutaron (rutas que llaman al SII o a terceros, o sin ADMIN). Incluye facturas, asientos, pagos, empleados, liquidaciones, activos, OC, cotizaciones, borradores, banca, documentos, conversaciones de IA, exportaciones (Excel de ventas, LRE, Previred) y PDF/XML de DTE. Repite y amplía las 44 pruebas de la v7. Los servicios cargan por id y filtran por la empresa de `CompanyContext` (`TenantGuard.requireOwned` o filtro explícito).
- **Autorización por rol** (✅): anónimo → 401 en todos los endpoints no públicos; los 9 roles coinciden con `MATRIZ-PERMISOS.md` en 168 filas, y las 31 restantes son SEC-22 (403 con peticiones bien formadas). Escalamiento: solo ADMIN cambia roles y no puede quitarse el último ADMIN (`SsoUserManagementService.java`).
- **RAG** (✅ OK-RAG): la búsqueda de B no devuelve segmentos de A; el filtro por `companyId` va en la consulta al vector store y se repite en memoria.
- **IA, herramientas que escriben** (🔎): `register_cash_movement` queda como acción pendiente que el usuario aprueba; el rol se vuelve a revisar al aprobar; la conversación es del usuario y la empresa de la sesión; la acción vence a los 15 min. El prompt de sistema pide ignorar instrucciones dentro de los datos. ❔ La inyección de instrucciones por glosas o documentos no se pudo probar sin un modelo real (regla de no llamar a terceros); su impacto queda acotado por la aprobación humana.
- **Inyección SQL/JPQL** (✅ OK-SQLI + 🔎): sondas en búsqueda de POS y en el RUT de cuentas corrientes sin efecto ni fuga; todas las consultas usan parámetros (una sola nativa, con parámetros nombrados).
- **XSS en pantallas** (🔎): el front no usa `dangerouslySetInnerHTML` ni `rehype-raw`; React escapa los nombres y glosas. Los PDF se generan con OpenPDF (no interpreta HTML).
- **XXE en CAF** (✅): rechazado. **Tika** en 3.2.2 (corrige las XXE de H08).
- **JWT** (✅): firma HS256 verificada, `alg: none` y firma alterada → 401, logout revoca, cookie `HttpOnly` y `SameSite=Strict`, el token no viaja en el cuerpo ni en `localStorage`. `jwt.secret` corto hace fallar el arranque (jjwt exige 256 bits).
- **Actuator** (🔎): en prod solo `health`, `info` y `metrics`; todo salvo `health`/`info` exige ADMIN.
- **Secretos en el repo**: gitleaks en CI. No se encontraron claves reales en los archivos revisados.

## No verificado (y por qué)

- ❔ Escaneo automático de CVE del backend y de imágenes Docker: la red del entorno bloquea api.osv.dev, la API global de avisos de GitHub y Docker Hub.
- ❔ MinIO real: se usó un S3 local (moto). Los buckets se crean sin política pública (`MinioConfig.java:40`) y no hay URL firmadas en uso (`getPresignedUrl` no tiene llamadas). Falta revisar el cifrado en reposo del servidor MinIO de producción (A5).
- ❔ Cabeceras del front y del terminador TLS en vivo (no se levantó el front ni existe aún el entorno de producción).
- ❔ Flujos con el SII (sincronización, envío de DTE, consulta de estado) y Fintoc: no se ejecutaron con roles permitidos por la regla de no tocar terceros; sí se verificó que los roles sin permiso reciben 403.
- ❔ Comportamiento del LLM ante inyección de instrucciones y fuga por contexto: sin modelo real.
- ❔ Licencias incompatibles: no revisadas.
- ❔ Recuperación de contraseña: **no existe** en el producto (ni endpoint de cambio de contraseña, aunque `SsoUserManagementService.changePassword` existe). No es una vulnerabilidad, pero es una función que falta para operar; se anota para A6/producto.

## Orden sugerido de arreglo

1. SEC-01, SEC-02 y SEC-04 (cambios pequeños y de alto impacto).
2. SEC-03 y SEC-05 (necesitan decisiones de producto: verificación de alta y límites de IA por plan).
3. SEC-06 y SEC-17 (actualizar dependencias) junto con SEC-18 (SCA en CI) para no volver atrás.
4. SEC-07 antes de activar Fintoc.
5. P2 restantes en las primeras semanas; P3 cuando se toque cada módulo.

## Archivos de esta entrega

| Archivo | Qué es |
|---|---|
| `coordinacion/produccion/SEGURIDAD.md` | Este informe |
| `coordinacion/produccion/seguridad/MATRIZ-SEGURIDAD.md` | Matriz endpoint × rol × empresa con el código HTTP de cada prueba |
| `seguridad/scripts/start-back.sh` | Arranque del backend contra la pila propia, sin salida a terceros |
| `seguridad/scripts/lib.mjs`, `seed.mjs` | Utilidades y siembra sintética de dos empresas con los 9 roles |
| `seguridad/scripts/matriz.mjs` | Matriz en vivo desde `MATRIZ-PERMISOS.md` |
| `seguridad/scripts/denegados-bien-formados.mjs` | Repite con peticiones válidas las filas donde la validación corre antes que la autorización |
| `seguridad/scripts/pruebas.mjs` | Las 16 pruebas dirigidas, con los mismos ids de este informe (OK-xx = control que funciona) |
| `seguridad/scripts/cve-back.sh` | Lista las coordenadas Maven del `bootJar` y consulta avisos donde la red lo permita |
| `seguridad/resultados/*` | Salidas de la ejecución del 2026-12-15 (ids reemplazados) y extractos del log |

Fuentes consultadas el 2026-12-15: OWASP ASVS 4.0.3 (owasp.org/www-project-application-security-verification-standard), OWASP API Security Top 10 2023, OWASP Top 10 for LLM Applications 2025; Tenable plugin 307001 y tomcat.apache.org/security-10.html (Tomcat); advisories.gitlab.com CVE-2026-55405 (langchain4j-pgvector); security.apache.org/projects/poi (CVE-2025-31672); `npm audit` contra registry.npmjs.org.
