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
    /** 33 factura afecta, 34 factura exenta, 39 boleta. */
    tipoDte: 33 | 34 | 39;
    rutEmisor: string;
    razonSocialEmisor: string;
    rutReceptor: string;
    razonSocialReceptor: string;
    /** Fecha en formato yyyy-MM-dd. */
    fechaEmision: string;
    lines: InvoiceFormLine[];
    /** D12: borrador (desde una cotización aceptada) que se emite con este documento. */
    draftId?: string;
}

export interface InvoiceFormLine {
    description: string;
    quantity: number;
    /** Precio unitario NETO (sin IVA). */
    unitPrice: number;
    /** Línea exenta o no afecta de IVA (D12). En una factura 34 todas lo son. */
    exento?: boolean;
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
        exento?: boolean;
    }[];
    /** D12: emite el borrador creado desde una cotización. */
    draftId?: string;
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
    /** Neto afecto a IVA. */
    neto: number;
    /** Monto exento o no afecto (sin IVA). */
    exento: number;
    iva: number;
    total: number;
}

/** Tipo de DTE que corresponde a las líneas (D12): 34 si TODAS son exentas, si no 33. */
export const deduceTipoDte = (lines: Pick<InvoiceFormLine, 'exento'>[]): 33 | 34 =>
    lines.length > 0 && lines.every((line) => Boolean(line.exento)) ? 34 : 33;

/** Una línea es exenta si el documento es exento (34) o si se marcó así en una factura 33. */
const isExemptLine = (line: InvoiceFormLine, tipoDte?: number): boolean =>
    tipoDte === 34 || (tipoDte !== 39 && Boolean(line.exento));

export const IVA_RATE = 0.19;

/**
 * Deja el RUT en el formato que valida el backend (`^\d{1,8}-[\dkK]$`):
 * quita puntos y espacios, conserva el guión.
 */
export const cleanRut = (rut: string): string =>
    (rut ?? '').replace(/\./g, '').replace(/\s+/g, '').trim();

/** Mismo patrón que `@Pattern` del backend. */
export const isValidRutFormat = (rut: string): boolean => /^\d{1,8}-[\dkK]$/.test(cleanRut(rut));

/**
 * Redondea al peso chileno (CLP) y calcula IVA 19% sobre el neto afecto.
 * Igual que el backend (InvoiceDraft): neto y exento redondeados, IVA = 19 % del
 * neto redondeado, total = neto + IVA + exento.
 */
export const computeInvoiceTotals = (lines: InvoiceFormLine[], tipoDte?: number): InvoiceTotals => {
    let afecto = 0;
    let exento = 0;
    for (const line of lines) {
        const amount = Number(line.quantity) * Number(line.unitPrice);
        if (isExemptLine(line, tipoDte)) exento += amount;
        else afecto += amount;
    }
    const neto = Math.round(afecto);
    const exentoRedondeado = Math.round(exento);
    const iva = Math.round(neto * IVA_RATE);
    return { neto, exento: exentoRedondeado, iva, total: neto + iva + exentoRedondeado };
};

/**
 * Traduce el formulario al request EXACTO de creación.
 * No incluye `folio`: el backend lo asigna desde el CAF.
 */
export const toCreateInvoiceRequest = (form: InvoiceFormModel): CreateInvoiceRequest => {
    const totals = computeInvoiceTotals(form.lines, form.tipoDte);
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
            ...(isExemptLine(line, form.tipoDte) ? { exento: true } : {}),
        })),
        ...(form.draftId ? { draftId: form.draftId } : {}),
    };
};

/** Traduce el formulario al request EXACTO de actualización. */
export const toUpdateInvoiceRequest = (
    form: InvoiceFormModel,
    original: Invoice,
): UpdateInvoiceRequest => {
    const totals = computeInvoiceTotals(form.lines, form.tipoDte);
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

    /** D12: borradores creados al aceptar cotizaciones. */
    getDrafts: async (status?: InvoiceDraftStatus): Promise<InvoiceDraft[]> => {
        const { data } = await api.get<InvoiceDraft[]>('/invoices/drafts', {
            params: status ? { status } : undefined,
        });
        return data.map(normalizeDraft);
    },

    getDraft: async (id: string): Promise<InvoiceDraft> => {
        const { data } = await api.get<InvoiceDraft>(`/invoices/drafts/${id}`);
        return normalizeDraft(data);
    },

    discardDraft: async (id: string): Promise<InvoiceDraft> => {
        const { data } = await api.post<InvoiceDraft>(`/invoices/drafts/${id}/discard`);
        return normalizeDraft(data);
    },
};

export type InvoiceDraftStatus = 'PENDIENTE' | 'EMITIDO' | 'DESCARTADO';

/** Contrato de GET /api/v1/invoices/drafts (InvoiceDraftController.InvoiceDraftDto). */
export interface InvoiceDraft {
    id: string;
    quoteId: string;
    tipoDte: 33 | 34;
    receiverRut: string;
    receiverName?: string | null;
    /** Neto afecto. */
    netAmount: number;
    exemptAmount: number;
    taxAmount: number;
    totalAmount: number;
    status: InvoiceDraftStatus;
    invoiceId?: string | null;
    createdAt: string;
    emittedAt?: string | null;
    lines: {
        lineNumber: number;
        description: string;
        quantity: number;
        /** Precio unitario NETO heredado de la cotización. */
        unitPrice: number;
        amount: number;
        exempt: boolean;
    }[];
}

/** Los montos llegan como BigDecimal (número o texto): se dejan como number. */
const normalizeDraft = (draft: InvoiceDraft): InvoiceDraft => ({
    ...draft,
    netAmount: Number(draft.netAmount),
    exemptAmount: Number(draft.exemptAmount),
    taxAmount: Number(draft.taxAmount),
    totalAmount: Number(draft.totalAmount),
    lines: (draft.lines ?? []).map((line) => ({
        ...line,
        quantity: Number(line.quantity),
        unitPrice: Number(line.unitPrice),
        amount: Number(line.amount),
    })),
});
