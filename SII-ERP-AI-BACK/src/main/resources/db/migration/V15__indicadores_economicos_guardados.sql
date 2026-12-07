-- V15 (ola 2, B24): último valor conocido de cada indicador económico.
--
-- Antes, si mindicador.cl no respondía, el backend devolvía UF 36.500 y USD 980
-- fijos con source "mindicador.cl", y el encabezado los mostraba como reales.
-- Ahora cada consulta exitosa guarda el valor con la fecha que informa la fuente;
-- si la fuente falla se devuelve el último valor guardado con esa fecha (y marcado
-- como no actualizado) o, si nunca se obtuvo, "no disponible". Nunca un valor fijo.

CREATE TABLE IF NOT EXISTS public.economic_indicator_values (
    code        character varying(16)  NOT NULL,
    value_date  date                   NOT NULL,
    value       numeric(19,4)          NOT NULL,
    source      character varying(64)  NOT NULL,
    fetched_at  timestamp(6) with time zone NOT NULL,
    CONSTRAINT economic_indicator_values_pkey PRIMARY KEY (code, value_date)
);

COMMENT ON TABLE public.economic_indicator_values IS
    'Valores de UF, dólar y UTM tal como los informó la fuente, con su fecha (B24). Sin datos inventados.';
COMMENT ON COLUMN public.economic_indicator_values.value_date IS
    'Fecha del valor según la fuente (campo "fecha" de mindicador.cl), no la fecha de consulta.';
COMMENT ON COLUMN public.economic_indicator_values.fetched_at IS
    'Última vez que se obtuvo este valor de la fuente.';
