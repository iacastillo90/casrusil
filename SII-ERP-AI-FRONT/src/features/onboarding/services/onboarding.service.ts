import { api, httpStatusOf } from '@/lib/api';
import { apiErrorCodeOf, apiErrorMessage } from '@/lib/api-errors';

/** Datos fiscales que exige la emisión de DTE. */
export interface CompanyOnboardingData {
    razonSocial: string;
    email: string;
    direccion: string;
    giro: string;
    acteco: string;
    comuna: string;
}

/** Resultado del guardado: qué falta para poder emitir. */
export interface OnboardingStatus {
    razonSocial: string;
    missingFields: string[];
    emissionReady: boolean;
}

/**
 * Datos públicos del certificado cargado (nunca incluye la contraseña). El
 * titular es una persona natural: el representante legal o un firmante
 * autorizado (D8). `rut` se mantiene por compatibilidad y es igual a `signerRut`.
 */
export interface CertificateInfo {
    rut?: string;
    signerRut?: string | null;
    signerName?: string | null;
    validUntil: string | null;
    /** El titular tiene el mismo RUT que la empresa (empresa individual). */
    signerIsCompany?: boolean | null;
}

/** Estado del certificado de la empresa (`GET /company/onboarding/certificate`). */
export interface CertificateStatus extends CertificateInfo {
    configured: boolean;
}

/** RUT del firmante del certificado, con o sin el campo nuevo. */
export const certificateSignerRut = (info: CertificateInfo) => info.signerRut ?? info.rut ?? null;

/** Error de negocio devuelto por el backend (400/422). */
interface ApiErrorBody {
    message?: string;
    missingFields?: string[];
}

function messageFrom(error: unknown): string {
    const fallback = 'No se pudo completar la operación. Intenta nuevamente.';
    // Por código estable (CERTIFICATE_*, D8); si no hay, el mensaje del backend.
    if (apiErrorCodeOf(error)) return apiErrorMessage(error, fallback);
    const body = (error as { response?: { data?: ApiErrorBody } })?.response?.data;
    return body?.message ?? fallback;
}

/**
 * Certificado vigente de la empresa de la sesión. `null` si el backend todavía
 * no expone esta consulta (404/405) o no se pudo leer: la pantalla sigue
 * funcionando sin ese dato.
 */
export async function getCertificateStatus(): Promise<CertificateStatus | null> {
    try {
        const { data } = await api.get<CertificateStatus>('/company/onboarding/certificate');
        return data ?? null;
    } catch (error) {
        const status = httpStatusOf(error);
        if (status === 404 || status === 405 || status === 403) return null;
        throw new Error(messageFrom(error));
    }
}

/**
 * Guarda los datos fiscales de la empresa.
 *
 * @param data razón social, email, dirección, giro, acteco y comuna
 * @returns campos faltantes y si la empresa ya puede emitir
 */
export async function saveCompanyData(data: CompanyOnboardingData): Promise<OnboardingStatus> {
    try {
        const { data: status } = await api.post<OnboardingStatus>('/company/onboarding', data);
        return status;
    } catch (error) {
        throw new Error(messageFrom(error));
    }
}

/**
 * Sube el certificado .p12 cifrado en tránsito y validado por el backend.
 *
 * <p>La contraseña sólo viaja en este request: no se persiste en el cliente.</p>
 *
 * @param file archivo PKCS#12
 * @param password contraseña del certificado
 * @returns RUT del titular y fecha de vencimiento
 */
export async function uploadCertificate(file: File, password: string): Promise<CertificateInfo> {
    const formData = new FormData();
    formData.append('file', file);
    formData.append('password', password);

    try {
        const { data } = await api.post<CertificateInfo>('/company/onboarding/certificate', formData, {
            headers: { 'Content-Type': 'multipart/form-data' },
        });
        return data;
    } catch (error) {
        throw new Error(messageFrom(error));
    }
}

/** Campos del backend que corresponden a cada input del formulario. */
export const MISSING_FIELD_TO_FORM: Record<string, keyof CompanyOnboardingData> = {
    'razón social': 'razonSocial',
    'giro': 'giro',
    'acteco': 'acteco',
    'comuna': 'comuna',
    'dirección': 'direccion',
};
