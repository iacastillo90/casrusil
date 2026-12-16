export type UserRole =
    | 'ADMIN'
    | 'ACCOUNTANT'
    | 'TREASURER'
    | 'HR'
    | 'SALES'
    | 'OPERATIONS'
    | 'AUDITOR'
    | 'USER';

export interface User {
    id: string;
    email: string;
    name: string;
    role: UserRole;
}

export type CompanyVerificationStatus = 'PENDING' | 'VERIFIED' | 'REJECTED';

export interface Company {
    id: string;
    rut: string;
    razonSocial: string;
    verificationStatus?: CompanyVerificationStatus;
    verificationNote?: string | null;
    activityStartDate?: string | null;
}

export interface LoginCredentials {
    email: string;
    password: string;
}

export interface RegisterData {
    rut: string;
    razonSocial: string;
    adminEmail: string;
    adminPassword: string;
    /** Declaración de que quien registra está facultado para actuar por la empresa. */
    declaresAuthority: boolean;
}

export interface AuthResponse {
    token: string;
    userId: string;
    userName: string;
    companyId: string;
    companyName: string;
    role: UserRole;
}
