import type { BackendUserRole } from '@/features/settings/roles';
/**
 * Authentication Request Types
 * Strict type definitions for auth-related API requests
 */

export interface UpdateCompanyRequest {
    name?: string;
    rut?: string;
    address?: string;
    phone?: string;
    email?: string;
    logo?: string;
    taxRegime?: string;
    businessActivity?: string;
}

export interface CreateUserRequest {
    email: string;
    password: string;
    name: string;
    role: BackendUserRole;
    companyId: string;
}

export interface UpdateUserRequest {
    name?: string;
    email?: string;
    role?: BackendUserRole;
    isActive?: boolean;
}
