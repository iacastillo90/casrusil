/**
 * Roles que existen en el backend (UserRole). La invitación ofrece exactamente estos, así el rol
 * que se elige es el que el usuario recibe.
 */
export const USER_ROLES = ['ADMIN', 'ACCOUNTANT', 'TREASURER', 'HR', 'SALES', 'OPERATIONS', 'AUDITOR', 'USER'] as const;

export type BackendUserRole = (typeof USER_ROLES)[number];

export const ROLE_INFO: Record<BackendUserRole, { label: string; description: string }> = {
    ADMIN: { label: 'Administrador', description: 'Acceso total: empresa, usuarios y todos los módulos.' },
    ACCOUNTANT: { label: 'Contador', description: 'Contabilidad, impuestos, SII, cierres, facturación y reportes.' },
    TREASURER: { label: 'Tesorero', description: 'Tesorería, bancos y conciliaciones.' },
    HR: { label: 'Recursos humanos', description: 'Fichas de trabajadores y remuneraciones.' },
    SALES: { label: 'Ventas', description: 'CRM, cotizaciones, facturación y punto de venta.' },
    OPERATIONS: { label: 'Operaciones', description: 'Inventario, bodega, compras, activos fijos y proyectos.' },
    AUDITOR: { label: 'Auditor', description: 'Solo lectura de auditoría, cumplimiento y reportes.' },
    USER: { label: 'Usuario básico', description: 'Lectura general y su propio autoservicio (liquidaciones).' },
};

/** Etiqueta en español; un rol desconocido (o el antiguo VIEWER) se muestra como usuario básico. */
export function roleLabel(role: string | null | undefined): string {
    if (role && role in ROLE_INFO) {
        return ROLE_INFO[role as BackendUserRole].label;
    }
    return ROLE_INFO.USER.label;
}
