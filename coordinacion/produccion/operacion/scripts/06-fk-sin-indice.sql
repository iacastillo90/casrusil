-- A5 — claves foráneas cuya(s) columna(s) no encabezan ningún índice, y tablas sin clave primaria.
select c.conrelid::regclass as tabla, string_agg(a.attname, ',' order by x.n) as columnas, c.confrelid::regclass as referencia
from pg_constraint c
cross join lateral unnest(c.conkey) with ordinality x(attnum, n)
join pg_attribute a on a.attrelid = c.conrelid and a.attnum = x.attnum
where c.contype = 'f'
  and not exists (select 1 from pg_index i where i.indrelid = c.conrelid
                  and (i.indkey::int2[])[0:cardinality(c.conkey)-1] @> c.conkey and (i.indkey::int2[])[0] = c.conkey[1])
group by c.conrelid, c.confrelid, c.conname order by 1;
select n.nspname || '.' || t.relname as tabla_sin_pk from pg_class t join pg_namespace n on n.oid = t.relnamespace
where t.relkind = 'r' and n.nspname not in ('pg_catalog','information_schema')
  and not exists (select 1 from pg_constraint c where c.conrelid = t.oid and c.contype = 'p') order by 1;
