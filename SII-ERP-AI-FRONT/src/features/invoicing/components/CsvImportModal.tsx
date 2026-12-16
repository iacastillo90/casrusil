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
import { invoiceService } from "@/features/invoicing/services/invoice.service";
import { summarizeImport } from "@/lib/importResult";

export type BookType = "SALE" | "PURCHASE";

interface CsvImportModalProps {
    defaultBookType?: BookType;
}

export function CsvImportModal({ defaultBookType = "SALE" }: CsvImportModalProps) {
    const [open, setOpen] = useState(false);
    const [file, setFile] = useState<File | null>(null);
    const [bookType, setBookType] = useState<BookType>(defaultBookType);
    const [importing, setImporting] = useState(false);
    const queryClient = useQueryClient();

    const handleImport = async () => {
        if (!file) return;
        setImporting(true);
        try {
            const result = await invoiceService.importSiiCsv(file, bookType);
            const summary = summarizeImport(result, {
                one: "documento importado",
                many: "documentos importados",
                noneNew: "No había documentos nuevos para importar",
            });
            toast[summary.tone](summary.title, { description: summary.description });
            if (result.successCount > 0) {
                await queryClient.invalidateQueries({ queryKey: ["invoices"] });
                setFile(null);
                setOpen(false);
            }
        } catch (error) {
            toast.error("No se pudo importar el CSV", {
                description: error instanceof Error ? error.message : undefined,
            });
        } finally {
            setImporting(false);
        }
    };

    return (
        <Dialog open={open} onOpenChange={setOpen}>
            <DialogTrigger asChild>
                <Button variant="outline" className="gap-2">
                    <FileSpreadsheet className="h-4 w-4" />
                    Importar CSV
                </Button>
            </DialogTrigger>
            <DialogContent>
                <DialogHeader>
                    <DialogTitle className="flex items-center gap-2">
                        <FileSpreadsheet className="h-5 w-5" />
                        Importar documentos desde CSV
                    </DialogTitle>
                    <DialogDescription>
                        Sube el registro de {bookType === "SALE" ? "ventas" : "compras"} que descargas del SII
                        (CSV separado por punto y coma). Los documentos que ya existen no se duplican.
                    </DialogDescription>
                </DialogHeader>
                <div className="grid gap-4 py-2">
                    <div className="grid gap-2">
                        <Label>Tipo de libro</Label>
                        <div className="flex gap-2">
                            <Button
                                type="button"
                                variant={bookType === "SALE" ? "default" : "outline"}
                                size="sm"
                                onClick={() => setBookType("SALE")}
                            >
                                Ventas
                            </Button>
                            <Button
                                type="button"
                                variant={bookType === "PURCHASE" ? "default" : "outline"}
                                size="sm"
                                onClick={() => setBookType("PURCHASE")}
                            >
                                Compras
                            </Button>
                        </div>
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="csv-file">Archivo CSV</Label>
                        <Input
                            id="csv-file"
                            type="file"
                            accept=".csv"
                            onChange={(e) => setFile(e.target.files?.[0] ?? null)}
                        />
                        {file && <p className="text-sm text-muted-foreground truncate">{file.name}</p>}
                    </div>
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
