# Migraciones de base de datos

Desde diciembre de 2026 el esquema lo aplica **Flyway** al arrancar el backend. Los archivos
están en `src/main/resources/db/migration/`.

| Archivo | Qué es |
|---|---|
| `V1__esquema_base.sql` | El antiguo `schema.sql`. Idempotente: crea lo que falte y no toca lo que existe. |
| `V2__...`, `V3__...` | Cambios futuros. Uno por cambio, nunca editar uno ya desplegado. |

## Primera vez en una base que ya existe (el VPS)

La base de producción se creó con `schema.sql` y no tiene la tabla `flyway_schema_history`.
La configuración (`application.properties`) trae:

```
spring.flyway.baseline-on-migrate=true
spring.flyway.baseline-version=0
```

Al primer arranque Flyway ve una base con tablas y sin historial, la marca en la versión 0 y
ejecuta el V1. Como el V1 es idempotente, solo agrega lo que falte (por ejemplo las columnas y
tablas de las fases de diciembre). Pasos:

1. Respaldar la base: `pg_dump -Fc -h HOST -U USUARIO BASE > respaldo-$(date +%F).dump`
2. Desplegar el backend. En el log debe aparecer `Successfully baselined schema "public" with version: 0`
   y luego `Successfully applied 1 migration ... now at version v1`.
3. Correr a mano `2026-12-plan-de-cuentas-6-digitos.sql` (más abajo) y revisar sus SELECT de control.

Si el arranque falla en Flyway, el backend no levanta y la base queda como estaba antes del V1
fallido (cada migración corre en una transacción). Se restaura el respaldo solo si hace falta.

## Scripts que se corren a mano

- `2026-12-plan-de-cuentas-6-digitos.sql`: cambia los códigos de cuenta con puntos a los de
  6 dígitos. No va en Flyway porque necesita revisión del contador (ver su encabezado).

## `historico-sin-uso/`

Cuatro migraciones antiguas que estaban en `db/migration` pero nunca se ejecutaron (Flyway no
estaba en el proyecto). Lo que servía de ellas ya estaba en `schema.sql`; `V4` además creaba
tablas `users`, `roles` y `organizations` en `public` que el sistema no usa. Se guardan solo
como registro y no deben volver a `db/migration`.
