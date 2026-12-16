import { useSyncExternalStore } from 'react';

const subscribe = () => () => {};

/**
 * true solo en el navegador, después de hidratar. Reemplaza el patrón
 * `useEffect(() => setMounted(true), [])`, que React 19 marca como render en cascada.
 */
export function useIsClient(): boolean {
    return useSyncExternalStore(subscribe, () => true, () => false);
}
