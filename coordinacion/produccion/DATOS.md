# A2 — Datos personales (Ley 19.628 modificada por la Ley 21.719) — Ronda v8

> **PARA REVISIÓN DE UN ABOGADO.** Este documento es un diagnóstico técnico del código, no una opinión legal.
> Toda calificación jurídica (base de licitud, si un dato es sensible, plazos de conservación, rol de responsable
> o encargado, aplicabilidad de la Ley 21.663) es una propuesta para que la confirme un profesional.

- **Rama**: `docs/audit-v8-datos` desde `origin/integracion` (`5ebb1b5`, merge del PR #109).
- **Alcance**: SII-ERP-AI-BACK y SII-ERP-AI-FRONT tal como están en `integracion`. Solo lectura: no se cambió código.
- **Fecha de la auditoría y de consulta de fuentes**: 15-12-2026.
- **Scripts** (solo lectura, sin red ni base de datos), desde la raíz del repo:
  - `bash coordinacion/produccion/datos/scripts/inventario-columnas.sh`: columnas con datos personales en las migraciones, con `archivo:línea`.
  - `bash coordinacion/produccion/datos/scripts/verificar-brechas.sh`: la evidencia estática de cada hallazgo DAT-xx (una ausencia se muestra como `SIN COINCIDENCIAS`).
- No se levantó una pila: los hallazgos de esta área son de diseño y se demuestran leyendo el código. Lo que depende de la infraestructura de producción, que no está en el repo, va como ❔.

## Resumen

| Severidad | Cantidad | Hallazgos |
|---|---|---|
| P0 bloquea producción | 2 | DAT-01, DAT-02 |
| P1 corregir antes de salir | 6 | DAT-03, DAT-04, DAT-05, DAT-06, DAT-07, DAT-08 |
| P2 primeras semanas | 7 | DAT-09, DAT-10, DAT-11, DAT-12, DAT-13, DAT-14, DAT-15 |
| P3 mejora | 2 | DAT-16, DAT-17 |
| ❔ no verificado | 4 | DAT-NV1 a DAT-NV4 |

**Total: 17 hallazgos verificados y 4 puntos no verificados.**

Lo que bloquea es contractual y de transparencia, no de código: sin un contrato de encargo con cada empresa cliente ni una política de privacidad, Casrusil trataría datos de trabajadores y de terceros sin un marco que lo respalde (DAT-01). Además, el asistente y el análisis de documentos envían nombres, AFP, isapre, sueldos y documentos completos a la API de Gemini de Google sin un contrato de tratamiento de datos ni información a los titulares (DAT-02).

Lo positivo, con evidencia:
- El `.p12` y su contraseña se cifran con AES-GCM antes de guardarse (`CompanyCertificateService.java:148-149`, `SecretCipher.java:66`), y en el perfil prod la aplicación no arranca sin `APP_CRYPTO_KEY` (`SecretCipher.java:46-49`).
- Las contraseñas se guardan con BCrypt (`SecurityConfig.java:131-132`).
- Las remuneraciones solo las ven ADMIN y HR (`PayrollController.java:22`; `MATRIZ-PERMISOS.md` filas 129-140); la herramienta de IA de empleados tiene la misma restricción (`ToolRoles.java:21`).
- Los embeddings se calculan en el servidor con un modelo local (`EmbeddingConfig.java:44`, AllMiniLM-L6-v2): el texto que se indexa no sale a un tercero para vectorizarse.
- La búsqueda en el vector store filtra por empresa (`DocumentIndexingService.java` `search`, filtro `metadataKey("companyId")`).
- Las conversaciones del asistente viven solo en memoria (`ConversationService.java:104-105`): no se persisten.
- El front no carga analítica ni rastreadores de terceros (no aparece gtag, Sentry, PostHog, Hotjar ni similares en `SII-ERP-AI-FRONT/src` ni en `package.json`).

---

## 1. Marco normativo verificado

| Norma | Hecho verificado | Fuente oficial (consultada el 15-12-2026) |
|---|---|---|
| Ley 21.719 | Regula la protección y el tratamiento de los datos personales y crea la Agencia de Protección de Datos Personales. Publicada en el Diario Oficial N.º 44.023 el **viernes 13-12-2024**. | [Diario Oficial, PDF de la edición](https://www.diariooficial.interior.gob.cl/publicaciones/2024/12/13/44023/01/2583630.pdf) |
| Ley 21.855 | Modifica la Ley 21.719. Publicada en el Diario Oficial N.º 44.606 el **lunes 23-11-2026**, promulgada el 19-11-2026. Reemplaza la entrada en vigencia, que era el primer día del vigésimo cuarto mes después de la publicación, por el **15-10-2027**. También amplía el Consejo Directivo de la Agencia de 3 a 5 integrantes. | [Diario Oficial, PDF de la edición](https://www.diariooficial.interior.gob.cl/publicaciones/2026/11/23/44606/01/2907953.pdf) |
| Ley 21.663 | Ley marco de ciberseguridad. Publicada en el Diario Oficial N.º 43.820 el **lunes 08-04-2024**. | [Diario Oficial, PDF de la edición](https://www.diariooficial.interior.gob.cl/publicaciones/2024/04/08/43820/01/2475674.pdf) |
| Ley 19.628 | Ley de protección de la vida privada vigente hoy, que la Ley 21.719 modifica. | [bcn.cl, Ley Chile](https://www.bcn.cl/leychile/navegar?idNorma=141599). ❔ El texto refundido no cargó en la consulta (la página requiere JavaScript); hay que releerlo antes de citar artículos del texto vigente hoy. |

**Conclusión sobre las fechas**: las dos fechas del encargo quedan confirmadas en el Diario Oficial. La Ley 21.719 rige desde el **15-10-2027**. Hasta entonces sigue vigente la Ley 19.628 en su texto actual.

**Artículos de la Ley 21.719 que se citan abajo**, leídos en el PDF del Diario Oficial del 13-12-2024. La numeración corresponde a la Ley 19.628 tal como queda modificada:
- **Art. 11**: el responsable responde las solicitudes de los titulares **dentro de 30 días corridos**, prorrogables una vez por hasta 30 días corridos más.
- **Art. 14 sexies**: las vulneraciones de seguridad se reportan a la Agencia "por los medios más expeditos posibles y sin dilaciones indebidas" cuando hay riesgo razonable para los titulares.
- **Art. 15 bis**: el tratamiento por un encargado se rige por un contrato. El encargado no puede delegar el encargo sin autorización escrita y específica del responsable.
- **Art. 16**: los datos sensibles se tratan con consentimiento expreso, salvo las excepciones que enumera.
- **Arts. 27 y 28**: la transferencia internacional se permite hacia países con nivel adecuado de protección o con garantías adecuadas.
- **Arts. 34 bis y 34 ter**: tipifican las infracciones leves (por ejemplo, no responder a tiempo a los titulares) y graves (por ejemplo, tratar datos sin base legal o vulnerar el deber de secreto).

**Requiere confirmación de un profesional** (no se pudo leer en la fuente oficial porque el texto extraído del PDF se corta en el art. 34 ter):
- Los montos de las multas en UTM.
- Las infracciones gravísimas.
- Los artículos sobre el modelo de prevención de infracciones y el delegado de protección de datos.
- Las disposiciones transitorias.
- Las fuentes secundarias mencionan multas de hasta 5.000, 10.000 y 20.000 UTM según la gravedad. Ese dato **no se usa** en este informe hasta confirmarlo en el texto oficial.

**Ley 21.663**, leída en el Diario Oficial:
- El art. 4 incluye entre los servicios esenciales "servicios digitales y servicios de tecnología de la información gestionados por terceros".
- El art. 7 impone deberes permanentes de prevenir, reportar y resolver incidentes.
- El art. 9 fija la notificación al CSIRT Nacional: alerta temprana en **3 horas**, actualización en **72 horas** (24 horas para un operador de importancia vital que ve afectado su servicio esencial) e informe final en **15 días corridos**.
- Los arts. 5 y 6 dicen que la Agencia Nacional de Ciberseguridad califica a los operadores de importancia vital (OIV) por resolución.

Ver DAT-15.

---

## 2. Inventario de datos personales

Fuente: migraciones Flyway (con `ddl-auto=validate`, `application.properties:7`, la migración es la fuente de verdad del esquema). Se generó con `inventario-columnas.sh`, y se agregaron a mano `signer_rut` y `signer_name` (V24), que el script no detecta porque `ALTER TABLE` y `ADD COLUMN` van en la misma línea.

Leyenda de **sensibilidad**:
- **S?**: posiblemente sensible según el art. 2 (datos de salud), requiere confirmación.
- **A**: alto riesgo aunque no sea sensible (remuneraciones, cuentas bancarias).
- **N**: dato personal ordinario.

| Titulares | Tabla.campo (archivo:línea) | Sens. | Finalidad | Base de licitud propuesta (para abogado) | Conservación propuesta (para abogado) |
|---|---|---|---|---|---|
| Trabajadores de la empresa cliente | `public.pay_employees`: `rut`, `full_name` (V1:733, V1:730), `gender`, `hire_date` (V9:155, V9:154), `family_loads` (V1:729) | N | Liquidación de sueldos, Previred, LRE | Cumplimiento de obligaciones legales y del contrato de trabajo (lo determina la empresa cliente, que es la responsable) | Mientras dure la relación laboral y luego el plazo que exija la normativa laboral, previsional y tributaria. ❔ El plazo exacto lo fija un abogado. |
| Trabajadores | `pay_employees`: `afp` (V1:725), `health_system`, `health_percentage` (V1:732, V1:731), `isapre_plan_uf` (V9:159) | **S?** | Cálculo de cotizaciones | Obligación legal previsional. Si la afiliación a isapre o Fonasa y el valor del plan se califican como datos de salud, rige el art. 16. | Igual que arriba |
| Trabajadores | `pay_employees.base_salary` (V1:726); `public.pay_payslips`: todos los montos, incluidos `health_discount` y `health_legal_discount` (V1:754, V9:172) | A | Liquidaciones | Igual que arriba | Igual que arriba |
| Trabajadores que son usuarios | `pay_employees.user_id` (V16) | N | Portal del trabajador (`/payroll/employee/me`) | Contrato | Mientras exista la cuenta |
| Cargas familiares, que pueden ser **menores de edad** | Solo se guarda la cantidad: `family_loads` es un entero (V1:729). **No se guardan nombres, RUT ni fechas de nacimiento de cargas.** | — | Asignación familiar | — | — |
| Prestadores de honorarios, personas naturales | `fees.fee_receipts`: `issuer_rut`, `issuer_name`, montos (V1:194-197) | N/A | Retención de 2.ª categoría y DJ 1879 | Obligación legal tributaria | Plazos de fiscalización del Código Tributario. ❔ Para abogado. |
| Clientes y proveedores personas naturales (no se distingue de las personas jurídicas) | `invoicing.invoices`: `issuer_rut`, `receiver_rut`, `receiver_name`, `business_name` (V1:220-231); `invoice_drafts` (V25:16-17); `public.partners`: `rut`, `name`, `email` (V1:714-719); `crm_quotes`: `client_rut`, `client_name` (V1:461-462); `purchase_orders.supplier_rut` (V1:841) | N | Facturación, RCV, cuentas corrientes | Obligación legal tributaria y ejecución de contratos | Plazos de fiscalización del Código Tributario. ❔ Para abogado. |
| Prospectos (leads) del CRM | `public.crm_leads`: `contact_name`, `email`, `phone` (V1:443-446) | N | Ventas | Interés legítimo o consentimiento (para abogado) | Propuesta: 24 meses sin actividad y luego supresión. ❔ |
| Usuarios de la plataforma | `sso.users`: `email`, `full_name`, `password_hash` (V1:1053-1056); `sso.user_invitations.email` (V1:1034); `sso.user_preferences`; `sso.company_memberships` (V7) | N | Autenticación y autorización | Ejecución del contrato de servicio con Casrusil | Mientras la cuenta esté activa y un plazo corto después (propuesta: 6 meses). ❔ |
| Firmante del certificado digital, persona natural | `sso.company_certificates`: `signer_rut`, `signer_name` (V24:4-5); `certificate_data` y `password` **cifrados** (V1:1026-1028, `CompanyCertificateService.java:148-149`) | A | Firmar DTE ante el SII | Contrato y obligación legal | Mientras el certificado esté vigente y en uso |
| Representante o contacto de la empresa | `sso.companies`: `email`, `phone_number`, `commercial_address`, `rut` (V1:1008-1016). El RUT es de persona natural si la empresa es unipersonal o EIRL. | N | Datos del emisor | Contrato | Mientras dure el contrato |
| Cajeros | `public.pos_transactions.cashier_name` (V1:804) | N | Trazabilidad de ventas | Interés legítimo o contrato laboral | Igual que la venta |
| Usuarios auditados | `invoicing.invoice_audit_log.username` (V1:251); tablas JaVers `jv_commit` (autor del cambio, V1:591) | N | Auditoría | Obligación de trazabilidad e interés legítimo | ❔ Sin plazo definido (DAT-12) |
| Conductores o usuarios de flota | `fleet.vehicles`: `assigned_user_id`, `license_plate`, `rfid_tag` (V1:205-213) | N | Flota y carga de vehículos eléctricos | Contrato | ❔ |
| Titulares de cuentas bancarias | `bank_connections`, `bank_transactions`, `bank_sync_transactions`: `account_number`, `description` (V1:294-326). La glosa bancaria suele llevar el nombre o el RUT de la contraparte. | A | Conciliación | Contrato y obligación contable | Plazos contables y tributarios. ❔ |
| Cualquiera, dentro de documentos | `public.corporate_documents` (V1:429) y objetos en MinIO (`MinioStorageAdapter.java:31`); resumen de IA en `ai_summary` | depende | Gestión documental | Según el documento | ❔ |
| Cualquiera, en el vector store | Tabla `embeddings` que crea langchain4j (`PgVectorConfig.java:44-46`, perfil prod): texto de facturas con RUT de emisor y receptor (`DocumentIndexingService.java:54-64`) y fragmentos de documentos de conocimiento | N | RAG del asistente | Interés legítimo o contrato (para abogado) | Debe seguir la vida del dato de origen (hoy no lo hace: DAT-03) |
| Insights de IA | `public.ai_insights`, `ai_period_audit_*` (V1:259-274): texto generado que puede citar contrapartes | N | Asesoría | — | ❔ |
| Logs de aplicación | RUT, nombres y emails en logs INFO/ERROR (DAT-09) | N | Operación | Interés legítimo | Propuesta: 30 a 90 días. ❔ |

No verificado: **SII-ERP-B2B-SERVICE** no está en la rama `integracion` (`ls` en la raíz no lo muestra), así que su inventario queda fuera (DAT-NV4). Las tablas `public.users`, `roles` y `organizations` de V1 las borra V13: ya no existen.

---

## 3. Roles: responsable y encargado

**Propuesta técnica, para abogado**:

| Tratamiento | Responsable | Casrusil es | Evidencia |
|---|---|---|---|
| Datos de trabajadores, clientes, proveedores, leads, documentos y bancos de cada empresa cliente | La **empresa cliente** (decide fines y medios: liquida sueldos, factura, vende) | **Encargado**, porque trata los datos por cuenta de la empresa. Cada empresa es un tenant aislado: `company_id` en todas las tablas y `CompanyContext`. | `NoTenantFromRequestArchitectureTest`; `CompanyContext.requireCompanyId()` en `ConversationService.java:115` |
| Cuentas de usuario (`sso.users`), autenticación, logs de seguridad, facturación del propio servicio | **Casrusil** | Responsable | `AuthService`, `SsoUserManagementService` |
| Uso de datos de clientes para fines propios (por ejemplo, entrenar modelos o elaborar estadísticas entre empresas) | Hoy **no se observa** en el código | Si llegara a ocurrir, Casrusil pasaría a ser responsable de ese tratamiento y necesitaría su propia base de licitud | — |

**Subencargados que se ven en el código.** Según el art. 15 bis, cada uno necesita una autorización escrita del responsable:

| Subencargado | Qué recibe | Evidencia |
|---|---|---|
| **Google (API de Gemini)** | Prompts del asistente con datos de empresa y trabajadores; documentos PDF completos del DMS; contexto financiero diario | `GeminiConfig.java:39`, `GeminiApiClient.java:30`, `FinancialAdvisorScheduler.java:89-108` |
| **Proveedor SMTP**, por defecto `smtp.gmail.com` | Emails de invitación y bienvenida, y briefings con datos financieros | `application.properties:16`, `FinancialAdvisorScheduler.java:158` |
| **Hosting, base de datos y almacenamiento** | Todo | ❔ Aún no está definido en el repo (ver A5) |
| **SII** | Facturas, como destinatario legal | No es un encargado: es una comunicación a una autoridad por obligación legal |
| **Previred** | Archivo de cotizaciones, que lo sube la empresa | El sistema genera el archivo (`PayrollController.java:48`). Lo transmite la empresa, no Casrusil. |

El código usa `ai.openai.api-key` solo en un validador (`SecurityEnvironmentValidator.java:22`): **no hay ningún cliente de OpenAI en uso**.

**Qué contrato de encargo hace falta**, como contenido mínimo propuesto según el art. 15 bis (para abogado):
- Objeto, duración, finalidad y tipos de datos y de titulares (usar la tabla de la sección 2).
- Instrucciones documentadas y deber de confidencialidad del personal.
- Lista de subencargados y cómo se avisan los cambios.
- Medidas de seguridad.
- Asistencia al responsable para responder a los titulares y en caso de vulneraciones, con un plazo de aviso de Casrusil a la empresa.
- Devolución o supresión de los datos al terminar el contrato.
- Auditorías.
- Transferencias internacionales.

---

## 4. Transferencias internacionales

| Flujo | Datos que salen | Destino | Garantía hoy | Qué falta |
|---|---|---|---|---|
| Chat del asistente (`ConversationService.java:195-196`) | Mensajes del usuario y salidas de herramientas. `GetEmployeesSummaryTool.java:52-58` entrega **nombre, AFP, isapre y sueldo base de cada trabajador**. `SearchInvoicesTool.java:109-110` entrega nombre y RUT de las contrapartes. `GetFeesSummaryTool.java:73` entrega el nombre del emisor de honorarios. | API de Gemini de Google (`generativelanguage.googleapis.com`, cliente `GoogleAiGeminiChatModel`). Esta API **no permite elegir la región** de procesamiento. ❔ La región no está confirmada en la documentación del proveedor. | Ninguna en el repo | Contrato de procesamiento de datos con Google (DPA) y uso de un nivel de servicio en que los datos no se usen para mejorar el producto (❔ revisar los términos vigentes de la API). Alternativa: Vertex AI con región fija y DPA. Minimizar los datos que salen (DAT-05). |
| Análisis de documentos del DMS (`DmsServiceImpl.java:173`, `GeminiApiClient.java:91-103`) | **El PDF completo**, en base64 | Igual que arriba, con la clave de API en la URL (`?key=`, `GeminiApiClient.java:30`) | Ninguna | Lo mismo, más avisar al usuario antes de enviar el documento |
| Briefing diario (`FinancialAdvisorScheduler.java:49`, cron 08:00) | Razón social y contexto financiero del día de **cada empresa**, sin opt-in | Gemini; el resultado se envía por SMTP | Ninguna | Que sea opcional por empresa (DAT-11) |
| Auditoría del cierre (`AiIntegrationService.java:31-35`) | Discrepancias del cierre, que pueden incluir contrapartes | Gemini | Ninguna | Lo mismo |
| Correo (`application.properties:16`) | Emails y contenido | Proveedor SMTP (por defecto Gmail) | Ninguna | Proveedor con DPA |
| Embeddings | **Nada sale**: el modelo es local (`EmbeddingConfig.java:44`) | — | — | — |

Los arts. 27 y 28 exigen un país con nivel adecuado o garantías adecuadas. Si la Agencia no ha publicado una lista de países adecuados (❔ no se encontró una al 15-12-2026), la vía práctica serían cláusulas contractuales. **Para abogado.**

**Región de alojamiento**: no está definida en el repo (DAT-NV1). Propuesta: alojar la base de datos, MinIO y los respaldos en una sola región declarada en el contrato, y listar en la política de privacidad cada destino fuera de Chile.

---

## 5. Derechos de los titulares

Plazo de respuesta: 30 días corridos, prorrogables una vez por 30 días más (art. 11). Si Casrusil es encargado, la solicitud la responde la empresa cliente, y el producto tiene que darle las herramientas para hacerlo.

| Derecho | Estado actual, con evidencia | Qué falta (propuesta) |
|---|---|---|
| Acceso | Solo el trabajador vinculado a un usuario ve su ficha y sus liquidaciones (`/api/v1/payroll/employee/me`, `/employee/payslips`). Para contrapartes, leads y prestadores de honorarios no existe una vista "todo lo de este RUT". | `GET /api/v1/privacy/subjects/{rut}`, con rol ADMIN: reúne en un JSON o PDF lo que hay de ese RUT o email en todas las tablas de la sección 2, en el vector store y en los documentos. Pantalla "Privacidad > Solicitudes de titulares" con buscador por RUT o email. |
| Rectificación | Existe `PUT /payroll/employees/{id}` y `PUT /partners/{rut}/email`. No hay edición de leads (solo `PUT /leads/{id}/status`, `CrmController.java:48`). Las facturas no se pueden rectificar por diseño (se corrigen con notas de crédito). | Edición de leads y de socios (nombre). Documentar que los DTE se corrigen con notas de crédito y débito. |
| Supresión | **No existe**: no hay `DELETE` de empleados, leads, socios, honorarios ni documentos (`verificar-brechas.sh`, bloque DAT-02). Los usuarios solo se desactivan, y sus datos quedan (`SsoUserController.java:73`, `SsoUserManagementService.java:153-164`). El vector store no tiene ninguna llamada de borrado (`embeddingStore.remove` no aparece). | `POST /api/v1/privacy/subjects/{rut}/erase`: suprime o seudonimiza donde no haya un deber legal de conservar (leads, usuarios dados de baja, documentos, vector store) y **bloquea** donde sí lo haya (facturas, liquidaciones). Borrado en el vector store por metadato `invoiceId` o `source`. |
| Oposición | No existe | Un indicador `opposition` por titular que lo excluya del CRM, del briefing y de la IA |
| Portabilidad | No existe (`verificar-brechas.sh` DAT-03: SIN COINCIDENCIAS) | Exportación en un formato estructurado (JSON o CSV) desde el mismo endpoint de acceso |
| Bloqueo | No existe | Campo `blocked_at` en las entidades con titular: no se muestra ni se usa (incluidas las herramientas de IA), pero se conserva mientras dure la obligación legal |
| Registro de solicitudes | No existe | Tabla `privacy_requests` (titular, derecho, fecha, plazo, estado, quién respondió) con alerta a los 20 días |

---

## 6. Seguridad exigida

| Medida | Estado, con evidencia | Brecha |
|---|---|---|
| Cifrado en tránsito: front ↔ back | El back no termina TLS; depende del proxy. Cookie de sesión httpOnly; `security.cookie.secure` es `false` por defecto (`application.properties:87`) y debe ser `true` en prod. | ❔ DAT-NV2: TLS y HSTS dependen de la infraestructura, que revisan A1 y A5 |
| Cifrado en tránsito: back ↔ Postgres | La URL JDBC no tiene `sslmode` (`application-prod.properties:3`) | DAT-07 |
| Cifrado en tránsito: back ↔ MinIO | `minio.url` tiene por defecto `http://` (`application.properties:130`) | DAT-07 |
| Cifrado en reposo: secretos | `.p12` y su contraseña con AES-GCM (`SecretCipher.java:66`, `CompanyCertificateService.java:148-149`) | La clave se deriva con SHA-256 de un texto (`SecretCipher.java:52`), sin KMS ni rotación: lo revisa A1 |
| Cifrado en reposo: datos personales | RUT, sueldos y datos de salud previsional en texto plano en Postgres. `sii_tokens.token` en texto plano (V1:888-892). | DAT-08 y DAT-NV3 (cifrado del disco o volumen) |
| Control de accesos | Por rol y empresa; remuneraciones solo para ADMIN y HR (`PayrollController.java:22`) | Verificación completa en A1 |
| Registro de accesos (quién vio qué) | Solo hay auditoría de **escrituras** en facturas (`invoice_audit_log`, JaVers en `InvoiceAuditService` y `AccountingEntryRepository`). No se registra ninguna **lectura** de datos personales (DAT-04: SIN COINCIDENCIAS). | DAT-04 |
| Anonimización o seudonimización | No existe (DAT-05: SIN COINCIDENCIAS, salvo la purga de eventos de energía) | DAT-05 y DAT-06 |
| Minimización hacia la IA | Se envían nombres y RUT aunque la pregunta sea agregada | DAT-05 |
| Respaldos | No hay procedimiento de respaldo ni de restauración en el repo | ❔ DAT-NV1 (A5); DAT-12 para el borrado en los respaldos |
| Logs | RUT, nombres y emails en logs (DAT-09) | DAT-09 |

---

## 7. Brechas (vulneraciones de seguridad)

| Capacidad | Estado | Evidencia |
|---|---|---|
| Detección | Hay rate limit de login (`RateLimitFilter.java`, `application.properties:91-92`). No hay alertas por accesos anómalos, por exportaciones masivas ni por lecturas fuera de lo habitual. | `verificar-brechas.sh` DAT-08: SIN COINCIDENCIAS de incident, breach o vulneraci en el código y en SECURITY.md |
| Registro | No existe un registro de incidentes | Igual que arriba |
| Notificación | No hay un procedimiento escrito para avisar a la empresa cliente (responsable), a la Agencia (art. 14 sexies) ni, si aplica, al CSIRT (Ley 21.663, art. 9: 3 h, 72 h y 15 días) | SECURITY.md solo trata de rotación de secretos |
| Capacidad forense | Sin registro de accesos (DAT-04) no se puede responder "qué datos y de quién se vieron" | DAT-04 |

Ver DAT-06.

---

## 8. Documentos que faltan

| Documento | Estado | Para qué |
|---|---|---|
| Política de privacidad | No existe (DAT-09: no aparece en el front) | Deber de información a los titulares de los que Casrusil es responsable (usuarios). Plantilla para que la empresa cliente informe a sus trabajadores. |
| Términos de servicio | No existe | Relación con la empresa cliente |
| Contrato de encargo (DPA) con cada empresa cliente | No existe | Art. 15 bis (DAT-01) |
| DPA con subencargados (Google, SMTP, hosting) | No existe en el repo | DAT-02 |
| Registro de actividades de tratamiento | No existe. **La sección 2 de este informe sirve de borrador.** | Demostrar el cumplimiento |
| Procedimiento de respuesta a titulares | No existe | Art. 11 |
| Procedimiento de vulneraciones | No existe | Art. 14 sexies y Ley 21.663 art. 9 |
| Política de conservación y supresión | No existe | DAT-12 |
| Delegado de protección de datos | No designado | ❔ Según fuentes secundarias es voluntario, como parte del modelo de prevención de infracciones; no se pudo leer el artículo en la fuente oficial. Recomendación técnica: nombrar a un responsable interno aunque no sea obligatorio (DAT-16). |

---

## 9. Tabla de brechas

Formato: requisito · estado actual con evidencia · qué falta · severidad. Debajo de la tabla va el detalle de cada hallazgo, con pasos para reproducirlo y la prueba que demostrará la corrección.

| ID | Requisito | Estado actual (evidencia) | Qué falta | Sev. |
|---|---|---|---|---|
| DAT-01 | Contrato de encargo y política de privacidad (art. 15 bis; deber de información) | No existen; no hay ningún aviso en el front | Contrato de encargo tipo, política de privacidad y términos, firmados o aceptados antes del primer cliente | **P0** |
| DAT-02 | Transferencia internacional con garantías (arts. 27-28) y subencargados autorizados (art. 15 bis) | Datos de trabajadores y PDFs completos a la API de Gemini sin DPA (`GetEmployeesSummaryTool.java:52-58`, `GeminiApiClient.java:91-103`) | DPA con Google y un nivel de servicio sin uso de datos para mejorar el producto, o Vertex AI con región fija; aviso a los clientes | **P0** |
| DAT-03 | Supresión y bloqueo (art. 11 y siguientes) | No hay `DELETE` ni bloqueo de titulares; el vector store no borra nada | Endpoint de supresión y bloqueo y borrado en el vector store | P1 |
| DAT-04 | Registro de accesos a datos personales (seguridad, trazabilidad) | Solo se registran escrituras de facturas | Registro de lecturas de empleados, liquidaciones, exportaciones Previred y LRE, y salidas de IA | P1 |
| DAT-05 | Minimización hacia la IA | Nombres, RUT y salud previsional van al modelo aunque la pregunta sea agregada | Seudonimizar en las herramientas (iniciales o id interno) y no enviar isapre ni AFP salvo que se pida | P1 |
| DAT-06 | Procedimiento y capacidad para detectar, registrar y notificar vulneraciones (art. 14 sexies) | No existe | Runbook, registro de incidentes y alertas mínimas | P1 |
| DAT-07 | Cifrado en tránsito interno | JDBC sin `sslmode`; MinIO con `http` por defecto | `sslmode=verify-full` y MinIO con https en prod, comprobados al arrancar | P1 |
| DAT-08 | Protección reforzada de datos posiblemente sensibles (salud previsional) | Texto plano; los mismos roles que el resto de payroll | Calificación legal; si son sensibles, cifrado a nivel de columna y registro de acceso | P1 |
| DAT-09 | Datos personales fuera de los logs | RUT y nombres en INFO; emails en ERROR | Enmascarar (RUT `12.***.***-K`, email `a***@dominio`) | P2 |
| DAT-10 | Acceso y portabilidad | Solo el portal del trabajador | Endpoint y pantalla de acceso y exportación por titular | P2 |
| DAT-11 | Licitud y opt-in del briefing diario con IA | Corre a las 08:00 para todas las empresas | Opt-in por empresa | P2 |
| DAT-12 | Plazos de conservación | No hay ninguna purga de datos personales | Política de conservación más un job de purga o seudonimización; respaldos con plazo | P2 |
| DAT-13 | Oposición | No existe | Indicador de oposición por titular | P2 |
| DAT-14 | Registro de solicitudes de titulares con plazo de 30 días | No existe | Tabla `privacy_requests` con alerta de vencimiento | P2 |
| DAT-15 | Ley 21.663 | No hay evaluación ni preparación | Evaluación legal; si aplica, notificación al CSIRT en 3 h, 72 h y 15 días | P2 |
| DAT-16 | Gobierno: delegado o responsable interno | No hay | Designar a un responsable interno | P3 |
| DAT-17 | Correo con un proveedor con DPA | Por defecto `smtp.gmail.com` | Proveedor transaccional con DPA | P3 |

### Detalle

#### DAT-01 · P0 · Sin contrato de encargo, política de privacidad ni términos de servicio
- **Archivo:línea**: no aplica (es una ausencia). `verificar-brechas.sh`, bloque DAT-09: no hay ninguna política ni términos en `SII-ERP-AI-FRONT/src`.
- **Reproducir**: `grep -rli "política de privacidad\|términos" SII-ERP-AI-FRONT/src` no devuelve nada. Revisar las pantallas de registro e invitación: no hay ningún aviso ni casilla de aceptación.
- **Impacto**: Casrusil trataría como encargado los datos de trabajadores y de terceros de cada cliente sin el contrato que exige el art. 15 bis, y a sus propios usuarios sin informarles. Hoy ya rige el deber de información de la Ley 19.628 vigente (❔ artículo por confirmar en bcn.cl). Desde el 15-10-2027 aplica el régimen de infracciones de los arts. 34 bis y 34 ter.
- **Arreglo**: lo redacta un abogado (contrato tipo, política y términos). En el producto: aceptación versionada de los términos y del contrato de encargo al registrar una empresa (tabla `legal_acceptances`: company_id, user_id, documento, versión, fecha, IP), y enlaces en el login y en el pie de página.
- **Prueba**: una E2E que registre una empresa y verifique que no se puede continuar sin aceptar, y que la aceptación queda guardada con su versión.

#### DAT-02 · P0 · Datos de trabajadores y documentos completos a la API de Gemini sin garantías
- **Archivo:línea**:
  - Herramienta de empleados: `GetEmployeesSummaryTool.java:52-58` (name, afp, health, baseSalary).
  - Facturas: `SearchInvoicesTool.java:109-110`.
  - Honorarios: `GetFeesSummaryTool.java:73`.
  - Modelo: `GeminiConfig.java:39`.
  - Documentos: `GeminiApiClient.java:30` y `:91-103`, `DmsServiceImpl.java:173`.
  - Briefing: `FinancialAdvisorScheduler.java:89-108`.
- **Reproducir**:
  1. En una pila local con `GEMINI_API_KEY` de prueba y datos sintéticos, entrar como HR y preguntarle al asistente "¿cuántos empleados tengo?".
  2. Con un proxy o un log de depuración de langchain4j, ver que la salida de `get_employees_summary` (nombres, AFP e isapre sintéticos) viaja en la solicitud a `generativelanguage.googleapis.com`.
  3. Sin red, basta con `verificar-brechas.sh`, bloque DAT-01.
- **Impacto**: transferencia internacional de datos de trabajadores, posiblemente sensibles (isapre), y de documentos completos a un tercero, sin DPA, sin región declarada, sin aviso a la empresa cliente ni a los titulares (arts. 15 bis, 27 y 28). La clave de API viaja en la URL, donde puede quedar en logs de proxies (lo revisa A1).
- **Arreglo**:
  1. **Contractual**: DPA con Google y un nivel de servicio en que los datos no se usen para mejorar el producto (❔ confirmar los términos vigentes); otra opción es Vertex AI con región fija.
  2. **Técnico**: seudonimizar en las herramientas (DAT-05); llevar la clave a la cabecera `x-goog-api-key`; un indicador por empresa "usar IA externa" que venga apagado hasta que la empresa acepte el anexo de subencargados.
- **Prueba**: un test de `GetEmployeesSummaryTool` que verifique que la salida no contiene `name` ni `health` (o que vengan seudonimizados). Un test de `GeminiApiClient` que verifique que la URL no contiene `key=`. Un test de que con el indicador apagado `ConversationService` no llama al modelo.

#### DAT-03 · P1 · Sin supresión ni bloqueo de titulares
- **Archivo:línea**:
  - El único `@DeleteMapping` en payroll es `EmployeeController.java:65`, que solo desvincula al usuario.
  - En crm, partners, fees, dms y ai_assistant no hay ninguno.
  - `SsoUserManagementService.java:153-164` solo desactiva la membresía.
  - El vector store no tiene ningún `remove`.
- **Reproducir**: `verificar-brechas.sh`, bloques DAT-02. En una pila local: `curl -X DELETE .../api/v1/crm/leads/{id}` responde 405 o 404.
- **Impacto**: no se puede atender en 30 días una solicitud de supresión (art. 11), ni bloquear lo que debe conservarse por ley. Los embeddings de una factura borrada o de un documento retirado siguen alimentando las respuestas de la IA.
- **Arreglo**: `POST /api/v1/privacy/subjects/{rut}/erase` (ADMIN), con una matriz por tabla de "suprimir / seudonimizar / bloquear por obligación legal". `DocumentIndexingService.removeBySource(companyId, source)` y `removeInvoice(invoiceId)` con `embeddingStore.removeAll(filter)`. Campo `blocked_at` en las entidades con titular.
- **Prueba**: una prueba de integración que cree un lead, una factura indexada y un documento de conocimiento con el mismo RUT sintético, llame a erase y verifique que el lead queda suprimido, la factura bloqueada (sin aparecer en las búsquedas ni en la IA) y `search()` sin resultados para ese RUT.

#### DAT-04 · P1 · No se registra quién ve datos personales
- **Archivo:línea**: la auditoría existe solo para escrituras de facturas (`invoicing.invoice_audit_log`, V1:246-255; JaVers en `InvoiceAuditService`). Las lecturas de `GET /payroll/employees`, `/payroll/payslips`, `POST /previred/export` y `POST /lre/export` (`PayrollController.java:48, 70, 95, 101`) no dejan rastro.
- **Reproducir**: `verificar-brechas.sh` DAT-04: SIN COINCIDENCIAS.
- **Impacto**: ante una vulneración no se puede saber qué datos de qué titulares se vieron ni quién los exportó, y ese es el insumo que hace falta para notificar (art. 14 sexies).
- **Arreglo**: una anotación `@PersonalDataAccess(categoria)` con un aspecto que escriba en una tabla `personal_data_access_log` (usuario, empresa, endpoint, categoría, cantidad de registros, momento), solo agregando, con una retención propuesta de 1 a 2 años (❔). También aplicarla a las herramientas de IA.
- **Prueba**: un test que llame `GET /payroll/employees` como HR y verifique que hay una fila con el usuario, la categoría `REMUNERACIONES` y la cantidad.

#### DAT-05 · P1 · No se minimiza lo que se envía a la IA
- **Archivo:línea**: `GetEmployeesSummaryTool.java:54-57`, `SearchInvoicesTool.java:109-110`, `GetFeesSummaryTool.java:73`; indexación con RUT en `DocumentIndexingService.java:54-64`.
- **Reproducir**: `verificar-brechas.sh` DAT-01.
- **Impacto**: se envía más de lo necesario al tercero; contradice el principio de proporcionalidad (❔ artículo exacto, para abogado).
- **Arreglo**: que las herramientas devuelvan agregados por defecto y un id interno en vez del nombre; que el back reemplace el id por el nombre en la respuesta final antes de mostrarla. Quitar `health` y `afp` por trabajador salvo que la pregunta lo pida explícitamente.
- **Prueba**: un test de cada herramienta que verifique la ausencia de RUT y nombres en su salida.

#### DAT-06 · P1 · Sin procedimiento ni capacidad para manejar vulneraciones
- **Archivo:línea**: ausencia. `SECURITY.md` solo trata de secretos. Lo único que se detecta es el rate limit de login (`RateLimitFilter.java`).
- **Reproducir**: `verificar-brechas.sh` DAT-08.
- **Impacto**: no se podría reportar "sin dilaciones indebidas" (art. 14 sexies) ni, si aplica, cumplir los plazos de 3 h, 72 h y 15 días de la Ley 21.663 (art. 9).
- **Arreglo**:
  - `coordinacion/produccion/RUNBOOK-VULNERACIONES.md`: roles, matriz de severidad, plantillas de aviso a la empresa cliente, a la Agencia y al CSIRT, y plazos.
  - Tabla `security_incidents`.
  - Alertas sobre `personal_data_access_log` (exportaciones masivas, lecturas fuera de horario o de otro país).
- **Prueba**: un simulacro documentado (tabletop) con tiempos medidos, y un test de la alerta de exportación masiva.

#### DAT-07 · P1 · Tráfico interno sin TLS obligatorio
- **Archivo:línea**: `application-prod.properties:3` (sin `sslmode`), `application.properties:130` (`http://localhost:9000` por defecto).
- **Reproducir**: `verificar-brechas.sh` DAT-10.
- **Impacto**: si la base de datos o MinIO quedan en otra máquina o en un servicio gestionado, los datos personales viajan sin cifrar dentro de la red.
- **Arreglo**: `?sslmode=verify-full&sslrootcert=...` en prod, y que `SecurityEnvironmentValidator` falle en prod si `minio.url` empieza con `http://` o si la URL JDBC no trae `sslmode=verify`.
- **Prueba**: un test de `SecurityEnvironmentValidator` con el perfil prod y una URL sin `sslmode` que verifique que el arranque falla.

#### DAT-08 · P1 · Salud previsional sin protección reforzada
- **Archivo:línea**: `pay_employees.health_system`, `health_percentage` (V1:731-732), `isapre_plan_uf` (V9:159); `pay_payslips.health_*` (V1:754, V9:172).
- **Reproducir**: `inventario-columnas.sh`.
- **Impacto**: si un abogado los califica como datos de salud (art. 16), requieren un estándar de protección mayor. Hoy están en texto plano y se envían a la IA (DAT-02).
- **Arreglo**: primero la calificación legal. Si son sensibles: cifrado de columna con `SecretCipher` (o pgcrypto con la clave fuera de la base), excluirlos de la IA y registrar su acceso (DAT-04).
- **Prueba**: un test de repositorio que verifique que el valor guardado en la base no es legible y que se lee bien a través de la entidad.

#### DAT-09 · P2 · Datos personales en logs
- **Archivo:línea**:
  - `InvoiceImportController.java:256, 261, 283` (nombre y RUT de contrapartes en INFO y ERROR).
  - `EmailService.java:35, 46, 64, 72, 86` (destinatario).
  - `AuthService.java:60` (RUT de la empresa, que puede ser de una persona natural).
  - `FinancialAdvisorScheduler.java:158` (email).
- **Reproducir**: `verificar-brechas.sh` DAT-06.
- **Impacto**: datos personales en logs que se conservan sin plazo, se copian a otros sistemas y quedan fuera de la supresión.
- **Arreglo**: una utilidad `Pii.mask(rut|email)` y bajar esos logs a DEBUG o enmascararlos.
- **Prueba**: un test con un appender en memoria que importe un RCV sintético y verifique que ningún log contiene un RUT completo.

#### DAT-10 · P2 · Sin acceso ni portabilidad por titular
- **Archivo:línea**: solo existe `EmployeeController.java:71` (`/employee/me`) y `PayrollController.java:116`.
- **Reproducir**: `verificar-brechas.sh` DAT-03.
- **Impacto**: la empresa cliente no tiene cómo responder en 30 días a una solicitud de acceso de un tercero.
- **Arreglo**: `GET /api/v1/privacy/subjects/{rut}` con salida JSON o CSV, y una pantalla en "Configuración > Privacidad".
- **Prueba**: una prueba de integración con un RUT sintético presente en empleados, facturas y leads que verifique que la exportación contiene las tres fuentes, y nada de otra empresa con el mismo RUT.

#### DAT-11 · P2 · El briefing diario con IA se envía sin opt-in
- **Archivo:línea**: `FinancialAdvisorScheduler.java:49` (cron 08:00), `:89-108` (prompt con datos de la empresa), `:158` (email).
- **Reproducir**: leer el scheduler: recorre todas las empresas activas.
- **Impacto**: envía datos de cada empresa a la IA y al correo sin que la empresa lo haya pedido.
- **Arreglo**: una preferencia `ai.dailyBriefing.enabled` por empresa, apagada por defecto.
- **Prueba**: un test de que el scheduler omite las empresas que no han activado la preferencia.

#### DAT-12 · P2 · Sin plazos de conservación ni purga
- **Archivo:línea**: la única purga es la de eventos de energía (`SecurityEventService.java:127`). No hay ninguna para leads, usuarios dados de baja, invitaciones vencidas (`sso.user_invitations`), `ai_insights` ni embeddings.
- **Reproducir**: `verificar-brechas.sh` DAT-05.
- **Impacto**: los datos se conservan sin límite, contra el principio de temporalidad (❔ artículo, para abogado).
- **Arreglo**: una política de conservación (con abogado) y `RetentionJob` semanal con un plazo configurable por categoría. Documentar el plazo de los respaldos.
- **Prueba**: un test del job con un reloj fijo: un lead de más de 24 meses se suprime y uno reciente queda.

#### DAT-13 · P2 · Sin derecho de oposición
- **Arreglo**: campo `opposition_at` en leads y socios, que los excluya del CRM, de la IA y de las campañas.
- **Prueba**: un test de que un lead con oposición no aparece en `GET /crm/leads` y no llega a las herramientas de IA.

#### DAT-14 · P2 · Sin registro de solicitudes de titulares
- **Arreglo**: tabla `privacy_requests` y un aviso en el dashboard cuando faltan 10 días para vencer los 30 días corridos.
- **Prueba**: un test con un reloj fijo de que una solicitud abierta hace 21 días aparece como "por vencer".

#### DAT-15 · P2 · Ley 21.663 sin evaluar
- **Hecho**: el art. 4 menciona "servicios digitales y servicios de tecnología de la información gestionados por terceros" entre los servicios esenciales. Casrusil es un SaaS que gestiona información de terceros.
- **Requiere confirmación de un profesional**: si un ERP para pymes cae en esa categoría según el reglamento y las resoluciones de la ANCI, y si a Casrusil le aplica solo el art. 7 (deberes generales) o también el art. 9 (notificación).
- **Si aplica**:
  - Medidas permanentes de prevención, reporte y resolución.
  - Notificación al CSIRT Nacional: 3 h, 72 h y 15 días.
  - Y, solo si se le calificara como OIV (poco probable, ❔), sistema de gestión de seguridad de la información, planes de continuidad y delegado de ciberseguridad (art. 8).
- **Arreglo técnico, útil en cualquier caso**: el mismo runbook de DAT-06 con los plazos de la Ley 21.663.

#### DAT-16 · P3 · Sin delegado ni responsable interno de datos
- **Arreglo**: designar a una persona responsable. ❔ El abogado debe confirmar si conviene el modelo de prevención de infracciones con delegado que contempla la Ley 21.719.

#### DAT-17 · P3 · Correo por Gmail como valor por defecto
- **Archivo:línea**: `application.properties:16`.
- **Arreglo**: un proveedor transaccional con DPA y región declarada, sin valor por defecto en prod.
- **Prueba**: que `SecurityEnvironmentValidator` exija `MAIL_HOST` en prod.

### No verificado

- **DAT-NV1** ❔ Región de alojamiento, base de datos gestionada, respaldos y su cifrado. Motivo: no hay infraestructura de producción definida en el repo. Le corresponde a A5.
- **DAT-NV2** ❔ TLS público, HSTS y cookies `Secure`. Motivo: dependen del proxy y del despliegue. Le corresponde a A1.
- **DAT-NV3** ❔ Cifrado del disco o volumen de Postgres y MinIO. Motivo: es infraestructura.
- **DAT-NV4** ❔ SII-ERP-B2B-SERVICE. Motivo: no está en la rama `integracion`, así que no se pudo inventariar.

---

## 10. Orden propuesto

1. **Antes del primer cliente (P0)**:
   - El abogado redacta el contrato de encargo, la política de privacidad y los términos.
   - En código: aceptación versionada; IA externa apagada por empresa hasta aceptar el anexo de subencargados; clave de Gemini en la cabecera.
   - DPA con Google, o migración a Vertex AI con región fija.
2. **Antes de salir (P1)**: registro de accesos (DAT-04), seudonimización hacia la IA (DAT-05), supresión y bloqueo con borrado en el vector store (DAT-03), TLS interno obligatorio (DAT-07), runbook de vulneraciones (DAT-06) y la calificación legal de la salud previsional (DAT-08).
3. **Primeras semanas (P2)**: logs, acceso y portabilidad, opt-in del briefing, conservación, oposición, registro de solicitudes y evaluación de la Ley 21.663.
4. **Hito legal**: todo lo anterior operando antes del **15-10-2027**, cuando rige la Ley 21.719.

## Informe — A2 — rama docs/audit-v8-datos
**Commits**: ver el PR
**PR**: ver la descripción → integracion
### Hecho (verificado)
- Diagnóstico de datos personales — `coordinacion/produccion/DATOS.md` — fechas de las leyes 21.719, 21.855 y 21.663 leídas en los PDF del Diario Oficial. Código leído en `integracion@5ebb1b5`.
- Scripts de evidencia — `coordinacion/produccion/datos/scripts/{inventario-columnas,verificar-brechas}.sh` — ejecutados en la rama, con la salida citada arriba.
### Contratos API expuestos o consumidos
- Ninguno (solo lectura). Los endpoints de la sección 5 son propuestas.
### Gates
- No aplica: no hay cambios de código (solo documentos y scripts de shell de solo lectura).
### Contradicciones doc ↔ código
- `SECURITY.md` §Buenas prácticas punto 4 menciona "Gemini/OpenAI", pero el código no usa ningún cliente de OpenAI (solo `SecurityEnvironmentValidator.java:22` lee la clave).
- `PgVectorConfig.java:19-20` dice que el store usa pgvector solo en prod; en los demás perfiles queda en memoria. Esto es correcto, pero significa que staging no prueba el aislamiento real en pgvector.
### Pendiente / a medias
- Montos de las multas, infracciones gravísimas, artículos del delegado o modelo de prevención y disposiciones transitorias de la Ley 21.719: el PDF extraído se corta en el art. 34 ter. Siguiente paso: leer el texto refundido en bcn.cl con un navegador.
- Texto vigente de la Ley 19.628 en bcn.cl: la página no cargó. Siguiente paso: lo mismo.
### Necesito de otros agentes
- A1: DAT-NV2 (TLS, HSTS, cookies); clave de Gemini en la URL (`GeminiApiClient.java:30`); clave de `SecretCipher` sin KMS.
- A5: DAT-NV1 y DAT-NV3 (región, respaldos, cifrado de volúmenes).
### Riesgos/IDs cerrados
- Ninguno cerrado: Fase A es solo lectura.
