# A3 — Certificación SII y facturación electrónica (ronda v8, Fase A)

**Rama**: `docs/audit-v8-sii` desde `origin/integracion` @ `5ebb1b5` · **Fecha**: 2026-12-15 · **Tipo**: solo lectura del código.
Scripts y pruebas en `coordinacion/produccion/sii/scripts/`; salidas en `scripts/resultados/`.

## Resumen

**Conclusión**: hoy el sistema **no puede certificarse ante el SII** ni enviar un solo DTE en ninguno de los dos ambientes. Lo que ya está bien hecho es la generación del XML de los tipos 33, 34, 39, 41, 52, 56 y 61, que valida contra los XSD oficiales, la firma XMLDSig y la asignación concurrente de folios. Lo que falta son tres cosas:

1. **Bloqueo inmediato**: el cliente de autenticación no entiende la respuesta real del SII (semilla y token llegan escapados), así que nunca obtiene token (SII-01). Además, el timbre (TED) queda inválido cuando un nombre lleva apóstrofo, comillas o caracteres tipográficos (SII-06).
2. **Etapas de certificación sin soporte**: falta el sobre con varios DTE y la referencia `SET` del set de pruebas, los libros de compras y ventas, el intercambio (RespuestaDTE, EnvioRecibos, envío del XML al receptor), la copia cedible en la representación impresa y el envío de boletas.
3. **Operación correcta después de certificar**: el estado EPR se toma como "aceptado", la consulta de estado del DTE usa un formato de fecha equivocado, el RCV es un cliente simulado, la vigencia de 6 meses del CAF no se aplica y la resolución del SII es global en vez de ser por empresa.

| Severidad | Cantidad | IDs |
|---|---|---|
| **P0** bloquea producción | 9 | SII-01, SII-06, SII-07, SII-08, SII-09, SII-14, SII-16, SII-17, SII-21 |
| **P1** corregir antes de salir | 8 | SII-03, SII-04, SII-05, SII-11, SII-13, SII-15, SII-18, SII-22 |
| **P2** primeras semanas | 4 | SII-10, SII-12, SII-19, SII-20 |
| **P3** mejora | 1 | SII-23 |
| ❔ no verificado | 5 | SII-24, SII-25, SII-26, SII-27, SII-28 |

**Lo que está bien (verificado)**

- Hay XML de los DTE 33, 34, 39, 41, 52, 56 y 61 y valida contra `DTE_v10.xsd`, `EnvioDTE_v10.xsd` y `EnvioBOLETA_v11.xsd`. Lo cubren `DteXsdValidationTest` y `DteTiposReferenciaXsdTest`: 25 pruebas existentes en verde en local, en `resultados/pruebas-existentes.txt`.
- La firma XMLDSig es enveloped, RSA-SHA1 y C14N inclusiva, con KeyValue seguido de X509Data. Se firman dos veces (DTE y sobre) y ambas firmas validan (`DteEmissionChainTest`).
- Folios sin duplicados con 8 emisiones concurrentes (bloqueo `PESSIMISTIC_WRITE`, `FolioAllocationService.java:41`). Cuando el CAF se agota, la emisión devuelve vacío y no reutiliza folios. La idempotencia por `Idempotency-Key` hace que el doble clic no consuma un segundo folio. Todo esto lo cubren `FolioConcurrencyTest` y `DteEmissionIntegrationTest` con Postgres real (Testcontainers). No se pudieron correr en local porque no hay Docker, pero el job "Backend (JDK 21 + Testcontainers)" está en verde en la [CI de 5ebb1b5](https://github.com/iacastillo90/casrusil/actions/runs/49473842435).
- El CAF real (issue #39) se acepta con `RSASK` hermano de `CAF` y la llave en PKCS#1. El código rechaza un CAF de otro RUT (`CafController`) y bloquea XXE en el parser del CAF (`CafParser.java:130-135`).
- El upload codifica en ISO-8859-1 (`SiiUploadClient.java:170`) y traduce los códigos STATUS 0 a 9 del manual de upload.
- Los ambientes se separan por configuración: certificación (maullin) por defecto, y producción exige URL explícitas sin valores por defecto (`application-prod.properties:29-44`).

## Proceso de certificación del SII y cobertura actual

Fuente: [sii.cl › Proceso de certificación](https://www.sii.cl/factura_electronica/factura_mercado/proceso_certificacion.htm) (consultada 2026-12-15). Las etapas son 1) set de pruebas, 2) simulación, 3) intercambio de información, 4) muestras de impresión, 5) declaración de cumplimiento y 6) registro como emisor. El SII da de baja del ambiente de certificación a quien pasa 6 meses sin actividad.

| Etapa | Qué exige (fuente) | Cobertura hoy | Falta |
|---|---|---|---|
| 0. Postulación | Representante legal postula; certificado digital del usuario autorizado; CAF de certificación | Fuera del código. Carga de certificado (.p12) y de CAF: ✅ | Trámite de Ivan o de cada empresa en sii.cl (no es código) |
| 1. Set de pruebas | Un DTE por caso; 1.ª referencia `SET` + `CASO xxxx-x`; el set final en **un mismo envío y en el mismo orden**; libro de ventas (IEV) y de compras (IEC) con tipo ESPECIAL, envío TOTAL y folio de notificación 1 y 2 ([inst_set_pruebas.pdf](https://www.sii.cl/factura_electronica/inst_set_pruebas.pdf)) | XML por tipo ✅; envío ❌ (SII-01); referencia SET ❌ (SII-07); un DTE por sobre ❌ (SII-09); libros ❌ (SII-14); descuentos ❔ (SII-18) | SII-01, 06, 07, 09, 14, 18 |
| 2. Simulación | Emitir documentos "reales" de la operación en certificación | Igual que la etapa 1 | Lo mismo que la etapa 1 |
| 3. Intercambio | Recibir un EnvioDTE, responder con acuse de recepción del envío, resultado de la revisión comercial y recibo de mercaderías; enviar el XML al receptor | ❌ Nada de esto existe (`chequeos-estaticos.txt`: 0 archivos con RespuestaDTE/EnvioRecibos) | SII-16, SII-21 |
| 4. Muestras impresas | PDF de cada documento del set y de la simulación, con copia **CEDIBLE**, acuse de recibo (Ley 19.983), oficina del SII y "Res. N° de AAAA" ([manual v3.0, 2013](https://www.sii.cl/factura_electronica/manual_muestras_impresas.pdf)) | PDF con PDF417 en tamaño válido ✅; leyendas "Timbre Electrónico SII", "Res." y "Verifique documento" ✅ | SII-17 |
| 5. Declaración | Formulario del representante legal en sii.cl | No es código | — |
| Boleta (certificación aparte) | Set propio pedido en www4.sii.cl/certBolElectDteInternet; envío por **servicio REST propio con token propio**, TLS 1.2 o más, hasta 500 boletas por envío ([guía de certificación de boletas](https://www.sii.cl/factura_electronica/guia_emitir_boleta_servicio.htm); [instructivo del 28/10/2021](https://www.sii.cl/factura_electronica/factura_mercado/Instructivo_Emision_Boleta_Elect.pdf)) | XML y sobre EnvioBOLETA ✅; envío ❌ 501 (SII-08) | SII-08, SII-24 |

### Tipos de DTE

| Tipo | Generación + TED + firma | Envío | Estado | Representación impresa |
|---|---|---|---|---|
| 33 Factura | ✅ (TED ❌ con ciertos caracteres, SII-06) | ❌ SII-01, SII-09 | ❌ SII-04, SII-05 | ⚠️ sin cedible (SII-17) |
| 34 Exenta | ✅ | ❌ ídem | ❌ ídem | ⚠️ ídem |
| 39 / 41 Boleta | ✅ | ❌ 501 (SII-08) | ❌ | ⚠️ sin sitio de consulta (SII-17) |
| 52 Guía | ✅ | ❌ | ❌ | ⚠️ sin "CEDIBLE CON SU FACTURA" |
| 56 / 61 Notas | ✅ (referencia SET ❌, SII-07) | ❌ | ❌ | ✅ (no llevan cedible) |
| 43, 46 | ❌ no emitibles (`DteEmissionCommandValidator.java:34-41`) | — | — | — |
| 110, 111, 112 Exportación | ❌ 501 (`DteEmissionCommandValidator.java:51`) | — | — | — |

Se certifican solo los tipos que la empresa postula. 43, 46 y exportación no son necesarios salvo que algún cliente los use (SII-22).

## Hallazgos

Cada prueba de reproducción afirma el comportamiento **correcto**: hoy está en rojo y debe quedar en verde con el arreglo. Para correrlas: `coordinacion/produccion/sii/scripts/run-a3-tests.sh`. El script copia las pruebas a `src/test`, las ejecuta y las retira. Salida: `resultados/pruebas-reproduccion.txt` (12 casos: 10 en rojo y 2 controles en verde).

### SII-01 · P0 · La autenticación nunca obtiene semilla ni token con la respuesta real del SII
- **Dónde**: `integration_sii/infrastructure/adapter/out/soap/SiiAuthSoapClient.java:60`, `:95`, `:102-108`.
- **Hecho**: según el [manual de Autenticación automática](https://www.sii.cl/servicios_online/docs/autenticacion.pdf) (5.2.3.1), `getSeedReturn` y `getTokenReturn` traen el XML `SII:RESPUESTA` **escapado** (`&lt;SEMILLA&gt;`). El cliente busca `<SEMILLA>` y `<TOKEN>` literales y no revisa `ESTADO`. La prueba existente (`SiiAuthSoapClientTest`) usa una respuesta inventada sin escapar. Lo corrobora el comentario en `SiiDteQueryResult.java:9-16`: lo único que se observó contra maullin fue `TOKEN NO EXISTE`.
- **Reproducir**: `A3AuthSeedRealFormatTest` (2 casos en rojo: `Error getting seed from SII` y `Error getting token from SII`).
- **Impacto**: sin token no hay upload, consulta de estado ni RCV. Ningún DTE llega al SII.
- **Arreglo**: desescapar `get*Return`, parsearlo con un parser seguro (sin DTD), exigir `ESTADO=00` y mapear los demás estados a errores claros. Reemplazar la respuesta inventada de la prueba existente por la del manual.
- **Prueba de cierre**: `A3AuthSeedRealFormatTest` en verde.

### SII-06 · P0 · El TED queda inválido si un texto del timbre lleva `'`, `"` o caracteres fuera de ISO-8859-1
- **Dónde**: `infrastructure/crypto/TedGenerator.java:64,66` (escapa con `&apos;` y `&quot;`), `:87` (`getBytes(ISO_8859_1)` convierte “ ” – en `?`) y `infrastructure/crypto/XmlDsigSigner.java:227-243`, que re-serializa el DOM.
- **Hecho**: se firma un texto de `DD` y en el DTE final queda otro: `O'Higgins` en vez de `O&apos;Higgins`, y `&#8220;` en vez de `?`.
- **Reproducir**: `A3TedCaracteresTest`. El control "Asesoria simple" queda en verde. `Cafe O'Higgins`, `Pulgada 3" acero` y `Servicio “premium” – mensual` quedan en rojo: el FRMT no valida contra el DD del DTE firmado.
- **Impacto**: el SII y los receptores rechazan el timbre o lo consideran inválido. Nombres con apóstrofo (O'Higgins, D'Angelo) son comunes en Chile, y los textos pegados desde Word traen comillas tipográficas.
- **Arreglo**: normalizar a ISO-8859-1 los campos que van al TED (`RSR`, `IT1`) y a todo el DTE (reemplazar o rechazar caracteres fuera del juego). Construir `DD` con la misma serialización que tendrá en el documento (no escapar `'` ni `"` en contenido de texto). Agregar una verificación del FRMT dentro de la cadena de emisión.
- **Prueba de cierre**: los 4 casos de `A3TedCaracteresTest` en verde.

### SII-07 · P0 · Las notas de crédito y débito del set no se pueden emitir con la referencia `SET`
- **Dónde**: `domain/service/DteEmissionCommandValidator.java:178-180` exige `codRef` en todas las referencias de una nota.
- **Hecho**: el [instructivo del set](https://www.sii.cl/factura_electronica/inst_set_pruebas.pdf) pide como primera referencia `TpoDocRef=SET`, `RazonRef=CASO xxxx-x`, sin CodRef, y el resto desde la línea 2.
- **Reproducir**: `A3ReferenciaSetTest`. Responde 422 con `referencia 1: indica codRef`.
- **Impacto**: no se puede completar el set básico, que incluye notas.
- **Arreglo**: aceptar `SET` sin CodRef (solo en certificación, ver SII-15) y exigir CodRef en al menos una referencia a un documento. Permitir `SET` en la línea 1 de todos los tipos.
- **Prueba de cierre**: `A3ReferenciaSetTest` en verde.

### SII-08 · P0 · Las boletas 39 y 41 no se envían al SII
- **Dónde**: `domain/service/DteSenderService.java:92-96` responde 501.
- **Hecho**: el instructivo de boleta (28/10/2021) exige un servicio REST propio, con token propio (el de factura "no sirve"), TLS 1.2 o más y hasta 500 boletas por envío. La documentación técnica (OAS) está en `https://www4c.sii.cl/bolcoreinternetui/api/`, que no se pudo leer desde aquí.
- **Impacto**: el POS emite boletas (PR #109, B35) que nunca se informan al SII. Una empresa que vende a consumidores no puede operar legalmente con el sistema.
- **Arreglo**: implementar semilla y token de boleta, envío, consulta de estado de envío y de boleta según la OAS oficial, con hosts de certificación y producción por configuración. Pasar por la certificación de boleta (set propio de 5 envíos).
- **Prueba de cierre**: prueba de contrato contra un servidor simulado construido desde la OAS oficial, y un envío real al ambiente de **certificación** con el set asignado.

### SII-09 · P0 · Cada envío lleva un solo DTE, pero el set debe ir completo y en orden en un envío
- **Dónde**: `DteSenderService.java:118-119` (`List.of(` con un documento). El constructor `EnvioDteBuilder.wrap` sí acepta varios.
- **Impacto**: no se puede entregar el set. En producción, además, multiplica los uploads (un Track ID por documento).
- **Arreglo**: servicio de "lote de envío" que reúna N DTE ya timbrados de la misma empresa, en orden, en un solo `EnvioDTE`, con un solo Track ID registrado en cada documento.
- **Prueba de cierre**: prueba que arma un sobre con 3 DTE de tipos distintos, lo valida contra `EnvioDTE_v10.xsd`, comprueba las 4 firmas y verifica que `SubTotDTE` cuadra.

### SII-14 · P0 · No existen los libros de compras y ventas (IECV) ni el libro de guías
- **Evidencia**: `resultados/chequeos-estaticos.txt` muestra 0 archivos con `LibroCompraVenta` o `EnvioLibro`.
- **Hecho**: el instructivo del set pide el libro de ventas (tipo de operación VENTA, libro ESPECIAL, envío TOTAL, folio de notificación 1) y el de compras (folio 2), construidos con los documentos del set.
- **Arreglo**: generar `LibroCompraVenta` (y `LibroGuia` si se certifica la 52), con XSD oficial, firma y upload.
- **Prueba de cierre**: XML del libro generado desde los DTE de una prueba, validado contra el XSD oficial de `LibroCV`. Totales por tipo comparados con cálculo a mano.

### SII-16 · P0 (certificación) / P1 (operación) · El receptor solo recibe el PDF, no el XML del DTE
- **Dónde**: `invoicing/domain/service/InvoiceDispatchService.java:73-81` adjunta solo el PDF.
- **Hecho**: la etapa de intercambio exige enviar el `EnvioDTE` al correo de intercambio del receptor. Ese sobre lleva `RutReceptor` igual al receptor, no al SII.
- **Arreglo**: generar un sobre para el receptor (o reutilizar el del SII según el formato) y adjuntarlo como XML junto al PDF.
- **Prueba de cierre**: prueba del correo que verifica el adjunto `.xml`, válido contra `EnvioDTE_v10.xsd` y con `RutReceptor` igual al receptor.

### SII-17 · P0 (certificación) · La representación impresa no tiene copia CEDIBLE ni acuse de recibo, ni oficina del SII en el recuadro
- **Dónde**: `invoicing/infrastructure/pdf/InvoicePdfGenerator.java`, donde `cedible|acuse de recibo` aparece 0 veces.
- **Hecho**: el [manual de muestras impresas v3.0](https://www.sii.cl/factura_electronica/manual_muestras_impresas.pdf) exige:
  - copia CEDIBLE con el recuadro "Acuse de Recibo" (Nombre, RUT, Fecha, Recinto, Firma) y el texto de la Res. Ex. SII N° 51/2005 para 33, 34, 52 (con "CEDIBLE CON SU FACTURA"), 43 y 46;
  - la oficina del SII bajo el recuadro ("S.I.I. – SANTIAGO CENTRO");
  - el RUT con separador de miles.

  En boletas, además, la impresión debe indicar el sitio web donde consultarlas y ese sitio debe existir ([guía de boleta](https://www.sii.cl/factura_electronica/guia_emitir_boleta_servicio.htm)). Hoy dice "Verifique documento: www.sii.cl".
- **Impacto**: el SII rechaza las muestras impresas (etapa 4).
- **Arreglo**: segunda página CEDIBLE, oficina del SII por empresa (dato nuevo en el perfil) y, para boletas, una página pública de consulta.
- **Prueba de cierre**: prueba que extrae el texto del PDF (PDFBox) y busca "CEDIBLE", "Acuse de Recibo", el texto legal y "S.I.I. –". Revisión visual contra el manual antes de enviar las muestras.

### SII-21 · P0 (certificación) / P1 (operación) · No hay recepción de DTE de proveedores, respuestas de intercambio ni registro de aceptación o reclamo (Ley 19.983)
- **Evidencia**: 0 archivos con `RespuestaDTE`, `EnvioRecibos`, `RecepcionEnvio`, `ResultadoDTE`, `ingresarAceptacionReclamoDoc` o `listarEventosHistDoc`. `AcuseReciboAlertService` solo avisa del plazo de 8 días y usa la fecha de emisión porque "el ERP no guarda la fecha de recepción en el SII ni el acuse".
- **Hecho**: existe el [Web Service de Consulta y Registro de Aceptación/Reclamo](https://www.sii.cl/factura_electronica/Webservice_Registro_Reclamo_DTE_V1.2.pdf) (v1.2, 07/08/2017). Sus operaciones son `ingresarAceptacionReclamoDoc` (ACD, RCD, ERM, RFP, RFT), `listarEventosHistDoc`, `consultarDocDteCedible` y `consultarFechaRecepcionSii`. Certificación: `ws2.sii.cl/WSREGISTRORECLAMODTECERT/…`; producción: `ws1.sii.cl/WSREGISTRORECLAMODTE/…`.
- **Impacto**: sin esto no se aprueba la etapa 3. En operación, el cliente no puede reclamar a tiempo una factura recibida, que queda aceptada a los 8 días, y la alerta calcula el plazo con una fecha aproximada.
- **Arreglo**: casilla de recepción (correo o carga de archivos), validación del sobre recibido, generación de `RespuestaDTE` (recepción y resultado) y `EnvioRecibos`. Cliente del WS de registro para aceptar o reclamar y leer la fecha de recepción real.
- **Prueba de cierre**: pruebas con un EnvioDTE sintético recibido, con las respuestas validadas contra sus XSD oficiales (`RespuestaEnvioDTE`, `EnvioRecibos`). Prueba de contrato del WS contra su WSDL de certificación.

### SII-04 · P1 · El estado EPR ("Envío Procesado") se toma como DTE aceptado
- **Dónde**: `SiiDteStatusMapper.java:36-38` y `application.properties:122` (`sii.estado.aceptados=EPR,DOK`). En `DteStatusService.java:118-126`, como EPR ya mapea a ACEPTADO, nunca se consulta el estado del documento.
- **Hecho**: el [manual de estado de envío](https://www.sii.cl/factura_electronica/estado_envio.pdf) (v1.10) define EPR como "Envío Procesado". El detalle de aceptados, rechazados y reparos va aparte.
- **Reproducir**: `A3EstadoEnvioEprTest`. Un EPR con `RECHAZADOS=1` se marca `ACEPTADO`.
- **Impacto**: un DTE rechazado se ve aceptado y dispara `InvoiceSiiAcceptedEvent`, que genera el asiento contable.
- **Arreglo**: con EPR, leer `ACEPTADOS`, `RECHAZADOS` y `REPAROS` del cuerpo o consultar el DTE (`getEstDte`). Sacar EPR de la lista de aceptados.
- **Prueba de cierre**: `A3EstadoEnvioEprTest` en verde, más un caso con EPR y `ACEPTADOS=1` que sí resulta ACEPTADO.

### SII-05 · P1 · La consulta de estado del DTE envía la fecha en formato ISO
- **Dónde**: `SiiDteStatusSoapClient.java:105` envía `2026-11-17`.
- **Hecho**: el [manual de estado de DTE](https://www.sii.cl/servicios_online/docs/estado_dte.pdf) (tabla 3-2) pide `FechaEmisionDte` en formato DDMMAAAA. Sus estados son DOK, DNK, FAU, FNA, FAN, EMP, TMD, TMC, MMD, MMC, AND y ANC. La configuración solo conoce DOK y FAU.
- **Reproducir**: `A3QueryEstDteFechaTest` muestra "FechaEmisionDte enviada: 2026-11-17".
- **Arreglo**: formatear `ddMMyyyy`. Mapear DNK, FNA y FAN como no aceptados y los de nota de crédito o débito como información adicional.
- **Prueba de cierre**: `A3QueryEstDteFechaTest` en verde.

### SII-03 · P1 · La descarga del RCV es un cliente simulado
- **Dónde**: `SiiRcvSoapClient.java:37-53`. El comentario dice "For the purpose of this exercise, we'll simulate a request structure". Llama a una operación `getEstDteAv` con parámetros inventados en `…/consulfaliinternetws/reporte/`.
- **Impacto**: la sincronización de compras y ventas con el SII, que alimenta el F29, no funciona contra el SII real.
- **Arreglo**: implementar la descarga desde la fuente oficial del RCV (❔ falta identificar un servicio documentado por el SII para software de terceros; ver SII-27).
- **Prueba de cierre**: prueba de contrato con una respuesta capturada en certificación (datos sintéticos de la empresa de prueba).

### SII-11 · P1 · No se aplica la vigencia de 6 meses del CAF
- **Dónde**: `CafParser.java:111` lee `<FV>`, que el CAF del SII no trae (su `DA` tiene RE, RS, TD, RNG, FA, RSAPK e IDK). En `CafJpaRepository.java:22`, `fechaVencimiento is null` significa "vigente" para siempre.
- **Hecho**: la [Res. Ex. SII N° 58 del 05-07-2017](https://www.sii.cl/documentos/resoluciones/2017/reso58.pdf) dice que los CAF otorgados desde el 01-07-2018 para DTE que dan derecho a crédito fiscal valen 6 meses desde su autorización. Los folios de un CAF vencido no tienen validez y el SII rechaza el DTE.
- **Arreglo**: calcular el vencimiento como `FA + 6 meses` para los tipos con crédito fiscal (lista a confirmar por un profesional), bloquear la asignación de folios y alertar antes del vencimiento.
- **Prueba de cierre**: prueba con CAF de FA = hoy − 7 meses que no entrega folio y avisa.

### SII-13 · P1 · La resolución SII (fecha y número) es global, no por empresa
- **Dónde**: `DteSenderService.java:61-66` y `DtePdfService.java:32-35`, que leen `sii.resolucion.*`.
- **Impacto**: en una plataforma con varias empresas cada emisor tiene su propia resolución. La carátula queda con datos de otra empresa (rechazo RCT) y el PDF muestra una "Res." ajena.
- **Arreglo**: guardar la fecha y el número de resolución en la empresa (onboarding), con número 0 y fecha de autorización en certificación.
- **Prueba de cierre**: dos empresas con resoluciones distintas producen carátulas y PDF distintos.

### SII-15 · P1 · El ambiente del SII no se valida de punta a punta
- **Dónde**: `application-prod.properties:29` define `sii.ambiente`, pero el código lee `sii.environment` (`SiiSyncController.java:33`), y en Java hay 0 usos de `sii.ambiente`. El `IDK` del CAF no se compara con el ambiente. Nada impide combinar `SII_ENVIRONMENT=produccion` con URL de maullin, o al revés.
- **Impacto**: se pueden cargar CAF de certificación en producción (o al revés) y emitir folios que el SII no reconoce. En la pila de producción, el ambiente que se muestra puede no ser el real.
- **Arreglo**: una sola clave (`sii.ambiente`), con validación al arrancar de que todas las URL pertenecen al host del ambiente. Rechazar un CAF cuyo IDK no corresponda (❔ confirmar los valores de IDK por ambiente, SII-26).
- **Prueba de cierre**: prueba de contexto que falla al arrancar con produccion y maullin, y una prueba de carga de CAF que rechaza el IDK ajeno.

### SII-18 · P1 · No hay descuentos ni recargos (por ítem ni globales)
- **Evidencia**: 0 archivos con `DescuentoPct` o `DscRcgGlobal`.
- **Hecho**: el manual de muestras impresas contempla "casos de descuento" del set y pide avisar si no se usan. ❔ No se pudo ver el contenido del set asignado: si trae descuentos, pasa a P0.
- **Arreglo**: `DescuentoPct`/`DescuentoMonto` por línea y `DscRcgGlobal`, con su efecto en `DteTotalsCalculator`.
- **Prueba de cierre**: casos a mano (neto, descuento, IVA y total) que validan contra el XSD.

### SII-22 · P1/P3 · Tipos no emitibles: 43, 46, 110, 111 y 112
- **Dónde**: `DteEmissionCommandValidator.java:34-58`.
- Es P1 solo si un cliente de lanzamiento compra a contribuyentes sin factura (46) o exporta (110 a 112). Si no, es P3. Decisión de producto.

### SII-10 · P2 · El CAF se acepta aunque RSASK no corresponda a RSAPK
- **Dónde**: `CafParser.java:108-114`.
- **Reproducir**: `A3CafLlavesTest`. El control queda en verde y el CAF con par cruzado queda en rojo (se acepta).
- **Arreglo**: comparar el módulo y el exponente de RSAPK con los de la llave privada.

### SII-12 · P2 · Una boleta sin líneas escribe `MontoItem` neto
- **Dónde**: `DteXmlBuilder.java:193-199`.
- **Reproducir**: `A3BoletaSinLineasTest` da `MontoItem 840` con `MntTotal 1000`.
- **Arreglo**: en boletas, usar el monto bruto, o exigir al menos una línea.

### SII-19 · P2 · `findActiveForFolio` carga todos los CAF de todas las empresas
- **Dónde**: `CafJpaAdapter.java:71` (`jpaRepo.findAll()` filtrado en memoria) en cada emisión.
- **Arreglo**: consulta por empresa, tipo y rango.

### SII-20 · P2 · Upload al SII sin timeout ni circuit breaker
- **Dónde**: `SiiUploadClient.java:24`. Los otros clientes tienen `connectTimeout`; el RCV tiene `@CircuitBreaker`.
- **Arreglo**: `connectTimeout`, timeout por request, circuit breaker `sii` y reintento con backoff solo cuando el STATUS es reintentable.

### SII-23 · P3 · La vigencia del token del SII se supone de 1 hora
- **Dónde**: `SiiAuthService.java:59`. El manual de autenticación solo fija la vigencia de la semilla (2 minutos), no la del token.
- **Arreglo**: renovar el token cuando el SII responda estado 001, 002 o 003 (token inactivo o inexistente).

## ❔ No verificado

- **SII-24 · Resumen de Ventas Diarias (ex RCOF) de boletas**: las fuentes oficiales se contradicen. Una [noticia del SII de 2022](https://www.sii.cl/noticias/2022/040822noti01rp.htm) dice que la Res. Ex. N° 53/2022 eliminó la obligación desde el 01-08-2022. Una [pregunta frecuente del SII](https://www.sii.cl/preguntas_frecuentes/bol_electr_vtas_serv/001_380_7807.htm), actualizada el 26-05-2025, dice que "todos los emisores… tienen la obligación". **Requiere confirmación de un profesional.** El código no lo genera.
- **SII-25 · CAF real en staging (issue #39)**: no se verificó. Requiere un CAF de **certificación** emitido por el SII a una empresa postulante, y eso es un dato real. No se sube al repo ni se usa aquí. Procedimiento propuesto para staging:
  1. Cargarlo por `/api/v1/sii/caf`.
  2. Emitir 1 DTE.
  3. Verificar el FRMT del TED con la `RSAPK` del CAF (la verificación que propone SII-10).
  4. Con SII-01 corregido, hacer upload a maullin y obtener el Track ID.
- **SII-26 · Valores de `IDK` por ambiente**: no se encontró una fuente oficial que fije los valores para certificación y producción.
- **SII-27 · Servicio oficial del RCV para software de terceros**: no se encontró documentación técnica pública del SII. Lo que hay son servicios web de uso interno del portal.
- **SII-28 · Nombres de los parámetros de `getEstUp` y quién es el `RutConsultante`**: el manual dice `Rut`/`Dv` y el código usa `RutCompania`/`DvCompania`. El código usa el RUT del emisor como consultante, cuando el dueño del token es la persona del certificado. Hay que confirmarlo contra el WSDL de maullin con un token válido, lo que exige corregir SII-01.

## Lo que falta para certificar: orden y estimación

La estimación está en días-persona de un desarrollador que ya conoce el módulo `integration_sii`. No incluye los plazos del SII: revisión del set de boleta de 10 a 15 días hábiles según la guía, y revisión de cada etapa de factura, que no tiene un plazo publicado ❔.

| # | Bloque | IDs | Estimación | Depende de |
|---|---|---|---|---|
| 0 | **Trámite (Ivan o empresa piloto)**: postular a certificación en sii.cl, certificado digital del usuario autorizado, pedir el set y los CAF de maullin | — | — | — |
| 1 | Conectar con el SII: autenticación real, ambiente único y validado, resolución por empresa | SII-01, 15, 13, 23 | 3 d | — |
| 2 | Timbre correcto: normalizar caracteres, DD idéntico al firmado, coherencia de llaves y vigencia del CAF | SII-06, 10, 11 | 2,5 d | — |
| 3 | Estados correctos: EPR, formato de fecha, códigos completos, timeouts | SII-04, 05, 20 | 2 d | 1 |
| 4 | Set de pruebas: referencia SET, lote multi-DTE en orden, descuentos y recargos, libros IECV (y de guías) | SII-07, 09, 18, 14 | 9 d | 1, 2 |
| 5 | Ejecutar el set y la simulación en maullin y corregir lo que el SII rechace | — | 3 a 5 d | 0, 4 |
| 6 | Intercambio: XML al receptor, recepción, RespuestaDTE, EnvioRecibos y WS de aceptación o reclamo | SII-16, 21 | 8 d | 1 |
| 7 | Muestras impresas: cedible, acuse, oficina del SII y envío de las muestras | SII-17 | 2 d | 5 |
| 8 | Declaración de cumplimiento (trámite) | — | — | 5, 6, 7 |
| 9 | Boletas: API REST, certificación de boleta y sitio de consulta | SII-08, 12, 24 | 8 d | 1, 2 |
| 10 | Operación: RCV real y consulta de CAF eficiente | SII-03, 19, 27 | 5 d | 1 |

**Total aproximado: 42 a 44 días-persona** de desarrollo, más los plazos del SII. Los bloques 6, 9 y 10 pueden avanzar en paralelo con el 4 y el 5 si hay dos personas.

## Fuentes oficiales consultadas (2026-12-15)

- Proceso de certificación: https://www.sii.cl/factura_electronica/factura_mercado/proceso_certificacion.htm
- Instructivo del set de pruebas: https://www.sii.cl/factura_electronica/inst_set_pruebas.pdf
- Autenticación automática: https://www.sii.cl/servicios_online/docs/autenticacion.pdf
- Estado de envío (v1.10, 08/11/2004): https://www.sii.cl/factura_electronica/estado_envio.pdf
- Estado de DTE: https://www.sii.cl/servicios_online/docs/estado_dte.pdf
- Manual de muestras impresas (v3.0, dic. 2013): https://www.sii.cl/factura_electronica/manual_muestras_impresas.pdf
- Guía de certificación de boletas: https://www.sii.cl/factura_electronica/guia_emitir_boleta_servicio.htm
- Instructivo de emisión de boleta (28/10/2021): https://www.sii.cl/factura_electronica/factura_mercado/Instructivo_Emision_Boleta_Elect.pdf
- WS de registro de aceptación o reclamo (v1.2, 07/08/2017): https://www.sii.cl/factura_electronica/Webservice_Registro_Reclamo_DTE_V1.2.pdf
- Res. Ex. SII N° 58/2017 (vigencia del CAF): https://www.sii.cl/documentos/resoluciones/2017/reso58.pdf
- Resumen de Ventas Diarias: https://www.sii.cl/noticias/2022/040822noti01rp.htm y https://www.sii.cl/preguntas_frecuentes/bol_electr_vtas_serv/001_380_7807.htm

Este documento es un diagnóstico técnico. Las conclusiones normativas (vigencia del CAF por tipo, RVD y textos legales de la copia cedible) deben ser confirmadas por un profesional tributario antes de implementarse.

## Necesito de otros hilos

- **A1 (seguridad)**: `XmlDsigSigner.java:156-159` parsea sin desactivar DTD. Hoy solo recibe XML propio, pero cuando exista la recepción (SII-21) va a parsear XML de terceros. Además, el `.p12` y el token por empresa son de su alcance.
- **A5 (operación)**: salida a `*.sii.cl` con TLS 1.2 o más desde el hosting, y alertas cuando el circuit breaker `sii` se abra.
