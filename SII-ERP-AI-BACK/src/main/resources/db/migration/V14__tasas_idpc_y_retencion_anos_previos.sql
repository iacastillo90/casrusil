-- V14 (ronda de limpieza post ola 1): IDPCCalculatorService y la retención de
-- honorarios leen ahora la tasa de legal_parameters (V9). Se cargan Pro Pyme
-- 2020-2023 (que el código fijo ya calculaba) y la retención de honorarios de
-- cada año confirmado en sii.cl. Un año sin fila responde 422.
-- valid_from = 1 de enero del año comercial (misma convención que V9).

-- SII, "¿Qué tasas de Impuesto de Primera Categoría se aplican desde el año 1977
-- en adelante?": Pro Pyme art. 14 D N°3, 10% en los años comerciales 2020 a 2023.
-- https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_4708.htm
INSERT INTO public.legal_parameters (code, valid_from, value, unit, source) VALUES
 ('IDPC_RATE_PROPYME', '2020-01-01', 0.10, 'RATE', 'SII preguntas frecuentes 001_140_4708: Pro Pyme art. 14 D N°3, 10% años comerciales 2020-2023')
ON CONFLICT (code, valid_from) DO NOTHING;

-- Retención de boletas de honorarios por año (Ley 21.133 y su modificación
-- posterior), de 2020 a 2028. Cada año quedó verificado en sii.cl el 2026-12-07:
--   [A] SII, destacado "Aumento gradual de retención de honorarios" (tabla por año,
--       Ley 21.133): https://www.sii.cl/destacados/boletas_honorarios/aumento_gradual.html
--   [B] SII, preguntas frecuentes "tasas de retención de honorarios" (tabla por año comercial):
--       https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_7297.htm
--   [C] SII, destacado de boletas de honorarios (2026 15,25%, 2027 16%, "17% en 2028"):
--       https://www.sii.cl/destacados/boletas_honorarios/
--   [D] SII, pregunta frecuente 001_140_8398 ("Para el año 2026 ... 15,25%"):
--       https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_8398.htm
--   [E] SII, noticia 26-12-2025 (2025 14,5%; 2026 15,25%; 2027 16%; 2028 17%):
--       https://www.sii.cl/noticias/2025/261225noti01smn.htm
--   2020 10,75% [A][B] · 2021 11,5% [A][B] · 2022 12,25% [A][B] · 2023 13% [A][B]
--   2024 13,75% [A][B] · 2025 14,5% [A][B][C][E] · 2026 15,25% [A][B][C][D][E]
--   2027 16% [A][B][C][E] · 2028 17% [A][B][C][E]
-- 2019 NO se carga: ninguna página del SII consultada da la tasa de ese año en una
-- línea propia (el destacado [A] dice que el alza parte el 01-01-2020 y la Guía
-- Práctica Renta 2019 habla de "10%" como base). Una boleta de 2019 o anterior
-- responde 422 hasta que se cargue con su fuente.
-- 2026 a 2028 ya venían en V9 con el mismo valor; aquí solo se completa la cita.
INSERT INTO public.legal_parameters (code, valid_from, value, unit, source) VALUES
 ('FEES_RETENTION_RATE', '2020-01-01', 0.1075, 'RATE', 'SII destacado aumento_gradual y PF 001_140_7297: 10,75% en 2020 (Ley 21.133)'),
 ('FEES_RETENTION_RATE', '2021-01-01', 0.115,  'RATE', 'SII destacado aumento_gradual y PF 001_140_7297: 11,5% en 2021 (Ley 21.133)'),
 ('FEES_RETENTION_RATE', '2022-01-01', 0.1225, 'RATE', 'SII destacado aumento_gradual y PF 001_140_7297: 12,25% en 2022 (Ley 21.133)'),
 ('FEES_RETENTION_RATE', '2023-01-01', 0.13,   'RATE', 'SII destacado aumento_gradual y PF 001_140_7297: 13% en 2023 (Ley 21.133)'),
 ('FEES_RETENTION_RATE', '2024-01-01', 0.1375, 'RATE', 'SII destacado aumento_gradual y PF 001_140_7297: 13,75% en 2024 (Ley 21.133)'),
 ('FEES_RETENTION_RATE', '2025-01-01', 0.145,  'RATE', 'SII destacado aumento_gradual, PF 001_140_7297 y noticia 26-12-2025: 14,5% en 2025'),
 ('FEES_RETENTION_RATE', '2026-01-01', 0.1525, 'RATE', 'SII destacado boletas_honorarios, PF 001_140_8398 y noticia 26-12-2025: 15,25% desde 01-01-2026'),
 ('FEES_RETENTION_RATE', '2027-01-01', 0.16,   'RATE', 'SII destacado aumento_gradual, PF 001_140_7297 y noticia 26-12-2025: 16% en 2027'),
 ('FEES_RETENTION_RATE', '2028-01-01', 0.17,   'RATE', 'SII destacado boletas_honorarios ("17% en 2028"), aumento_gradual y noticia 26-12-2025')
ON CONFLICT (code, valid_from) DO UPDATE
   SET value = EXCLUDED.value, source = EXCLUDED.source;

-- Fin de vigencia (valid_to). La tabla del SII citada arriba solo trae Pro Pyme
-- 14 D N°3 hasta el año comercial 2028; para 2029 en adelante no publica tasa.
-- Sin fin de vigencia, la fila de 2028 (15%) se aplicaría a 2029+ sin fuente.
-- Con valid_to, desde el 2029-01-01 no hay valor y el F22 responde 422 (igual
-- que la tabla fija que había en IDPCCalculatorService).
ALTER TABLE public.legal_parameters ADD COLUMN IF NOT EXISTS valid_to date;

UPDATE public.legal_parameters
   SET valid_to = '2028-12-31'
 WHERE code = 'IDPC_RATE_PROPYME' AND valid_from = '2028-01-01';
