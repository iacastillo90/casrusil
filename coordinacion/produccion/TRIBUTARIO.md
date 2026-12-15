# Auditoría v8 — A4: corrección tributaria, contable y de remuneraciones

- **Rama**: `docs/audit-v8-tributario` desde `origin/integracion` @ `5ebb1b5` (2026-12-15).
- **Tipo**: Fase A, solo lectura. No se modificó código de la aplicación. Lo único nuevo es este informe y `coordinacion/produccion/tributario/scripts/`.
- **Datos**: 100 % sintéticos (RUT 11111111-1 y 22222222-2, montos inventados). No hubo llamadas al SII, a Previred ni a ningún tercero; tampoco hizo falta levantar la pila (puertos 8240-8249 sin uso).
- **Alcance**: F29, F22 y Operación Renta, contabilidad (partida doble, cierres, NC, anulaciones, moneda extranjera), remuneraciones (liquidación, Previred, finiquito) y honorarios.
- **Advertencia**: es un diagnóstico técnico. Toda regla tributaria o laboral debe revisarla un contador o abogado laboral antes de salir a producción. Lo que no tiene una fuente oficial clara va marcado **"requiere confirmación de un profesional"**.

`modules/` abrevia `SII-ERP-AI-BACK/src/main/java/com/casrusil/siierpai/modules/`.

## Resumen

| Severidad | Cantidad | Hallazgos |
|---|---|---|
| **P0** bloquea producción | 6 | TRB-01, TRB-02, TRB-08, TRB-09, TRB-13, TRB-18 |
| **P1** corregir antes de salir | 11 | TRB-03, TRB-10, TRB-11, TRB-14, TRB-15, TRB-16, TRB-19, TRB-20, TRB-21, TRB-22, TRB-23 |
| **P2** primeras semanas | 8 | TRB-04, TRB-05, TRB-06, TRB-12, TRB-17, TRB-24, TRB-25, TRB-26 |
| **P3** mejora | 2 | TRB-07, TRB-27 |
| **Total** | **27** | |

En resumen:
1. **Remuneraciones**: desde agosto de 2026 la cotización con rentabilidad protegida (0,9 %) se calcula al 0,19 %. Cada trabajador queda con cerca de 0,71 % del imponible sin pagar (TRB-18).
2. **F22**: el borrador da resultado 0 si se cerró algún mes, y suma todos los años si no se cerró ninguno (TRB-08, TRB-09).
3. **F29**: no arrastra el remanente del mes anterior (TRB-01) y no declara el impuesto único de los trabajadores (TRB-02).
4. **Contabilidad**: las remuneraciones no generan asiento (TRB-13) y los honorarios tampoco (TRB-14).

**Reproducción automática**: `coordinacion/produccion/tributario/scripts/correr-pruebas.sh` copia `AuditoriaV8TributarioTest.java` al árbol de tests, lo ejecuta y lo retira. Son 7 pruebas: 6 fallan hoy, una por cada hallazgo que reproducen, y la de regresión pasa. Las salidas están en `scripts/resultado-2026-12-15.txt`. Cada prueba afirma el valor **correcto** calculado a mano, así que pasará sin cambios cuando se corrija el hallazgo.

## Fuentes oficiales consultadas (fecha de consulta: 2026-12-15)

| Id | Fuente | Qué se tomó |
|---|---|---|
| [F29-I] | SII, *Instrucciones F29* — https://www.sii.cl/servicios_online/instrucciones_f29_20241112.pdf | 503 = cantidad de facturas emitidas y 502 su débito; 110/111 boletas; 509/510 NC; 512/513 ND; 586/142 exentas; 585/020 exportaciones; 519/520, 524/525, 527/528, 531/532 y 534/535 créditos; 504 remanente del mes anterior; 537/538 totales; 089/077; 048 impuesto único; 151 retención de honorarios; 563/115/062 PPM; 039 IVA retenido |
| [SII-REM] | SII, PF 001_130_1926 — https://www.sii.cl/preguntas_frecuentes/impuestos_mensuales/001_130_1926.htm | El remanente se convierte a UTM y se reconvierte con la UTM del mes en que se declara (código 504) |
| [SII-IU] | SII, *Impuesto Único de Segunda Categoría 2026* — https://www.sii.cl/valores_y_fechas/impuesto_2da_categoria/impuesto2026.htm | Tablas de nov-2026 (exento hasta $977.940) y dic-2026 (exento hasta $982.827; tramo 2: factor 0,04 y rebaja $39.313,08). UTM implícita: nov $72.440, dic $72.802 |
| [SII-REG] | SII, *Regímenes Operación Renta 2025* — https://www.sii.cl/destacados/renta/2025/regimenes_renta2025.html | 14 A: 27 %, devengado, corrección monetaria (arts. 32 y 33). 14 D N°3: 12,5 % en 2025, base de caja, sin corrección monetaria. 14 D N°8: liberado de IDPC, base de caja |
| [SII-PPM] | SII, PF 001_140_0695 — https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_0695.htm | PPM Pro Pyme Transparente 0,2 % o 0,5 % según ingresos; 14 D N°3 con rebaja transitoria 2025-2027 a 0,125 % o 0,25 % según ingresos |
| [SII-PPMR] | SII, *PPM J53/J54 Renta 2025* — https://www.sii.cl/destacados/renta/2025/PPM-j53j54.pdf | Los PPM se reajustan con el factor de actualización desde el mes de pago. En el F22 van al código 1904 (1645 si es Pro Pyme Transparente) |
| [SII-BHE] | SII, *Aumento gradual de retención de honorarios* — https://www.sii.cl/destacados/boletas_honorarios/aumento_gradual.html | 2020 10,75 % · 2021 11,5 % · 2022 12,25 % · 2023 13 % · 2024 13,75 % · 2025 14,5 % · 2026 15,25 % · 2027 16 % · 2028 17 % |
| [SP-21735] | Superintendencia de Pensiones, cotización del empleador — https://www.spensiones.cl/portal/institucional/594/w3-propertyvalue-10964.html | Ago-2025 a jul-2026: 1 % (0,1 % cuenta individual y 0,9 % FAPP). Ago-2026 a jul-2027: 3,5 % (0,1 % cuenta individual, **0,9 % Cotización con Rentabilidad Protegida**, 2,5 % Seguro Social para CEV y SIS) |
| [PREV-NOV] | Previred, *Indicadores Previsionales noviembre 2026* — https://www.previred.com/wp-content/uploads/2026/11/Indicadores-Previsionales-Previred-Noviembre-2026.pdf | UF $41.439,89, UTM $72.440, tope AFP de 90 UF, tope AFC de 135,2 UF, SIS 1,79 %, expectativa de vida 0,71 %. La extracción del PDF salió desordenada: varias columnas ❔ |
| [DT-GRAT] | Dirección del Trabajo, gratificación — https://dt.gob.cl/portal/1628/w3-article-60162.html | Art. 47 (30 % de las utilidades) y art. 50 (25 % de lo devengado, tope 4,75 IMM vigente al 31-dic, con diferencias reajustadas por IPC) |
| [SUSESO-AF] | SUSESO, tramo de asignación familiar — https://www.suseso.gob.cl/606/w3-article-18902.html | Se usa el promedio mensual de ingresos de enero a junio, no el ingreso del mes |
| — | Noticia de apoyo, no oficial: BioBioChile 30-07-2026 | Coincide con [SP-21735]: total de 3,5 % desde agosto de 2026 |

No se consultaron en esta ronda, así que todo lo que dependa de ellos queda **❔**: el texto vigente de la LIR (arts. 14 D, 31, 41 y 95), el DL 825 (art. 23 N°3 y Reglamento art. 43), el Código del Trabajo en bcn.cl, la Ley 16.744 y el DS 110 (mutual), y el formato Previred v101 completo.

---

## A. F29

### TRB-01 · P0 · El F29 no imputa el remanente de crédito fiscal del mes anterior (código 504)
- **Dónde**: `modules/accounting/domain/service/F29CalculatorService.java:119` (`vatPayable = vatDebit − usableVatCredit`, sin remanente anterior). En `:160` y `:192` el remanente se calcula y se informa como 077, pero ningún mes siguiente lo lee.
- **Regla**: [F29-I] línea 36, código 504, y [SII-REM]: el remanente se convierte a UTM y se reconvierte con la UTM del mes en que se declara.
- **Caso a mano**:
  - Nov-2026: débito 19.000, crédito 95.000, remanente 76.000 (cód. 77).
  - Dic-2026: débito 190.000, sin compras.
  - 504 = 76.000 / 72.440 × 72.802 = 76.379,8 → **76.380**.
  - IVA determinado (89) = 190.000 − 76.380 = **113.620**.
  - ❔ El redondeo de la conversión a UTM (con o sin dos decimales) da ±70 pesos: **requiere confirmación de un profesional**.
- **Reproducción**: la prueba `TRB01_remanenteMesAnteriorSeImputa` falla porque el sistema obtiene **190.000**.
- **Impacto**: cualquier empresa con remanente paga de más en el mes siguiente: 76.380 en el caso, y el remanente se pierde del flujo.
- **Arreglo propuesto**: leer el 077 del F29 anterior (declarado o calculado), reajustarlo por UTM e informarlo como 504. Si no hay F29 anterior en el sistema, permitir cargar el remanente inicial con su evidencia.
- **Prueba de cierre**: `TRB01_remanenteMesAnteriorSeImputa` en verde.

### TRB-02 · P0 · El F29 no incluye el impuesto único de los trabajadores (código 048)
- **Dónde**: `F29CalculatorService.java:162` arma `totalPayable` solo con IVA, honorarios y PPM, y el servicio no depende de nómina. `grep -n "048\|payroll"` sobre el archivo no da resultados.
- **Regla**: [F29-I] línea 60, código 048: impuesto único de segunda categoría sobre sueldos.
- **Caso a mano**: la liquidación de ejemplo de `PayslipCalculatorTest` (nov-2026, imponible 1.677.448) retiene un impuesto único de **15.319**. El F29 de nov-2026 debe traer 048 = 15.319 y sumarlo al total a pagar.
- **Impacto**: una empresa con trabajadores declara de menos. Eso significa giro, multa (art. 97 N°2 del Código Tributario ❔ no verificado) e intereses.
- **Arreglo propuesto**: sumar el `singleTax` de las liquidaciones del período cerrado a la línea 048. Si hay trabajadores y el período de nómina no está calculado, advertirlo.
- **Prueba de cierre**: un F29 con una liquidación de `singleTax` 15.319 trae la línea 048 por 15.319 y `totalPayable` la incluye.

### TRB-03 · P1 · El código 503 se informa como "Ventas Netas" con un monto
- **Dónde**: `F29CalculatorService.java:172-175`.
- **Regla**: [F29-I] línea 7: **503 = cantidad** de facturas emitidas y **502 = débito** de esas facturas. La venta neta no tiene un código propio en esa línea.
- **Reproducción**: `TRB03_codigo503EsCantidadDeDocumentos` falla. El sistema obtiene `F29Line[code=503, description=Ventas Netas, amount=1000000]`.
- **Impacto**: quien transcriba el borrador al formulario del SII escribe 1.000.000 documentos.
- **Arreglo propuesto**: 503 con el conteo de facturas (33/34 emitidas) y 502 con su IVA. Mostrar el neto sin código o con la etiqueta "informativo".
- **Prueba de cierre**: `TRB03_…` en verde, más una aserción de que 503 es el número de facturas del mes.

### TRB-04 · P2 · El F29 no separa las líneas por tipo de documento
- **Dónde**: `F29CalculatorService.java:164-203`. Solo emite 538, 503, "—" (exentas), 520, 089/077, 151, 563 y 062.
- **Regla**: [F29-I]. Faltan 110/111 (boletas), 509/510 (NC emitidas), 512/513 (ND emitidas), 585/020 (exportaciones), 586/142 (exentas: hoy sale con código "—" en `:179`), 519 (cantidad de facturas recibidas), 524/525 (activo fijo), 527/528 y 531/532 (NC/ND recibidas), 534/535 (importaciones), 537 (total créditos), 115 (tasa PPM) y 091 (total a pagar).
- **Caso a mano**: boleta 39 por 119.000 y NC 61 por 11.900 en el mes. Debe dar 110 = 1 y 111 = 19.000; 509 = 1 y 510 = 1.900; 538 = 19.000 − 1.900 = 17.100. Hoy solo se ve 538 = 17.100 neto.
- **Impacto**: el total es correcto, pero el borrador no se puede transcribir línea a línea ni cuadrar con la propuesta del SII.
- **Arreglo propuesto**: agrupar por `documentType` del asiento (ya se guarda en `AccountingEntry`) y por las cuentas de activo fijo e importación.
- **Prueba de cierre**: el caso de arriba produce 110 = 1, 111 = 19.000, 509 = 1, 510 = 1.900 y 538 = 17.100.

### TRB-05 · P2 · La factura de compra (46) y la liquidación factura (43) no se contabilizan, así que no hay IVA retenido (código 039)
- **Dónde**: `modules/accounting/application/service/DocumentAccountingService.java:44-46` y `:130-134` (`UNSUPPORTED_TYPE`).
- **Regla**: [F29-I] línea 118, código 039 (IVA retenido a terceros por cambio de sujeto total).
- **Impacto**: si la empresa emite facturas de compra, el F29 omite la retención. Como el cierre lista esos documentos como "sin asiento", el error es visible.
- **Arreglo propuesto**: regla contable para el tipo 46 (IVA retenido por pagar) y línea 039. Las tasas de retención parcial por rubro **requieren confirmación de un profesional**.

### TRB-06 · P2 · La tasa de PPM es libre y no se valida contra el régimen
- **Dónde**: `modules/annual_close/domain/model/CompanyTaxProfile.java` (`ppmRate` libre) y `F29CalculatorService.java:145-156`.
- **Regla**: [SII-PPM]: 14 D N°3 usa 0,125 % o 0,25 % (rebaja transitoria 2025-2027) y 14 D N°8 usa 0,2 % o 0,5 %, según ingresos. El umbral exacto de ingresos **requiere confirmación de un profesional**.
- **Impacto**: con una tasa mal cargada el PPM queda mal en los 12 meses y en el F22.
- **Arreglo propuesto**: validar la tasa contra una tabla en `legal_parameters` por régimen y año, y advertir si no calza.

### TRB-07 · P3 · El constructor compacto de `F29Report` descuenta el remanente de IVA del PPM y de las retenciones
- **Dónde**: `modules/accounting/domain/model/F29Report.java:64-68`. Solo se usa cuando `totalPayable` llega `null`; `F29CalculatorService` lo pasa calculado.
- **Regla**: en el propio servicio (`:161`) el remanente se arrastra y no se descuenta.
- **Arreglo propuesto**: alinear el fallback con el servicio o eliminarlo.

## B. F22 y Operación Renta

### TRB-08 · P0 · El borrador del F22 da resultado 0 cuando se cerró algún mes
- **Dónde**:
  - `modules/annual_close/application/service/F22DraftService.java:48-52` lee las claves en mayúsculas `"UTILIDAD DEL EJERCICIO"` y `"PÉRDIDA DEL EJERCICIO"`.
  - `modules/accounting/domain/service/BalanceSheetService.java:107-110` llena el mapa de patrimonio con `account.getName()`, y la cuenta 3302 se llama "Utilidad del Ejercicio" (`ChileanChartOfAccountsSeeder.java:117`, `V2__datos_maestros.sql:209`).
  - Cada cierre mensual (`PeriodClosingService.java:169-218`) traspasa el resultado a 3302 y deja en cero las cuentas 4 y 5, que son las únicas que alimentan la clave en mayúsculas (`BalanceSheetService.java:138-148`).
- **Regla**: la RLI parte del resultado del año comercial ([SII-REG]).
- **Caso a mano**: AC 2026, 14 D N°3. Ingresos 10.000.000, gastos 6.000.000 y cierre del período registrado. Resultado = **4.000.000**; IDPC = 4.000.000 × 12,5 % = **500.000**.
- **Reproducción**: `TRB08_f22TrasCierreMensualNoPierdeElResultado` falla porque el sistema obtiene `financialResult` **0**, y por lo tanto IDPC 0.
- **Impacto**: cualquier empresa que use el cierre mensual (el flujo recomendado) recibe un F22 sin impuesto.
- **Arreglo propuesto**: calcular el resultado del año desde las cuentas 4 y 5 **excluyendo** los asientos `CLOSING` del rango 01-01 a 31-12, como ya hace `F29CalculatorService:252`. No depender de nombres de cuenta.
- **Prueba de cierre**: `TRB08_…` en verde.

### TRB-09 · P0 · El resultado del F22 suma todos los años, no solo el año comercial
- **Dónde**: `BalanceSheetService.java:60-73` recorre `findByCompanyId` hasta `asOfDate` sin fecha de inicio. `F22DraftService.java:43-46` lo llama con el 31-12.
- **Caso a mano**: AC 2025 ganó 3.000.000 (sin cierre) y AC 2026 ganó 4.000.000. El F22 2026 debe partir de **4.000.000**.
- **Reproducción**: `TRB09_f22SoloConsideraElAnoComercial` falla porque el sistema obtiene **7.000.000**.
- **Impacto**: desde el segundo año el IDPC se calcula sobre utilidades ya tributadas.
- **Arreglo propuesto**: el mismo que TRB-08, con el resultado acotado al año comercial.
- **Prueba de cierre**: `TRB09_…` en verde.

### TRB-10 · P1 · Los PPM del F22 no se reajustan y el comentario cita un código equivocado
- **Dónde**: `F22DraftService.java:77-82` y `:113-136` suman los PPM nominales. El comentario de `:79` y `:107-109` cita los códigos "36 / 1645".
- **Regla**: [SII-PPMR]: cada PPM se reajusta con el factor de actualización desde el mes de pago. Van al código **1904** (1645 si es Pro Pyme Transparente).
- **Caso a mano**: un PPM de 100.000 pagado en enero se imputa como 100.000 × factor de enero. Los factores 2026 **no se descargaron**: ❔ cargarlos desde la tabla del SII y anotar su fuente.
- **Impacto**: el saldo a pagar o devolver queda sobrestimado en el IPC del año sobre los PPM.
- **Arreglo propuesto**: tabla de factores de actualización en `legal_parameters`, PPM declarados (no recalculados) por mes y código 1904.

### TRB-11 · P1 · No están implementadas la base de caja Pro Pyme ni la corrección monetaria del 14 A
- **Dónde**: `F22DraftService.java:63-75`. Solo agrega advertencias; `baseCriterion` queda fijo en `"DEVENGADO"` (`:96`).
- **Regla**: [SII-REG]: 14 D N°3 y N°8 tributan sobre ingresos percibidos y gastos pagados, sin corrección monetaria; 14 A tributa sobre lo devengado con corrección monetaria (arts. 32 y 33, y art. 41 ❔ texto no consultado).
- **Qué falta exactamente**:
  1. **Base de caja**: ingresos percibidos (cobros de facturas del año, sin importar la fecha de emisión) y gastos efectivamente pagados. Los datos existen en tesorería y en los pagos de cuentas corrientes. Falta la consulta "cobrado o pagado en el año por documento" y los ajustes de existencias y activo fijo propios de la Pro Pyme. Las reglas de depreciación instantánea **requieren confirmación de un profesional**.
  2. **Corrección monetaria (14 A)**: capital propio inicial, activos y pasivos no monetarios y la variación del IPC por mes. No hay tabla de IPC ni cálculo de capital propio.
  3. **Registros de rentas empresariales (RAI, SAC, etc.)** para el 14 A: no existen.
- **Caso a mano**: factura emitida el 20-12-2026 por un neto de 1.000.000 y cobrada el 10-01-2027. En 14 D N°3 **no** entra en la base de 2026; hoy sí entra.
- **Arreglo propuesto**: implementar primero la base de caja (régimen mayoritario de los clientes Pyme). La corrección monetaria puede quedar fuera, siempre que el 14 A responda 422 en vez de entregar un borrador incompleto.

### TRB-12 · P2 · La RLI no considera pérdidas de arrastre ni créditos contra el IDPC
- **Dónde**: `modules/annual_close/application/service/RLICalculatorService.java:17-31` (solo ajustes manuales) y `F22DraftService.java:82` (IDPC − PPM).
- **Falta**: la pérdida tributaria de años anteriores, los créditos (por ejemplo Sence o activo fijo) y el detalle de agregados y deducciones por código del F22. Las reglas **requieren confirmación de un profesional**.

## C. Contabilidad

**Verificado correcto**:
- La partida doble se valida en el modelo (`AccountingEntry.java:120-135`) y tiene pruebas (`AccountingEntryTest`).
- El asiento de cierre queda balanceado por construcción (`PeriodClosingService.java:169-218`).
- Las NC (61/112) invierten el asiento original (`DocumentAccountingService.java:271-278`).
- La anulación de asientos manuales y de reclasificaciones usa un asiento espejo (`ManualEntryService.java:97-120`).

### TRB-13 · P0 · Las remuneraciones no generan asiento contable
- **Dónde**: `modules/general_ledger/application/service/JournalEntryService.java:21-27` es un stub: escucha `PayrollCalculatedEvent` y solo deja un log. `PayrollServiceImpl.java:119-125` publica el evento con `Collections.emptyMap()`.
- **Regla**: partida doble para todo hecho económico. Sin asiento no hay gasto en remuneraciones en el estado de resultados ni en la RLI, ni pasivos por leyes sociales o impuesto único.
- **Caso a mano** (liquidación de ejemplo nov-2026, con CRP corregida según TRB-18):

  | Cuenta | Debe | Haber |
  |---|---|---|
  | Sueldos y salarios (imponible + no imponible) | 1.767.448 | |
  | Aportes patronales (SIS 30.026 + AFC 40.259 + CI 1.677 + CEV 11.910 + CRP 15.097) | 98.969 | |
  | Leyes sociales por pagar (AFP 189.048 + salud 117.421 + AFC 10.065 + patronales 98.969) | | 415.503 |
  | Impuesto único por pagar | | 15.319 |
  | Remuneraciones por pagar (líquido) | | 1.435.595 |
  | **Totales** | **1.866.417** | **1.866.417** |

- **Impacto**: el estado de resultados y la RLI quedan sobrestimados, porque no aparece el costo laboral. Eso infla el IDPC. Los pasivos previsionales no aparecen.
- **Arreglo propuesto**: un asiento por período al cerrar la nómina, en lugar de al calcular, porque recalcular crea liquidaciones nuevas (`PayrollServiceImpl.java:144`). La cuenta de cada concepto debe ser configurable.
- **Prueba de cierre**: cerrar la nómina de ejemplo genera exactamente el asiento de la tabla.

### TRB-14 · P1 · Las boletas de honorarios recibidas no generan asiento
- **Dónde**: `modules/fees/**` no usa `AccountingEntry` (`grep -rln AccountingEntry fees` está vacío). El F29 lee la retención directamente de `fee_receipts` (`F29CalculatorService.java:122-125`).
- **Caso a mano**: BHE 2026 por 1.000.000. Retención 15,25 % = **152.500** [SII-BHE]; líquido 847.500. Debe Honorarios 1.000.000; Haber Retención honorarios por pagar 152.500 y Honorarios por pagar 847.500. F29 151 = 152.500.
- **Impacto**: falta el gasto en el estado de resultados y en la RLI, y la retención por pagar no aparece en el balance.
- **Arreglo propuesto**: contabilizar al importar, igual que `DocumentAccountingService`, con idempotencia por folio.

### TRB-15 · P1 · Los asientos automáticos entran en períodos ya cerrados
- **Dónde**: `modules/accounting/domain/service/AccountingEntryService.java:45-54` no valida el período, y solo `ManualEntryService.java:177` y `PartnerPaymentService.java:87` lo hacen. `DocumentAccountingService.java:147-150` contabiliza el documento en su fecha y solo crea una alerta F29.
- **Caso a mano**: marzo está cerrado con resultado 4.000.000. Una compra fechada en marzo por un neto de 500.000 se sincroniza en abril. La cuenta de gasto de marzo queda con saldo 500.000 después del cierre, el resultado de marzo informado (`ClosedPeriod.profitLoss`) ya no coincide con el libro y la cuenta 3302 no lo recoge.
- **Impacto**: los períodos cerrados dejan de estar cerrados, y los reportes de un mes cerrado cambian sin rastro.
- **Arreglo propuesto**: validar en `recordEntry`. Contabilizar el documento tardío en el primer período abierto, con referencia a la fecha del documento, y mantener la alerta para rectificar el F29. Este criterio contable **requiere confirmación de un profesional**.

### TRB-16 · P1 · La moneda extranjera se ignora
- **Dónde**: `DocumentAccountingService.java:187-234` usa `getTotalAmount()`, `getNetAmount()` y `getTaxAmount()` sin mirar `Invoice.getCurrency()`. La moneda solo aparece en textos (`InvoiceManagementService.java:146`). No existe un servicio de tipo de cambio para la contabilidad.
- **Caso a mano** (sintético): factura de exportación 110 por USD 10.000 con un tipo de cambio de 950 → 9.500.000 CLP. Hoy se contabilizan **10.000**. Qué tipo de cambio corresponde (dólar observado de qué fecha) y cómo tratar las diferencias de cambio al cobrar **requiere confirmación de un profesional**.
- **Impacto**: los exportadores tienen ventas, el F29 (020) y el F22 subestimados en órdenes de magnitud.
- **Arreglo propuesto**: guardar el monto en moneda y el tipo de cambio en el documento, contabilizar en CLP y crear una cuenta de diferencias de cambio. Mientras no exista, un documento con moneda distinta de CLP debe quedar "sin asiento" con un motivo.

### TRB-17 · P2 · No hay reapertura de períodos ni cierre anual con apertura
- **Dónde**: `PeriodClosingService.java` no tiene método de reapertura; `grep -rn "reopen\|reabrir"` está vacío. Tampoco hay traspaso de 3302 a 3301 (Utilidades acumuladas) al cierre del año ni asiento de apertura.
- **Impacto**: un error en un mes cerrado no se corrige con trazabilidad, y 3302 acumula resultados de varios años (eso agrava TRB-09 si se corrige leyendo 3302).
- **Arreglo propuesto**: reapertura con rol ADMIN, motivo y registro de auditoría que revierta el asiento de cierre; cierre anual que traspase 3302 a 3301.

## D. Remuneraciones

**Verificado correcto** (con caso a mano en `PayslipCalculatorTest`, que pasa):
- Horas extra con jornada de 42 h desde el 26-04-2026.
- Gratificación del art. 50 con tope mensual 4,75 × 553.553 / 12 = 219.115.
- Topes de 90 UF (AFP y salud) y 135,2 UF (AFC).
- AFC del trabajador solo en contrato indefinido y por menos de 11 años.
- Salud: 7 % o el plan Isapre, si es mayor; solo el 7 % rebaja la base tributable.
- Impuesto único de nov-2026.

Este informe agrega la regresión `REG_impuestoUnicoDiciembre2026` (pasa). Con UTM 72.802, una base de 1.500.000 en el tramo 2 paga 1.500.000 × 0,04 − 39.313,08 = 20.686,92 → 20.687, igual que la tabla [SII-IU].

### TRB-18 · P0 · La Cotización con Rentabilidad Protegida se calcula al 0,19 % en vez del 0,9 % desde agosto de 2026
- **Dónde**: `SII-ERP-AI-BACK/src/main/resources/db/migration/V9__parametros_legales_remuneraciones.sql:66-67`: `PROTECTED_RETURN_EMPLOYER_RATE` 0,0018 (ago-2026) y 0,0019 (nov-2026), "derivado: Seguro Social 0,90 % menos Expectativa de Vida". El mismo valor está en `src/test/.../payroll/support/InMemoryLegalParameters.java` y en `PayslipCalculatorTest` (3.187).
- **Regla**: [SP-21735]: desde el 01-08-2026 el empleador paga 3,5 % = 0,1 % CI + **0,9 % CRP** + 2,5 % Seguro Social (CEV + SIS). Cuadra con Previred nov-2026: 0,1 + 0,9 + 0,71 (CEV) + 1,79 (SIS) = 3,50 %. La resta "0,90 − 0,71" no tiene fuente.
- **Caso a mano**: imponible 1.677.448 → CRP 0,9 % = **15.097**. Aporte total = 1.677 + 15.097 + 11.910 + 30.026 = **58.710** (3,5 %).
- **Reproducción**: `TRB18_rentabilidadProtegidaEs09PorCiento` obtiene **3.187** y `TRB18_aporteEmpleadorTotalEs35PorCiento` obtiene **46.800** (2,79 %).
- **Impacto**: el empleador paga de menos 0,71 % del imponible por trabajador y por mes desde agosto de 2026 (11.910 en el caso), con multas e intereses previsionales. Previred campo 95 (`PreviredFileGenerator.java:106`) y el LRE llevan el mismo error.
- **Arreglo propuesto**: una migración nueva con `PROTECTED_RETURN_EMPLOYER_RATE` = 0,009 desde el 2026-08-01, citando [SP-21735], más la corrección de `InMemoryLegalParameters` y `PayslipCalculatorTest`. Confirmar con el validador de Previred en qué campos van CRP, CEV y SIS desde agosto de 2026. ❔ Las columnas del PDF de Previred salieron desordenadas.
- **Prueba de cierre**: las dos pruebas `TRB18_…` en verde.

### TRB-19 · P1 · UF y UTM salen de un valor anual cuando el front no los envía
- **Dónde**: `modules/payroll/application/service/PayrollServiceImpl.java:68-77` y `modules/payroll/infrastructure/adapter/PayrollTaxParameterAdapter.java:50-53` (clave `YEAR_<año>`).
- **Regla**: [SII-IU]: la tabla del impuesto único usa la UTM del mes (nov $72.440, dic $72.802). Los topes de Previred usan la UF del último día del mes ([PREV-NOV] ❔ regla exacta).
- **Caso a mano**: una base de 1.500.000 en dic-2026 paga **20.687** con la UTM de diciembre y 20.882 con la de noviembre: 195 pesos de diferencia por trabajador.
- **Arreglo propuesto**: UF y UTM por mes (ya existe `V15__indicadores_economicos_guardados.sql` ❔ no revisado a fondo). Responder 422 si falta el valor del mes, en lugar de usar el valor del año.

### TRB-20 · P1 · Previred y el LRE recalculan las liquidaciones en vez de usar las guardadas
- **Dónde**: `PayrollServiceImpl.java:162-172` (Previred) y `:228-236` (LRE) vuelven a calcular con las `variables` del request.
- **Caso a mano**: la liquidación se calcula con 5 horas extra (58.333). Si después se pide Previred sin `variables`, el archivo informa una renta imponible sin las horas extra y la gratificación cambia. Lo declarado deja de calzar con lo pagado.
- **Arreglo propuesto**: generar los archivos desde la última liquidación guardada del período, igual que `getPayslipsForPeriod`.

### TRB-21 · P1 · Previred separa el nombre suponiendo el orden "Paterno Materno Nombres"
- **Dónde**: `modules/payroll/infrastructure/previred/PreviredFileGenerator.java:195-210`.
- **Caso**: "Ana María Pérez Soto" se informa con paterno "Ana", materno "María" y nombres "Pérez Soto". Previred valida identidad por RUT y nombre ❔ (no verificado).
- **Arreglo propuesto**: campos separados (nombres, apellido paterno, apellido materno) en el trabajador. Es un cambio de modelo; coordinarlo con A2 (datos personales).

### TRB-22 · P1 · El seguro de accidentes del trabajo (Ley 16.744) no está modelado
- **Dónde**: `PreviredFileGenerator.java:28-29` ("Mutual (96–99) y CCAF (83–91) no están modelados"). `PayslipCalculator` no calcula la cotización.
- **Regla**: cotización básica, adicional diferenciada y Ley SANNA, de cargo del empleador. ❔ Tasas no verificadas en esta ronda; **requiere confirmación de un profesional**.
- **Impacto**: el costo patronal está incompleto y Previred se envía "sin mutual" aunque la empresa esté adherida, o sin la cotización al ISL.
- **Arreglo propuesto**: mutualidad y tasa adicional por empresa, con la tasa básica y SANNA en `legal_parameters`.

### TRB-23 · P1 · No hay parámetros de diciembre de 2026 ni de 2027, ni un proceso para cargarlos
- **Dónde**: `V9…sql:28-31`: "diciembre usa noviembre hasta que se cargue". El provider toma el último valor vigente, así que enero de 2027 usaría los de noviembre de 2026 sin avisar.
- **Impacto**: hoy (15-12-2026) la nómina de diciembre y la de enero salen con los topes, la tasa del SIS y las asignaciones del último mes cargado. Si cambian, no queda rastro.
- **Arreglo propuesto**: avisar (o responder 422) cuando el período no tiene parámetros publicados para su mes, y definir un procedimiento mensual con fuente y responsable para cargar los indicadores de Previred. Esto se cruza con A5 (operación).

### TRB-24 · P2 · El tramo de asignación familiar se calcula con el ingreso del mes
- **Dónde**: `modules/payroll/domain/service/PayslipCalculator.java:93`.
- **Regla**: [SUSESO-AF]: se usa el promedio mensual de enero a junio (12 meses para contratos de hasta 6 meses).
- **Caso a mano**: el trabajador gana 700.000 en noviembre y su promedio de enero a junio fue 600.000. Corresponde el tramo A (≤ 649.039), $22.601 por carga; hoy recibe el tramo B, $13.870.
- **Arreglo propuesto**: guardar el ingreso promedio (o el tramo) en el trabajador, con vigencia julio a junio.

### TRB-25 · P2 · La gratificación siempre es la del art. 50 mensual
- **Dónde**: `PayslipCalculator.java:61` y `:148-152`.
- **Regla**: [DT-GRAT]: el art. 47 (30 % de las utilidades) y el art. 50 son alternativos. El tope de 4,75 IMM se mide al 31-dic con reajuste por IPC. También existe la gratificación convencional.
- **Impacto**: las empresas que pagan con el art. 47, que pactan otra modalidad o que no pagan gratificación mensual reciben liquidaciones con un concepto que no corresponde.
- **Arreglo propuesto**: modalidad de gratificación por empresa o contrato (art. 50 mensual, art. 47 anual, convencional o ninguna). La liquidación anual de diferencias **requiere confirmación de un profesional**.

### TRB-26 · P2 · El finiquito no incluye el feriado progresivo ni los recargos del art. 168
- **Dónde**: `modules/payroll/domain/service/SeveranceCalculator.java:27-28` (limitación declarada).
- **Arreglo propuesto**: feriado progresivo (art. 68 ❔ texto no consultado) a partir de los años cotizados que acredite el trabajador. Los recargos del art. 168 solo se aplican por sentencia o acuerdo, así que conviene un campo manual.

## E. Honorarios

**Verificado correcto**: las tasas de retención 2020-2028 de `V14__tasas_idpc_y_retencion_anos_previos.sql:212-221` coinciden una a una con [SII-BHE]. Una boleta de 2019 responde 422, por diseño.

### TRB-27 · P3 · Una retención descuadrada solo se registra en el log
- **Dónde**: `modules/fees/application/service/FeeReceiptService.java:101-112`.
- **Caso**: una BHE 2026 por 1.000.000 con retención informada de 100.000 (esperado 152.500) se importa sin aviso al usuario, y el F29 151 suma 100.000.
- **Arreglo propuesto**: devolver la diferencia en `ImportResult.errors` y marcar la boleta.

---

## Casos de prueba nuevos (esperado a mano contra obtenido)

| Id | Caso (datos sintéticos) | Esperado a mano | Obtenido hoy | Estado |
|---|---|---|---|---|
| TRB-01 | Remanente nov 76.000; débito dic 190.000; UTM 72.440 → 72.802 | 89 = 113.620 (±70 ❔) | 190.000 | `TRB01_…` ❌ |
| TRB-02 | Liquidación nov-2026 con impuesto único 15.319 | F29 048 = 15.319 | sin línea 048 | por escribir (necesita una nómina en el F29) |
| TRB-03 | Una factura de neto 1.000.000 | 503 = 1 (cantidad) | 503 = 1.000.000 "Ventas Netas" | `TRB03_…` ❌ |
| TRB-04 | Boleta 119.000 y NC 11.900 | 110 = 1, 111 = 19.000, 509 = 1, 510 = 1.900, 538 = 17.100 | solo 538 = 17.100 | por escribir |
| TRB-08 | 14 D N°3; ingresos 10 M, gastos 6 M; mes cerrado | resultado 4.000.000; IDPC 500.000 | 0 y 0 | `TRB08_…` ❌ |
| TRB-09 | AC 2025 +3 M; AC 2026 +4 M | resultado 2026 = 4.000.000 | 7.000.000 | `TRB09_…` ❌ |
| TRB-11 | Factura 20-12-2026, cobrada 10-01-2027, 14 D N°3 | fuera de la base 2026 | dentro | por escribir |
| TRB-13 | Nómina nov-2026 de ejemplo | asiento de la tabla de TRB-13 (1.866.417 = 1.866.417) | sin asiento | por escribir |
| TRB-14 | BHE 2026 de 1.000.000 | asiento con retención de 152.500 | sin asiento | por escribir |
| TRB-15 | Compra de marzo registrada con marzo cerrado | rechazada o llevada a abril | entra en marzo | por escribir |
| TRB-16 | Exportación de USD 10.000 a 950 | 9.500.000 CLP | 10.000 | por escribir (tipo de cambio ❔) |
| TRB-18 | Imponible 1.677.448, nov-2026 | CRP 15.097; total patronal 58.710 | 3.187; 46.800 | `TRB18_…` ❌ ×2 |
| TRB-19 | Base 1.500.000, dic-2026 | 20.687 (UTM 72.802) | 20.882 si el año guarda la UTM de nov | por escribir |
| TRB-20 | Liquidación con 5 h extra; Previred sin variables | imponible 1.677.448 en Previred | imponible sin horas extra | por escribir |
| TRB-24 | Ingreso nov 700.000; promedio ene-jun 600.000; 1 carga | 22.601 (A) | 13.870 (B) | por escribir |
| TRB-27 | BHE 1.000.000 con retención 100.000 | error de importación | importada sin aviso | por escribir |
| REG | Impuesto único dic-2026, tramo 2 | 1.500.000 × 0,04 − 39.313,08 = 20.687 | 20.687 | `REG_…` ✅ |

## Lo que no se pudo verificar (❔)
- El texto vigente de la LIR (arts. 14 D, 31, 41 y 95), del DL 825 (art. 23 N°3 y Reglamento art. 43, factor de proporcionalidad acumulado de enero al mes, `F29CalculatorService.java:101-115`), del Código del Trabajo (arts. 32, 50, 68 y 172) y de la Ley 16.744 en bcn.cl. No se descargaron en esta ronda.
- Las columnas exactas del PDF de Previred nov-2026 (la extracción salió desordenada) y el formato v101 campo por campo. Antes del primer envío real hay que pasar el archivo por el validador de Previred.
- Los factores de actualización de PPM de 2026 (TRB-10) y el umbral de ingresos de la tasa PPM Pro Pyme (TRB-06).
- El redondeo de la conversión del remanente a UTM (TRB-01).
- Moneda extranjera: el tipo de cambio aplicable y el tratamiento de las diferencias de cambio (TRB-16).

## Necesito de otros hilos
- **A2 (datos personales)**: TRB-21 agrega campos de nombre al trabajador.
- **A3 (SII)**: los tipos 43/46 (TRB-05) y la moneda en los DTE de exportación (TRB-16) tocan la emisión.
- **A5 (operación)**: el proceso mensual de carga de indicadores de Previred, la UF y la UTM (TRB-23).

## Orden sugerido de arreglo
1. TRB-18 (una migración y las pruebas), TRB-08 y TRB-09 (cálculo del resultado del año), TRB-01 y TRB-02 (F29).
2. TRB-13 y TRB-14 (asientos de nómina y honorarios), TRB-15, TRB-19, TRB-20 y TRB-23.
3. TRB-03, TRB-10, TRB-11 (base de caja), TRB-16, TRB-21 y TRB-22.
4. Los P2 y P3.
