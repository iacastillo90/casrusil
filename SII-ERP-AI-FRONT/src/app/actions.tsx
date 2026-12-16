'use server';

import { createAI, getMutableAIState } from 'ai/rsc';
import { z } from 'zod';
import { v4 as uuidv4 } from 'uuid';
import { ReactNode } from 'react';
import { SkeletonLoader } from '../components/shared/SkeletonLoader';

export interface ServerMessage {
    role: 'user' | 'assistant' | 'system';
    content: string;
}

export interface ClientMessage {
    id: string;
    role: 'user' | 'assistant';
    display: ReactNode;
}

export async function submitUserMessage(content: string): Promise<ClientMessage> {
    'use server';

    const aiState = getMutableAIState<typeof AI>();

    aiState.update([
        ...aiState.get(),
        {
            role: 'user',
            content,
        },
    ]);

    // Use next/headers to extract the auth cookie/token
    const { cookies } = await import('next/headers');
    const cookieStore = await cookies();
    // El backend autentica con el JWT de la cookie httpOnly `access_token`.
    const accessToken = cookieStore.get('access_token')?.value || '';
    const authHeaders: Record<string, string> = { 'Content-Type': 'application/json' };
    if (accessToken) {
        authHeaders['Authorization'] = `Bearer ${accessToken}`;
    }

    let backendResponse = "Error de comunicación con el asistente (Backend)";
    
    try {
        // Esta acción corre en el servidor: una URL relativa como /api/v1 no sirve aquí.
        const baseUrl = `${process.env.BACKEND_INTERNAL_URL || 'http://localhost:8080'}/api/v1`;
        
        // Asumiendo que primero creamos una conversación o usamos una genérica
        // Por simplicidad, enviaremos directo asumiendo un conversationId 'default' o iniciaremos una.
        const convResponse = await fetch(`${baseUrl}/ai/conversations`, {
            method: 'POST',
            headers: authHeaders
        });
        
        if (convResponse.ok) {
            const conversation = await convResponse.json();
            
            const msgResponse = await fetch(`${baseUrl}/ai/conversations/${conversation.id}/messages`, {
                method: 'POST',
                headers: authHeaders,
                body: JSON.stringify({ content })
            });
            
            if (msgResponse.ok) {
                const msgData = await msgResponse.json();
                backendResponse = msgData.content || msgData.text || backendResponse;
            } else {
                console.error("Error from AI messages endpoint:", msgResponse.status);
            }
        } else {
            console.error("Error creating AI conversation:", convResponse.status);
        }
    } catch (err) {
        console.error("Failed to connect to AI Backend:", err);
    }

    aiState.done([
        ...aiState.get(),
        {
            role: 'assistant',
            content: backendResponse,
        },
    ]);

    return {
        id: uuidv4(),
        role: 'assistant',
        display: <div>{backendResponse}</div>,
    };
}

export const AI = createAI<ServerMessage[], ClientMessage[]>({
    actions: {
        submitUserMessage,
    },
    initialUIState: [],
    initialAIState: [],
});
