-- V14 (ronda de limpieza post ola 1): IDPCCalculatorService y la retención de
-- honorarios leen ahora la tasa de legal_parameters (V9). Estas filas cubren los
-- años que el código fijo ya calculaba y V9 no traía, para no cambiar resultados.
-- valid_from = 1 de enero del año comercial (misma convención que V9).

-- SII, "¿Qué tasas de Impuesto de Primera Categoría se aplican desde el año 1977
-- en adelante?": Pro Pyme art. 14 D N°3, 10% en los años comerciales 2020 a 2023.
-- https://www.sii.cl/preguntas_frecuentes/declaracion_renta/001_140_4708.htm
INSERT INTO public.legal_parameters (code, valid_from, value, unit, source) VALUES
 ('IDPC_RATE_PROPYME', '2020-01-01', 0.10, 'RATE', 'SII preguntas frecuentes 001_140_4708: Pro Pyme art. 14 D N°3, 10% años comerciales 2020-2023')
ON CONFLICT (code, valid_from) DO NOTHING;

-- Retención de boletas de honorarios (Ley 21.133, alza de 0,75 puntos al año).
-- 2025: SII, noticia 26-12-2025 ("se eleva desde 14,5%"):
--   https://www.sii.cl/noticias/2025/261225noti01smn.htm
-- 2024: ChileCompra, "Se actualizan los porcentajes de retención..." (enero 2024), 13,75%:
--   https://www.chilecompra.gob.cl/2024/01/se-actualizan-los-porcentajes-de-retencion-de-impuestos-en-la-emision-de-ordenes-de-compra-de-honorarios/
INSERT INTO public.legal_parameters (code, valid_from, value, unit, source) VALUES
 ('FEES_RETENTION_RATE', '2024-01-01', 0.1375, 'RATE', 'ChileCompra ene-2024: retención boletas de honorarios 13,75% desde 01-01-2024'),
 ('FEES_RETENTION_RATE', '2025-01-01', 0.145,  'RATE', 'SII noticia 26-12-2025: retención boletas de honorarios 14,5% en 2025')
ON CONFLICT (code, valid_from) DO NOTHING;
