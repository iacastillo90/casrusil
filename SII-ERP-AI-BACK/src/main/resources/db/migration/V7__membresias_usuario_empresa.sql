-- P6 (AUDITORIA-BACKEND §7): un usuario podía tener UNA sola empresa (sso.users.company_id)
-- y UN solo rol. El canal de venta son contadores con varias empresas, cada una con un rol
-- distinto, así que se agrega la membresía usuario-empresa con rol por empresa.
--
-- NOMBRE PROVISIONAL: se renumera con la siguiente versión libre justo antes del push.
--
-- Reglas:
--   * sso.company_memberships es la fuente de verdad de "a qué empresas entra el usuario y
--     con qué rol". El JWT lleva la empresa activa y el rol de esa membresía; CompanyContext
--     sigue saliendo solo del JWT.
--   * sso.users.company_id y sso.users.role se conservan: son la empresa y el rol por defecto
--     al iniciar sesión (y el código previo los sigue leyendo). No se borran para no perder
--     datos ni romper bases ya desplegadas.
--   * Una membresía desactivada (is_active = false) no permite entrar ni cambiar a esa
--     empresa; el usuario sigue pudiendo entrar a sus otras empresas.
--
-- Backfill: cada usuario existente pasa a tener una membresía con su empresa y rol actuales,
-- con su mismo estado activo/inactivo. Un usuario cuya empresa ya no existe no recibe
-- membresía (antes tampoco podía iniciar sesión: el login fallaba con "Empresa no encontrada").

CREATE TABLE IF NOT EXISTS sso.company_memberships (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    company_id uuid NOT NULL,
    role character varying(255) NOT NULL,
    is_active boolean NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    CONSTRAINT company_memberships_pkey PRIMARY KEY (id),
    CONSTRAINT uq_company_memberships_user_company UNIQUE (user_id, company_id),
    CONSTRAINT fk_company_memberships_user FOREIGN KEY (user_id) REFERENCES sso.users(id),
    CONSTRAINT fk_company_memberships_company FOREIGN KEY (company_id) REFERENCES sso.companies(id),
    CONSTRAINT company_memberships_role_check CHECK (((role)::text = ANY ((ARRAY['ADMIN'::character varying, 'ACCOUNTANT'::character varying, 'TREASURER'::character varying, 'HR'::character varying, 'SALES'::character varying, 'OPERATIONS'::character varying, 'AUDITOR'::character varying, 'USER'::character varying, 'B2B_CLIENT'::character varying])::text[])))
);

CREATE INDEX IF NOT EXISTS idx_company_memberships_company
    ON sso.company_memberships USING btree (company_id);

INSERT INTO sso.company_memberships (id, user_id, company_id, role, is_active, created_at)
SELECT gen_random_uuid(), u.id, u.company_id, u.role, u.is_active, u.created_at
  FROM sso.users u
  JOIN sso.companies c ON c.id = u.company_id
ON CONFLICT (user_id, company_id) DO NOTHING;

COMMENT ON TABLE sso.company_memberships IS
    'Membresía usuario-empresa con rol por empresa (P6). Fuente de verdad de las empresas a las que entra un usuario.';
COMMENT ON COLUMN sso.users.company_id IS
    'Empresa por defecto al iniciar sesión. Las empresas del usuario están en sso.company_memberships.';
COMMENT ON COLUMN sso.users.role IS
    'Rol en la empresa por defecto (compatibilidad). El rol vigente por empresa está en sso.company_memberships.';
