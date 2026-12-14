import { z } from "zod";
import { validateRut } from "@/lib/formatters";

export interface CompanyProfile {
    name: string;
    rut: string;
    address: string;
    email: string;
    phone: string;
    website: string;
    logoUrl?: string;
    /** Giro comercial (lo exige el SII en los DTE). */
    giro: string;
    /** Código de actividad económica del SII. */
    acteco: string;
    comuna: string;
    isProfileComplete: boolean;
}

export interface UserInvitation {
    email: string;
    role: 'ADMIN' | 'ACCOUNTANT' | 'VIEWER';
    name?: string; // Optional for invitation, required for User
}

export type UserRole =
    | 'ADMIN'
    | 'ACCOUNTANT'
    | 'TREASURER'
    | 'HR'
    | 'SALES'
    | 'OPERATIONS'
    | 'AUDITOR'
    | 'USER'
    | 'VIEWER';

export interface User {
    id: string;
    name: string;
    email: string;
    role: UserRole;
    status: 'ACTIVE' | 'INVITED' | 'PENDING';
    isCurrentUser?: boolean; // For "You" marker
}

export interface NotificationPreferences {
    email: boolean;
    push: boolean;
    marketing: boolean;
}

// Zod Schemas
export const companyProfileSchema = z.object({
    name: z.string().min(2, "La razón social es requerida"),
    rut: z.string().refine(validateRut, "RUT inválido (ej: 76.123.456-K)"),
    address: z.string().min(5, "La dirección es requerida"),
    email: z.string().email("Email inválido"),
    phone: z.string().min(8, "Teléfono inválido"),
    website: z.string().url("URL inválida").optional().or(z.literal("")),
    giro: z.string().min(3, "El giro es requerido por el SII"),
    acteco: z.string().regex(/^\d{6}$/, "El código de actividad (acteco) tiene 6 dígitos"),
    comuna: z.string().min(2, "La comuna es requerida"),
});

/** Campos que valida y envía el formulario de perfil (el schema descarta el resto). */
export type CompanyProfileFormValues = z.infer<typeof companyProfileSchema>;

export const inviteUserSchema = z.object({
    email: z.string().email("Email inválido"),
    role: z.enum(['ADMIN', 'ACCOUNTANT', 'VIEWER']),
    name: z.string().min(2, "Nombre requerido").optional(),
});
