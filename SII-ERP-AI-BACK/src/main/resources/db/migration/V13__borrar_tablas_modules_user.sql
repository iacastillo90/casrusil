-- V13 (ronda de limpieza post ola 1): borra las tablas del modelo de usuarios
-- paralelo de modules/user, retirado en el PR #51 (commit 6637e3e). Ver
-- coordinacion/DECISIONES-P6-PLATAFORMA.md, "Pendiente o para decidir".
--
-- Antes de escribir esta migración se confirmó con grep que ningún código Java,
-- configuración ni migración posterior a V2 usa estas tablas:
--   - Ninguna entidad JPA mapea public.organizations, public.roles, public.users
--     ni public.user_roles (la única entidad "users" es sso.users).
--   - Solo V1 (creación) y V2 (siembra) las nombran; V3 a V12 no.
--   - La única FK hacia ellas es la de public.user_roles.
-- El login usa sso.users y sso.company_memberships (V7); no se toca el esquema sso.
--
-- Orden: primero la tabla puente (tiene las FK), después las demás.

DROP TABLE IF EXISTS public.user_roles;
DROP TABLE IF EXISTS public.users;
DROP TABLE IF EXISTS public.roles;
DROP TABLE IF EXISTS public.organizations;
