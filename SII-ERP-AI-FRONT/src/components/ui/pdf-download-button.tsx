"use client";

import { useState, type ReactElement, type ReactNode } from "react";
import type { DocumentProps } from "@react-pdf/renderer";
import { toast } from "sonner";
import { Button, type ButtonProps } from "@/components/ui/button";

interface PDFDownloadButtonProps {
    /** Construye el documento al momento del clic (no antes). */
    getDocument: () => ReactElement<DocumentProps>;
    fileName: string;
    className?: string;
    variant?: ButtonProps["variant"];
    disabled?: boolean;
    icon?: ReactNode;
    children: ReactNode;
}

/**
 * Genera el PDF solo cuando el usuario hace clic y lo descarga.
 *
 * <p>
 * Antes se usaba `PDFDownloadLink`, que vuelve a renderizar el PDF cada vez
 * que cambia el documento: al cambiar de libro en /reports la página se caía
 * con "Eo is not a function" (F16). Aquí react-pdf se carga bajo demanda y el
 * error, si lo hay, se informa con un aviso en vez de romper la página.
 * </p>
 */
export default function PDFDownloadButton({
    getDocument,
    fileName,
    className,
    variant,
    disabled,
    icon,
    children,
}: PDFDownloadButtonProps) {
    const [generating, setGenerating] = useState(false);

    const download = async () => {
        setGenerating(true);
        try {
            const [{ pdf }, { registerPdfFonts }] = await Promise.all([
                import("@react-pdf/renderer"),
                import("@/lib/pdf-fonts"),
            ]);
            registerPdfFonts();
            const blob = await pdf(getDocument()).toBlob();
            const url = URL.createObjectURL(blob);
            const link = document.createElement("a");
            link.href = url;
            link.download = fileName;
            document.body.appendChild(link);
            link.click();
            link.remove();
            setTimeout(() => URL.revokeObjectURL(url), 1_000);
        } catch (error) {
            console.error("[pdf] no se pudo generar", error);
            toast.error("No se pudo generar el PDF", {
                description: error instanceof Error ? error.message : undefined,
            });
        } finally {
            setGenerating(false);
        }
    };

    return (
        <Button
            type="button"
            variant={variant}
            className={className}
            onClick={download}
            loading={generating}
            disabled={disabled || generating}
        >
            {!generating && icon}
            {generating ? "Generando PDF…" : children}
        </Button>
    );
}
