import { api } from '@/lib/api';

export type B2bOrderStatus = 'PENDING' | 'PAID' | 'CANCELLED';

/** Producto del catálogo con su precio neto de venta (el IVA se agrega en el pedido). */
export interface CatalogItem {
    productId: number;
    sku: string;
    name: string;
    netPrice: number;
    stock: number;
}

export interface B2bOrderItem {
    productId: number;
    sku: string;
    productName: string;
    quantity: number;
    unitPrice: number;
    subtotal: number;
}

export interface B2bOrder {
    id: string;
    status: B2bOrderStatus;
    netAmount: number;
    taxAmount: number;
    totalAmount: number;
    items: B2bOrderItem[];
    paymentReference: string | null;
    createdAt: string;
}

/** El precio no viaja desde el cliente: el backend lo toma del catálogo. */
export interface CreateOrderItemPayload {
    productId: number;
    quantity: number;
}

export interface CreateOrderPayload {
    items: CreateOrderItemPayload[];
}

export const b2bService = {
    getCatalog: async (): Promise<CatalogItem[]> => {
        const { data } = await api.get<CatalogItem[]>('/b2b/catalog');
        return data ?? [];
    },
    getCustomerOrders: async (): Promise<B2bOrder[]> => {
        const { data } = await api.get<B2bOrder[]>('/b2b/orders/my-orders');
        return data ?? [];
    },
    createOrder: async (payload: CreateOrderPayload): Promise<B2bOrder> => {
        const { data } = await api.post<B2bOrder>('/b2b/orders', payload);
        return data;
    },
    payOrder: async (id: string): Promise<B2bOrder> => {
        const { data } = await api.post<B2bOrder>(`/b2b/orders/${id}/pay`);
        return data;
    },
    cancelOrder: async (id: string): Promise<B2bOrder> => {
        const { data } = await api.post<B2bOrder>(`/b2b/orders/${id}/cancel`);
        return data;
    },
};

/** IVA 19% sobre el neto, redondeado al peso, igual que el backend. */
export function orderTotals(net: number) {
    const tax = Math.round(net * 0.19);
    return { net, tax, total: net + tax };
}
