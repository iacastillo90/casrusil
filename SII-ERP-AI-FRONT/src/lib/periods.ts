/**
 * Los últimos `count` meses hasta el de `today` (incluido), del más reciente al
 * más antiguo. Cada fecha queda en el día 1 de su mes.
 *
 * Se fija el día 1 antes de restar meses: con `setMonth` sobre un día 29-31 el
 * mes de destino puede no tener ese día y JavaScript salta al mes siguiente
 * (30 nov - 9 meses = "30 feb" → 2 mar), con lo que un mes se repite y otro falta.
 */
export function lastMonths(count: number, today: Date = new Date()): Date[] {
    return Array.from({ length: count }, (_, i) => {
        const d = new Date(today.getFullYear(), today.getMonth(), 1);
        d.setMonth(d.getMonth() - i);
        return d;
    });
}
