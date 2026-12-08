import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import api from '@/lib/axios';
import { httpStatusOf } from '@/lib/api';

/** Régimen tributario del backend (`annual_close.domain.model.TaxRegime`). */
export type TaxRegime =
    | 'REGIME_14A_SEMI_INTEGRADO'
    | 'REGIME_14D3_PROPYME_GENERAL'
    | 'REGIME_14D8_PROPYME_TRANSPARENTE'
    | 'REGIME_RENTA_PRESUNTA';

export const TAX_REGIME_LABELS: Record<TaxRegime, string> = {
    REGIME_14A_SEMI_INTEGRADO: 'Régimen general semi integrado (14 A)',
    REGIME_14D3_PROPYME_GENERAL: 'Pro Pyme general (14 D N°3)',
    REGIME_14D8_PROPYME_TRANSPARENTE: 'Pro Pyme transparente (14 D N°8)',
    REGIME_RENTA_PRESUNTA: 'Renta presunta',
};

/** `GET/PUT /annual-close/tax-profile`. `ppmRate` es una fracción (0.0025 = 0,25%). */
export interface TaxProfile {
    companyId?: string;
    regime: TaxRegime;
    ppmRate: number;
}

export const TAX_PROFILE_QUERY_KEY = ['annual-close', 'tax-profile'] as const;

/**
 * Perfil tributario de la empresa activa. Un 404 significa "todavía no
 * existe" y se devuelve como `null` (no es un error de la pantalla).
 */
export function useTaxProfile() {
    return useQuery<TaxProfile | null>({
        queryKey: TAX_PROFILE_QUERY_KEY,
        queryFn: async () => {
            try {
                const { data } = await api.get<TaxProfile>('/annual-close/tax-profile');
                return data;
            } catch (error) {
                if (httpStatusOf(error) === 404) return null;
                throw error;
            }
        },
        retry: false,
    });
}

export function useSaveTaxProfile() {
    const queryClient = useQueryClient();
    return useMutation({
        mutationFn: async (profile: { regime: TaxRegime; ppmRate: number }) => {
            const { data } = await api.put<TaxProfile>('/annual-close/tax-profile', profile);
            return data;
        },
        onSuccess: (data) => {
            queryClient.setQueryData(TAX_PROFILE_QUERY_KEY, data);
        },
    });
}

/** "0,25" o "0.25" (porcentaje) → 0.0025. Devuelve null si no es válido. */
export function parsePpmPercent(input: string): number | null {
    const normalized = input.trim().replace(/\s|%/g, '').replace(',', '.');
    if (normalized === '') return 0;
    if (!/^\d+(\.\d+)?$/.test(normalized)) return null;
    const percent = Number(normalized);
    if (!Number.isFinite(percent) || percent < 0 || percent >= 100) return null;
    // Redondeo a 6 decimales para evitar 0.0025000000000000005.
    return Math.round((percent / 100) * 1_000_000) / 1_000_000;
}

/** 0.0025 → "0,25" */
export function formatPpmPercent(fraction: number | null | undefined): string {
    if (fraction == null) return '';
    const percent = Math.round(Number(fraction) * 100 * 10_000) / 10_000;
    return String(percent).replace('.', ',');
}
