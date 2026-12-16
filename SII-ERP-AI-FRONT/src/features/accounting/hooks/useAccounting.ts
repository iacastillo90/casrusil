import { useQuery } from '@tanstack/react-query';
import { accountingService } from '../services/accounting.service';
import type { AuditAlert } from '../components/AuditAlertsList';

/** Libro diario del rango de fechas indicado. */
export const useLedger = (from: Date, to: Date) => {
    return useQuery({
        queryKey: ['journal-entries', from.toDateString(), to.toDateString()],
        queryFn: () => accountingService.getJournalEntries(from, to),
    });
};

export const useAuditAlerts = (): { data: AuditAlert[]; isLoading: boolean; error: unknown } => {
    // Pendiente: las alertas de auditoría (GET /audit/alerts) son solo para ADMIN y AUDITOR; la
    // campana se muestra a todos. Mientras no se filtre por rol, la campana no muestra alertas.
    return { data: [], isLoading: false, error: null };
};
