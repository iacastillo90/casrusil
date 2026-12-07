# Decisiones P6 — Plataforma multiempresa (ronda de cierre de deuda)

Fecha: 2026-12-01 · Decidido por el dueño (Iván) · Implementado por A5 (PR #48 y su PR siguiente).

> **Cambia `Doc/DESIGN.md` §5.** `Doc/DESIGN.md` vive fuera del repositorio (copia local del
> dueño), así que se anota aquí qué cambia; hay que actualizar esa sección a mano.

## Qué cambia respecto de DESIGN.md §5

1. **Un usuario, varias empresas.** El usuario ya no pertenece a una sola empresa. La tabla
   `sso.company_memberships` (V7) guarda usuario, empresa, rol y si está activa.
   `sso.users.company_id` y `sso.users.role` quedan solo como empresa y rol por defecto al
   iniciar sesión.
2. **Rol por empresa y vigente en cada petición.** El JWT lleva la empresa activa;
   `CompanyContext` sigue saliendo solo del JWT. El **rol se lee de la membresía en cada
   petición** (`SecurityFilter`). Por eso, al quitar a un usuario de una empresa su token deja
   de servir al instante, y un cambio de rol rige sin esperar a que el token venza. Si la base
   de datos falla, se usa el rol firmado en el token y queda registrado.
3. **Cambio de empresa:** `POST /api/v1/auth/switch-company {membershipId}`. El cliente nunca
   envía un id de empresa. **Alta de otra empresa:** `POST /api/v1/auth/companies` (el usuario
   queda ADMIN). `GET /api/v1/auth/me` lista las empresas con su rol.
4. **Invitaciones** a una empresa existente, para un email nuevo o para una cuenta existente
   (se pide su contraseña actual), con listado y anulación por empresa.
5. **Emisor:** al emitir, el backend toma siempre el emisor (RUT y razón social) de la empresa
   de la sesión. `GET /api/v1/company/profile` es de solo lectura con los datos del emisor para
   ACCOUNTANT y SALES; ADMIN sigue viendo y editando el perfil completo.
6. **Componentes retirados** (quedan en la historia de git):
   - `SII-ERP-B2B-SERVICE`: microservicio sin controllers, que no llamaba al core y cuya
     entidad no coincidía con el esquema. El portal B2B es el módulo `b2b` del backend
     principal (`/api/v1/b2b/orders`). También se quitó su job de `backend-ci.yml`. En
     `docker-compose.staging.yml`, el servicio `backend` se construía por error desde esa
     carpeta y ahora se construye desde `SII-ERP-AI-BACK`.
   - `modules/user` (organizaciones, roles con permisos, `/api/v1/users`, `/roles`,
     `/organizations`): era un segundo modelo de usuarios paralelo a `sso`, apagado por flag y
     fuera del login. Sus tablas (`public.organizations`, `public.roles`, `public.users` y
     afines) **no se borran** para no destruir datos; quedan sin uso y se pueden eliminar en
     una migración futura si el dueño lo decide.

## Pendiente o para decidir
- ~~Borrar con una migración las tablas huérfanas de `modules/user`.~~ Hecho en V13
  (`V13__borrar_tablas_modules_user.sql`, rama `chore/limpieza-ola-1`).
- `docker-compose.staging.yml` usa `SPRING_JPA_HIBERNATE_DDL_AUTO=update` mientras el resto usa
  Flyway con `validate`. No se tocó en esta ronda.
- Front: la constante `USERS` de `SII-ERP-AI-FRONT/src/lib/constants.ts` apunta a
  `/api/v1/users`, que ya no existe (no tiene uso conocido).
