-- Régimen tributario y tasa de PPM de cada empresa. Sin fila, la empresa usa Pro Pyme General
-- (art. 14 D N°3) con la tasa legal de PPM de cada mes. ppm_rate nulo = usar la tasa legal
-- (0,125 % entre agosto 2025 y diciembre 2027 según la Circular SII 53/2025).
CREATE TABLE IF NOT EXISTS company_tax_settings (
    company_id uuid PRIMARY KEY,
    tax_regime varchar(30) NOT NULL,
    ppm_rate numeric(6,3),
    updated_at timestamp with time zone NOT NULL DEFAULT now()
);
