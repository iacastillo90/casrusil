import api from "@/lib/axios";

export interface InvitationView {
    email: string;
    companyName: string;
    role: string;
    expiresAt: string;
}

/** Invitaciones públicas: validar el enlace y crear la cuenta del invitado. */
export const invitationService = {
    get: async (token: string): Promise<InvitationView> => {
        const { data } = await api.get<InvitationView>(`/auth/invitations/${encodeURIComponent(token)}`);
        return data;
    },
    accept: async (token: string, fullName: string, password: string): Promise<{ email: string; role: string }> => {
        const { data } = await api.post<{ email: string; role: string }>('/auth/invitations/accept', {
            token,
            fullName,
            password,
        });
        return data;
    },
};
