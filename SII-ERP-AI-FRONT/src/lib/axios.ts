import axios, { AxiosError } from 'axios';
import { useAuthStore } from '@/features/auth/stores/auth.store';

// URL relativa: las peticiones salen al mismo origen del frontend y next.config.mjs
// las reenvía al backend (BACKEND_INTERNAL_URL). Así la cookie httpOnly del login
// viaja siempre en el mismo origen y no depende de CORS.
const BASE_URL = process.env.NEXT_PUBLIC_API_URL || '/api/v1';

// Create axios instance
const api = axios.create({
    baseURL: BASE_URL,
    withCredentials: true, // Importante para que coincida con el backend allowCredentials(true)
    timeout: 30000,
});

// Alias for backward compatibility if needed, but 'api' is the main export now.
export const apiClient = api;

// La empresa activa la resuelve el backend desde el JWT (cookie httpOnly enviada
// automáticamente gracias a withCredentials + proxy same-origin). No se envía
// ningún header de empresa: el backend lo ignoraría y no debe depender del cliente.

/**
 * Error de una petición HTTP.
 *
 * <p>
 * Conserva el código HTTP (`status`) y el cuerpo de la respuesta. Expone también
 * `response.status` / `response.data` con la forma de axios, para que las
 * pantallas que distinguen 404, 409 o 422 puedan hacerlo (antes el interceptor
 * devolvía un `Error` plano y esas ramas eran inalcanzables, issue #42).
 * </p>
 */
export class HttpError extends Error {
    readonly status?: number;
    readonly data?: unknown;
    readonly response?: { status: number; data: unknown };

    constructor(message: string, status?: number, data?: unknown) {
        super(message);
        this.name = 'HttpError';
        this.status = status;
        this.data = data;
        this.response = status === undefined ? undefined : { status, data };
    }
}

/** Código HTTP de un error de la API, si lo tiene. */
export function httpStatusOf(error: unknown): number | undefined {
    if (error instanceof HttpError) return error.status;
    return (error as { response?: { status?: number } } | null)?.response?.status;
}

/**
 * Endpoints donde un 401 NO significa "sesión vencida": credenciales
 * incorrectas en el login, o el propio cierre de sesión.
 */
const AUTH_ENDPOINTS_SIN_SESION = ['/auth/login', '/auth/register', '/auth/logout'];

function esEndpointSinSesion(url: string | undefined): boolean {
    if (!url) return false;
    const path = url.split('?')[0];
    return AUTH_ENDPOINTS_SIN_SESION.some((endpoint) => path.endsWith(endpoint));
}

let expirando = false;

/**
 * Cierra la sesión por vencimiento: marca `sessionExpired` (lo lee el login
 * para mostrar "Tu sesión expiró"), pide al backend que borre la cookie
 * httpOnly (si no, el middleware rebotaría /login hacia /dashboard) y redirige.
 *
 * <p>
 * Se ejecuta una sola vez aunque varias peticiones respondan 401 a la vez.
 * Solo se llama ante un 401: un 403 significa "sin permiso", nunca sesión
 * vencida (issue #41).
 * </p>
 */
export async function expireSessionAndRedirect(): Promise<void> {
    if (typeof window === 'undefined' || expirando) return;
    if (window.location.pathname.startsWith('/login')) return;
    expirando = true;

    // Se marca ANTES de cualquier await: persist escribe en localStorage de
    // forma síncrona, así el aviso sobrevive a la navegación.
    useAuthStore.getState().expireSession();

    try {
        await fetch(`${BASE_URL}/auth/logout`, { method: 'POST', credentials: 'include' });
    } catch {
        // Sin red igual se redirige; el login vuelve a pedir credenciales.
    }
    window.location.href = '/login?expired=1';
}

// Response interceptor: 401 → sesión vencida; el resto se propaga con su status.
api.interceptors.response.use(
    (response) => response,
    async (error: AxiosError) => {
        const status = error.response?.status;

        if (status === 401 && !esEndpointSinSesion(error.config?.url)) {
            void expireSessionAndRedirect();
        }

        const payload = error.response?.data as { message?: string } | undefined;
        const message = payload?.message || error.message || 'Ocurrió un error inesperado';

        return Promise.reject(new HttpError(message, status, error.response?.data));
    }
);

export default api;

// Helper types
export interface ApiResponse<T = unknown> {
    data: T;
    message?: string;
    success: boolean;
}

export interface ApiError {
    message: string;
    code?: string;
    details?: Record<string, unknown>;
}
