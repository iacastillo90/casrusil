import api from '@/lib/axios';
import { useAuthStore } from '@/features/auth/stores/auth.store';
import type { Invoice } from '../types/invoice.types';
import { siiStatusOf } from '@/lib/status-labels';

export interface InvoiceListParams {
    page?: number;
    pageSize?: number;
    status?: string;
}

export interface InvoiceListResponse {
    invoices: Invoice[];
    total: number;
    page: number;
    pageSize: number;
}

interface InvoiceApiDto {
    id: string;
    folio: number;
    status: string;
    issuerRut: string;
    receiverRut: string;
    receiverName?: string | null;
    businessName: string;
    date: string;
    dueDate?: string;
    /** CONTADO, DOCUMENTO o PLAZO_LEGAL_30_DIAS (B33, H1). */
    dueDateSource?: string | null;
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    transactionType?: 'SALE' | 'PURCHASE';
    items?: InvoiceLineApiDto[];
    /** SII_SYNC (RCV), MANUAL_IMPORT (CSV/XML) o DTE_EMISSION (emitido aquí). */
    origin?: string | null;
    /** `Invoice.isOwnEmission()` del backend. */
    ownEmission?: boolean;
    /** PENDIENTE / ENVIADO / … (ciclo del DTE propio). */
    dteStatus?: string | null;
}

interface InvoiceLineApiDto {
    lineNumber?: number;
    itemName?: string;
    itemCode?: string | null;
    quantity?: number;
    price?: number;
    amount?: number;
    unit?: string;
}

/**
 * Modelo que produce el formulario de emisión (pasos Receptor → Líneas →
 * Totales → Revisar). Los mapeadores `toCreateInvoiceRequest` y
 * `toUpdateInvoiceRequest` lo traducen al contrato exacto del backend.
 */
export interface InvoiceFormModel {
    tipoDte: 33 | 39;
    rutEmisor: string;
    razonSocialEmisor: string;
    rutReceptor: string;
    razonSocialReceptor: string;
    /** Fecha en formato yyyy-MM-dd. */
    fechaEmision: string;
    lines: InvoiceFormLine[];
}

export interface InvoiceFormLine {
    description: string;
    quantity: number;
    unitPrice: number;
}

/** Contrato de POST /api/v1/invoices (InvoiceController.CreateInvoiceRequest). */
export interface CreateInvoiceRequest {
    tipoDte: number;
    rutEmisor: string;
    rutReceptor: string;
    /** Razón social del receptor (requerida por el SII). */
    razonSocialReceptor?: string;
    razonSocialEmisor: string;
    fechaEmision: string;
    montoNeto: number;
    montoIva: number;
    montoTotal: number;
    lines: {
        description: string;
        quantity: number;
        unitPrice: number;
    }[];
}

/** Contrato de PUT /api/v1/invoices/{id} (UpdateInvoiceRequest). */
export interface UpdateInvoiceRequest {
    type: 'FACTURA' | 'BOLETA';
    clientRut: string;
    lines: {
        description: string;
        quantity: number;
        unitPrice: number;
        lineTotal: number;
    }[];
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    issueDate: string;
    folio: number;
    status: string;
    issuerRut: string;
    /** Campo del contrato de actualización; el backend lo mapea a business_name. */
    recipientName?: string;
}

export interface InvoiceTotals {
    neto: number;
    iva: number;
    total: number;
}

export const IVA_RATE = 0.19;

/**
 * Deja el RUT en el formato que valida el backend (`^\d{1,8}-[\dkK]$`):
 * quita puntos y espacios, conserva el guión.
 */
export const cleanRut = (rut: string): string =>
    (rut ?? '').replace(/\./g, '').replace(/\s+/g, '').trim();

/** Mismo patrón que `@Pattern` del backend. */
export const isValidRutFormat = (rut: string): boolean => /^\d{1,8}-[\dkK]$/.test(cleanRut(rut));

/** Redondea al peso chileno (CLP) y calcula IVA 19%. */
export const computeInvoiceTotals = (lines: InvoiceFormLine[]): InvoiceTotals => {
    const neto = Math.round(
        lines.reduce((sum, line) => sum + Number(line.quantity) * Number(line.unitPrice), 0),
    );
    const iva = Math.round(neto * IVA_RATE);
    return { neto, iva, total: neto + iva };
};

/**
 * Traduce el formulario al request EXACTO de creación.
 * No incluye `folio`: el backend lo asigna desde el CAF.
 */
export const toCreateInvoiceRequest = (form: InvoiceFormModel): CreateInvoiceRequest => {
    const totals = computeInvoiceTotals(form.lines);
    return {
        tipoDte: form.tipoDte,
        rutEmisor: cleanRut(form.rutEmisor),
        rutReceptor: cleanRut(form.rutReceptor),
        razonSocialReceptor: form.razonSocialReceptor?.trim() || undefined,
        razonSocialEmisor: form.razonSocialEmisor.trim(),
        fechaEmision: form.fechaEmision,
        montoNeto: totals.neto,
        montoIva: totals.iva,
        montoTotal: totals.total,
        lines: form.lines.map((line) => ({
            description: line.description.trim(),
            quantity: Number(line.quantity),
            unitPrice: Number(line.unitPrice),
        })),
    };
};

/** Traduce el formulario al request EXACTO de actualización. */
export const toUpdateInvoiceRequest = (
    form: InvoiceFormModel,
    original: Invoice,
): UpdateInvoiceRequest => {
    const totals = computeInvoiceTotals(form.lines);
    return {
        type: form.tipoDte === 39 ? 'BOLETA' : 'FACTURA',
        clientRut: cleanRut(form.rutReceptor),
        lines: form.lines.map((line) => ({
            description: line.description.trim(),
            quantity: Number(line.quantity),
            unitPrice: Number(line.unitPrice),
            lineTotal: Math.round(Number(line.quantity) * Number(line.unitPrice)),
        })),
        netAmount: totals.neto,
        taxAmount: totals.iva,
        totalAmount: totals.total,
        issueDate: form.fechaEmision,
        folio: original.folio,
        status: original.status,
        issuerRut: original.issuerRut,
        // `recipientName` en el PUT del backend sobrescribe `business_name`
        // (razón social del emisor), así que no se envía.
        recipientName: undefined,
    };
};

/** Marcador que la importación RCV guarda en lugar del RUT propio (B11). */
const RUT_PROPIO_PLACEHOLDER = 'EMPRESA_PROPIA';

interface OwnCompany {
    rut: string;
    name: string;
}

/** Empresa activa según la sesión (`/auth/me` la deja en el store). */
const getOwnCompany = (): OwnCompany => {
    const { companyId, companies } = useAuthStore.getState();
    const company = companies.find((item) => item.id === companyId) ?? companies[0];
    return { rut: company?.rut ?? '', name: company?.razonSocial ?? '' };
};

const ownRutOr = (rut: string | null | undefined, own: OwnCompany): string =>
    !rut || rut === RUT_PROPIO_PLACEHOLDER ? own.rut : rut;

/**
 * Normaliza emisor, receptor y contraparte según el libro.
 *
 * <p>
 * `businessName` cambia de significado según el origen (B11): en un documento
 * creado desde la app es la razón social del EMISOR (la empresa) y el cliente
 * viene en `receiverName`; en uno importado del RCV es la CONTRAPARTE. Por eso
 * no se usa `businessName` como emisor a ciegas (F4):
 * </p>
 * <ul>
 * <li>Venta (documento propio): emisor = la empresa de la sesión; receptor =
 * `receiverName`, o `businessName` si no viene y no es la propia empresa.</li>
 * <li>Compra: emisor = el proveedor (`businessName`, `issuerRut`); receptor = la
 * empresa.</li>
 * </ul>
 */
export interface SaleCounterpartySource {
    businessName?: string | null;
    receiverName?: string | null;
    origin?: string | null;
    ownEmission?: boolean;
}

/**
 * Razón social del cliente de una venta (F41). En un documento emitido aquí
 * `businessName` es la propia empresa y el cliente viene en `receiverName`; en
 * uno importado del RCV `businessName` es el cliente. Nunca devuelve la razón
 * social de la empresa de la sesión.
 */
export const saleCounterpartyName = (dto: SaleCounterpartySource, ownName = ''): string => {
    const receiverName = (dto.receiverName ?? '').trim();
    if (receiverName) return receiverName;
    const businessName = (dto.businessName ?? '').trim();
    const ownEmission = dto.ownEmission ?? dto.origin === 'DTE_EMISSION';
    if (!businessName || ownEmission) return '';
    if (ownName && businessName.toLowerCase() === ownName.trim().toLowerCase()) return '';
    return businessName;
};

const resolveParties = (dto: InvoiceApiDto, own: OwnCompany) => {
    const businessName = (dto.businessName ?? '').trim();

    if (dto.transactionType === 'PURCHASE') {
        const issuerRut = dto.issuerRut === RUT_PROPIO_PLACEHOLDER ? '' : dto.issuerRut;
        return {
            issuerRut,
            issuerName: businessName,
            recipientRut: ownRutOr(dto.receiverRut, own),
            recipientName: own.name,
            counterpartyRut: issuerRut,
            counterpartyName: businessName,
        };
    }

    const recipientName = saleCounterpartyName(dto, own.name);
    return {
        issuerRut: ownRutOr(dto.issuerRut, own),
        issuerName: own.name || ((dto.receiverName ?? '').trim() ? businessName : ''),
        recipientRut: dto.receiverRut === RUT_PROPIO_PLACEHOLDER ? '' : dto.receiverRut,
        recipientName,
        counterpartyRut: dto.receiverRut === RUT_PROPIO_PLACEHOLDER ? '' : dto.receiverRut,
        counterpartyName: recipientName,
    };
};

const mapInvoice = (dto: InvoiceApiDto, own: OwnCompany = getOwnCompany()): Invoice => {
    const ownEmission = dto.ownEmission ?? dto.origin === 'DTE_EMISSION';
    return {
    id: dto.id,
    folio: dto.folio,
    status: dto.status,
    displayStatus: siiStatusOf({ origin: dto.origin, dteStatus: dto.dteStatus, ownEmission }),
    origin: dto.origin ?? undefined,
    ownEmission,
    dteStatus: dto.dteStatus ?? undefined,
    ...resolveParties(dto, own),
    lines: (dto.items ?? []).map((item) => ({
        id: item.lineNumber != null ? String(item.lineNumber) : '',
        description: item.itemName ?? '',
        quantity: item.quantity ?? 0,
        unitPrice: item.price ?? 0,
        lineTotal: item.amount ?? 0,
    })),
    netAmount: dto.netAmount,
    taxAmount: dto.taxAmount,
    totalAmount: dto.totalAmount,
    issueDate: dto.date,
    dueDate: dto.dueDate,
    dueDateSource: dto.dueDateSource ?? undefined,
    transactionType: dto.transactionType,
    };
};

export const invoiceService = {
    /**
     * Lista de facturas de la empresa.
     * El backend devuelve un arreglo plano; se normaliza al modelo del frontend.
     */
    getInvoices: async (params?: InvoiceListParams): Promise<InvoiceListResponse> => {
        const { data } = await api.get<InvoiceApiDto[]>('/invoices', { params });
        const own = getOwnCompany();
        const invoices = (data ?? []).map((dto) => mapInvoice(dto, own));

        return {
            invoices,
            total: invoices.length,
            page: params?.page ?? 1,
            pageSize: params?.pageSize ?? invoices.length,
        };
    },

    /**
     * Detalle de una factura por id.
     */
    getInvoice: async (id: string): Promise<Invoice | null> => {
        const { data } = await api.get<InvoiceApiDto | null>(`/invoices/${id}`);
        return data ? mapInvoice(data) : null;
    },

    /**
     * Envía la factura por email al destinatario indicado.
     */
    sendInvoice: async (id: string, email: string): Promise<void> => {
        await api.post(`/invoices/${id}/send`, null, { params: { email } });
    },

    /**
     * Crea una nueva factura con el contrato exacto del backend.
     */
    /**
     * Emite un documento. `idempotencyKey` viaja en el header
     * `Idempotency-Key`: un reintento con la misma clave no debe consumir otro
     * folio (el backend lo garantiza; ver issue #40 / A2.6).
     */
    createInvoice: async (request: CreateInvoiceRequest, idempotencyKey?: string): Promise<Invoice> => {
        const { data } = await api.post<InvoiceApiDto>('/invoices', request, {
            headers: idempotencyKey ? { 'Idempotency-Key': idempotencyKey } : undefined,
        });
        return mapInvoice(data);
    },

    /**
     * Actualiza una factura existente con el contrato exacto del backend.
     */
    updateInvoice: async (id: string, request: UpdateInvoiceRequest): Promise<Invoice> => {
        const { data } = await api.put<InvoiceApiDto>(`/invoices/${id}`, request);
        return mapInvoice(data);
    },
};
