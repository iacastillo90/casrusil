import { useEffect, useState } from 'react';
import { toast } from 'sonner';

export const usePushNotifications = () => {
    const [isConnected, setIsConnected] = useState(false);

    useEffect(() => {
        let eventSource: EventSource | null = null;

        const connect = () => {
            try {
                // Mismo origen: Next reenvía /api/v1 al backend y el navegador manda la
                // cookie de sesión. El backend toma el usuario del JWT, no de la URL.
                eventSource = new EventSource('/api/v1/notifications/subscribe');

                eventSource.onopen = () => {
                    setIsConnected(true);
                };

                // El backend emite eventos con nombre "notification"; onmessage solo
                // recibe los eventos sin nombre, por eso antes no llegaba ninguno.
                eventSource.addEventListener('notification', (event) => {
                    const raw = (event as MessageEvent<string>).data;
                    try {
                        const data = JSON.parse(raw);
                        toast(data.title || 'Notificación', {
                            description: data.message || data.content,
                        });
                    } catch {
                        toast('Notificación', { description: raw });
                    }
                });

                eventSource.onerror = () => {
                    setIsConnected(false);
                    eventSource?.close();
                };
            } catch (err) {
                console.error("Failed to connect to SSE", err);
            }
        };

        connect();

        return () => {
            if (eventSource) {
                eventSource.close();
            }
            setIsConnected(false);
        };
    }, []);

    return { isConnected };
};
