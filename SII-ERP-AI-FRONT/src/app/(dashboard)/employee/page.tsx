"use client";

import React, { useState } from 'react';
import { useMyPayslips } from '@/features/employee/hooks/useEmployee';
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/card';
import { Button } from '@/components/ui/button';
import { Download, FileText, Loader2 } from 'lucide-react';
import { toast } from 'sonner';
import { employeeService, payslipTitle, type Payslip } from '@/features/employee/services/employee.service';
import { formatCLP } from '@/lib/formatters';

export default function EmployeePortalPage() {
    const { data: payslips, isLoading, error } = useMyPayslips();
    const [downloading, setDownloading] = useState<number | null>(null);

    const download = async (payslip: Payslip) => {
        setDownloading(payslip.id);
        try {
            await employeeService.downloadMyPayslipPdf(payslip);
        } catch (e) {
            toast.error(e instanceof Error ? e.message : 'No se pudo descargar la liquidación');
        } finally {
            setDownloading(null);
        }
    };

    if (isLoading) {
        return <div className="p-8 text-center text-gray-500">Cargando tus liquidaciones...</div>;
    }

    return (
        <div className="space-y-6">
            <div>
                <h2 className="text-2xl font-bold tracking-tight">Mi Portal</h2>
                <p className="text-muted-foreground">Revisa y descarga tus liquidaciones de sueldo.</p>
            </div>

            <Card>
                <CardHeader>
                    <CardTitle className="text-lg flex items-center">
                        <FileText className="mr-2 h-5 w-5 text-blue-600" />
                        Mis liquidaciones de sueldo
                    </CardTitle>
                </CardHeader>
                <CardContent>
                    {error ? (
                        <div className="text-center py-8 text-muted-foreground space-y-1">
                            <p>{error instanceof Error ? error.message : 'No se pudieron cargar tus liquidaciones.'}</p>
                            <p className="text-sm">
                                Si eres trabajador de la empresa, pide a Recursos Humanos que vincule tu usuario a tu ficha.
                            </p>
                        </div>
                    ) : !payslips || payslips.length === 0 ? (
                        <div className="text-center py-8 text-muted-foreground">
                            Aún no hay liquidaciones de meses cerrados.
                        </div>
                    ) : (
                        <div className="space-y-4">
                            {payslips.map((payslip) => (
                                <div key={payslip.id} className="flex justify-between items-center p-4 border rounded-lg hover:bg-gray-50">
                                    <div>
                                        <div className="font-semibold">{payslipTitle(payslip)}</div>
                                        <div className="text-sm text-gray-500">
                                            Sueldo líquido: <span className="font-medium text-gray-900">{formatCLP(payslip.netSalary)}</span>
                                        </div>
                                    </div>
                                    <Button
                                        variant="ghost"
                                        size="icon"
                                        aria-label={`Descargar liquidación de ${payslipTitle(payslip)}`}
                                        disabled={downloading === payslip.id}
                                        onClick={() => download(payslip)}
                                    >
                                        {downloading === payslip.id
                                            ? <Loader2 className="h-5 w-5 animate-spin" />
                                            : <Download className="h-5 w-5 text-blue-600" />}
                                    </Button>
                                </div>
                            ))}
                        </div>
                    )}
                </CardContent>
            </Card>
        </div>
    );
}
