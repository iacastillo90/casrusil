import { Button } from "@/components/ui/button";
import { authService } from "@/features/auth/services/auth.service";
import { useAuthStore } from "@/features/auth/stores/auth.store";
import { useChatStore } from "@/features/ai-assistant/stores/chat.store";
import { siiService } from "@/features/sii/services/sii.service";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { LogOut, Menu, Bot, RefreshCw } from "lucide-react";
import { Sheet, SheetContent, SheetTrigger } from "@/components/ui/sheet";
import { Sidebar } from "./Sidebar";
import { useEffect, useState } from "react";
import { useUiStore } from "@/stores/ui.store";
import { cn } from "@/lib/utils";
import { EconomicIndicatorsWidget } from "./EconomicIndicatorsWidget";
import { ACTION_ROLES, hasRole, pageTitleFor } from "@/config/routes";
import { usePathname } from "next/navigation";

import { NotificationsMenu } from "./NotificationsMenu";

export function Header() {
    const { user, logout } = useAuthStore();
    const { toggleOpen } = useChatStore();
    const { isSidebarCollapsed } = useUiStore();
    const queryClient = useQueryClient();
    const [mounted, setMounted] = useState(false);

    const canSyncSii = hasRole(user?.role, ACTION_ROLES.SII);
    const pathname = usePathname();
    const pageTitle = pageTitleFor(pathname ?? '') ?? 'SII-ERP AI';

    // F34: la pestaña del navegador también dice en qué página se está. El
    // título de los metadatos del layout raíz se vuelve a aplicar al hidratar,
    // por eso se observa el <head> y se repone el de la página.
    useEffect(() => {
        const desired = `${pageTitle} · SII-ERP AI`;
        const apply = () => {
            if (document.title !== desired) document.title = desired;
        };
        apply();
        const observer = new MutationObserver(apply);
        observer.observe(document.head, { childList: true, subtree: true, characterData: true });
        return () => observer.disconnect();
    }, [pageTitle]);

    const syncSii = useMutation({
        mutationFn: siiService.syncSii,
        // siiService.syncSii lanza error si el backend responde success:false.
        onSuccess: async (result) => {
            toast.success("Sincronización con el SII completada", {
                description: result.message,
            });
            await queryClient.invalidateQueries({ queryKey: ["sii-sync-status"] });
        },
        onError: (error) =>
            toast.error("No se pudo sincronizar con el SII", {
                description: error instanceof Error ? error.message : undefined,
            }),
    });

    useEffect(() => {
        setMounted(true);
    }, []);

    const handleLogout = () => {
        logout();
        authService.logout();
    };

    return (
        <header className={cn(
            "flex h-14 items-center gap-4 border-b bg-muted/40 px-4 lg:h-[60px] lg:px-6 fixed top-0 right-0 left-0 z-10 bg-background/95 backdrop-blur supports-[backdrop-filter]:bg-background/60 transition-all duration-300",
            isSidebarCollapsed ? "md:left-16" : "md:left-64"
        )}>
            <Sheet>
                <SheetTrigger asChild>
                    <Button variant="outline" size="icon" className="shrink-0 md:hidden">
                        <Menu className="h-5 w-5" />
                        <span className="sr-only">Toggle navigation menu</span>
                    </Button>
                </SheetTrigger>
                <SheetContent side="left" className="p-0 w-64">
                    <Sidebar className="block w-full h-full border-r-0 relative" />
                </SheetContent>
            </Sheet>
            <div className="w-full flex-1 flex items-center gap-4">
                {/* F34: título de la página actual (el h1 es el de cada página). */}
                <p className="font-semibold text-lg" data-testid="titulo-pagina">
                    {pageTitle}
                </p>
                {/* F19: el rol que no puede sincronizar no ve el botón. */}
                {mounted && canSyncSii ? (
                    <Button
                        variant="outline"
                        size="sm"
                        className="hidden md:flex gap-2"
                        onClick={() => syncSii.mutate()}
                        loading={syncSii.isPending}
                    >
                        {!syncSii.isPending && <RefreshCw className="h-4 w-4" />}
                        Sincronizar
                    </Button>
                ) : null}
            </div>

            <div className="flex items-center gap-4">
                <div className="hidden lg:block">
                    <EconomicIndicatorsWidget />
                </div>

                <NotificationsMenu />

                <Button variant="ghost" size="icon" onClick={() => toggleOpen()}>
                    <Bot className="h-5 w-5" />
                </Button>
                <span className="text-sm text-muted-foreground">
                    {mounted ? (user?.name || "Usuario") : "Usuario"}
                </span>
                <Button variant="ghost" size="icon" onClick={handleLogout}>
                    <LogOut className="h-4 w-4" />
                </Button>
            </div>
        </header>
    );
}
