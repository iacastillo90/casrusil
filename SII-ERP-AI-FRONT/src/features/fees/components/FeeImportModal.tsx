"use client";

import { useState } from "react";
import {
    Dialog,
    DialogContent,
    DialogDescription,
    DialogFooter,
    DialogHeader,
    DialogTitle,
    DialogTrigger,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Upload, FileSpreadsheet, Loader2 } from "lucide-react";
import { toast } from "sonner";
import { useQueryClient } from "@tanstack/react-query";
import { feeService } from "@/features/fees/services/fee.service";
import { summarizeImport } from "@/lib/importResult";

export function FeeImportModal() {
    const [open, setOpen] = useState(false);
    const [file, setFile] = useState<File | null>(null);
    const [importing, setImporting] = useState(false);
    const queryClient = useQueryClient();

    const handleImport = async () => {
        if (!file) return;
        setImporting(true);
        try {
            const result = await feeService.importFees(file);
            const summary = summarizeImport(result, {
                one: "boleta importada",
                many: "boletas importadas",
                noneNew: "No había boletas nuevas para importar",
            });
            toast[summary.tone](summary.title, { description: summary.description });
            if (result.successCount > 0) {
                await queryClient.invalidateQueries({ queryKey: ["fees"] });
                setFile(null);
                setOpen(false);
            }
        } catch (error) {
            toast.error("No se pudo importar el archivo de honorarios", {
                description: error instanceof Error ? error.message : undefined,
            });
        } finally {
            setImporting(false);
        }
    };

    return (
        <Dialog open={open} onOpenChange={setOpen}>
            <DialogTrigger asChild>
                <Button className="gap-2">
                    <Upload className="h-4 w-4" />
                    Importar Boletas
                </Button>
            </DialogTrigger>
            <DialogContent>
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <FileSpreadsheet className="h-5 w-5" />
                        Importar Boletas de Honorarios
                    </DialogTitle>
                    <DialogDescription>
                        Sube el registro de boletas de honorarios recibidas que descargas del SII (CSV separado por punto y coma). Las boletas que ya existen no se duplican.
                    </DialogDescription>
                </DialogHeader>
                <div className="grid gap-2 py-2">
                    <Label htmlFor="fee-file">Archivo</Label>
                    <Input
                        id="fee-file"
                        type="file"
                        accept=".csv,text/csv"
                        onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                    />
                    {file && <p className="text-sm text-muted-foreground truncate">{file.name}</p>}
                </div>
                <DialogFooter>
                    <Button variant="outline" onClick={() => setOpen(false)} disabled={importing}>
                        Cancelar
                    </Button>
                    <Button onClick={handleImport} disabled={!file || importing}>
                        {importing ? <Loader2 className="mr-2 h-4 w-4 animate-spin" /> : <Upload className="mr-2 h-4 w-4" />}
                        Importar
                    </Button>
                </DialogFooter>
            </DialogContent>
        </Dialog>
    );
}
