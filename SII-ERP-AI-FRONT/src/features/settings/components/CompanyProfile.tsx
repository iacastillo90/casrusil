'use client';

import { useForm } from "react-hook-form";
import { useEffect, useState } from "react";
import { Building2, Save, AlertCircle } from "lucide-react";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";
import { Label } from "@/components/ui/label";
import { Input } from "@/components/ui/input";
import { Button } from "@/components/ui/button";
import { Alert, AlertDescription, AlertTitle } from "@/components/ui/alert";
import { Skeleton } from "@/components/ui/skeleton";
import { useSettingsStore } from "../stores/settings.store";
import { zodResolver } from "@hookform/resolvers/zod";
import { companyProfileSchema, type CompanyProfileFormValues } from "../types/settings.types";
import { toast } from "sonner";
import { LogoUpload } from "@/components/shared/LogoUpload";

export function CompanyProfile() {
    const { company, updateCompany, isLoading, error, fetchSettings } = useSettingsStore();
    const [logoFile, setLogoFile] = useState<File | null>(null);

    // Fallback default values
    const defaultCompany = {
        name: "",
        rut: "",
        address: "",
        email: "",
        phone: "",
        website: "",
        giro: "",
        acteco: "",
        comuna: "",
        isProfileComplete: false,
    };

    const { register, handleSubmit, reset, formState: { errors } } = useForm<CompanyProfileFormValues>({
        resolver: zodResolver(companyProfileSchema),
        defaultValues: company ?? defaultCompany,
    });

    // El perfil se carga SIEMPRE al entrar: el store se persiste en
    // localStorage y una copia vieja dejaba el aviso "Perfil Incompleto" y los
    // campos nuevos (giro, acteco, comuna) desactualizados.
    useEffect(() => {
        fetchSettings();
    }, [fetchSettings]);

    useEffect(() => {
        if (company) {
            reset({ ...defaultCompany, ...company });
        }
        // defaultCompany es constante en la práctica; no se incluye para no
        // reiniciar el formulario en cada render.
        // eslint-disable-next-line react-hooks/exhaustive-deps
    }, [company, reset]);

    const onSubmit = async (data: CompanyProfileFormValues) => {
        try {
            const formData = new FormData();
            Object.entries(data).forEach(([key, value]) => {
                if (key !== 'logoUrl' && value !== undefined) {
                    formData.append(key, String(value));
                }
            });

            await updateCompany(formData);
            if (logoFile) {
                toast.warning("El logo todavía no se puede guardar: el backend no soporta subida de archivos.");
            }
            toast.success("Perfil de empresa actualizado correctamente");
        } catch (error) {
            console.error(error);
            toast.error("Error al actualizar perfil");
        }
    };

    return (
        <div className="space-y-6">
            {!company?.isProfileComplete && (
                <Alert variant="destructive">
                    <AlertCircle className="h-4 w-4" />
                    <AlertTitle>Perfil Incompleto</AlertTitle>
                    <AlertDescription>
                        Por favor completa la información de tu empresa para desbloquear todas las funcionalidades.
                    </AlertDescription>
                </Alert>
            )}

            {error ? (
                <Alert variant="destructive">
                    <AlertCircle className="h-4 w-4" />
                    <AlertTitle>No se pudo cargar el perfil de empresa</AlertTitle>
                    <AlertDescription>{error}</AlertDescription>
                </Alert>
            ) : null}

            <Card>
                <CardHeader>
                    <CardTitle className="flex items-center gap-2">
                        <Building2 className="h-5 w-5" />
                        Perfil de Empresa
                    </CardTitle>
                    <CardDescription>
                        Información legal y de contacto de la empresa. Estos datos aparecerán en tus facturas y correos.
                    </CardDescription>
                </CardHeader>
                <CardContent>
                    {isLoading && !company.name ? (
                        <div className="space-y-4" role="status" aria-label="Cargando perfil">
                            <Skeleton className="h-10 w-full" />
                            <Skeleton className="h-10 w-full" />
                            <Skeleton className="h-10 w-2/3" />
                        </div>
                    ) : (
                    <form onSubmit={handleSubmit(onSubmit)} className="space-y-6">
                        <div className="grid md:grid-cols-[200px_1fr] gap-8">
                            {/* Logo Column */}
                            <div>
                                <LogoUpload
                                    currentLogo={company?.logoUrl}
                                    onLogoChange={setLogoFile}
                                />
                                <p className="mt-2 text-xs text-muted-foreground">
                                    La subida de logo todavía no está disponible.
                                </p>
                            </div>

                            {/* Inputs Column */}
                            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                                <div className="space-y-2">
                                    <Label htmlFor="name">Razón Social <span className="text-destructive">*</span></Label>
                                    <Input id="name" {...register("name")} placeholder="Ej. Mi Empresa SpA" />
                                    {errors.name && <p className="text-xs text-destructive">{errors.name.message}</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="rut">RUT</Label>
                                    <Input id="rut" {...register("rut")} readOnly aria-readonly="true" className="bg-muted" />
                                    <p className="text-xs text-muted-foreground">
                                        El RUT no se puede modificar desde acá.
                                    </p>
                                </div>
                                <div className="space-y-2 md:col-span-2">
                                    <Label htmlFor="address">Dirección Comercial <span className="text-destructive">*</span></Label>
                                    <Input id="address" {...register("address")} placeholder="Calle, Número, Comuna, Ciudad" />
                                    {errors.address && <p className="text-xs text-destructive">{errors.address.message}</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="email">Email Contacto <span className="text-destructive">*</span></Label>
                                    <Input id="email" type="email" {...register("email")} placeholder="contacto@empresa.cl" />
                                    {errors.email && <p className="text-xs text-destructive">{errors.email.message}</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="phone">Teléfono <span className="text-destructive">*</span></Label>
                                    <Input id="phone" {...register("phone")} placeholder="+56 9 1234 5678" />
                                    {errors.phone && <p className="text-xs text-destructive">{errors.phone.message}</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="website">Sitio Web</Label>
                                    <Input id="website" {...register("website")} placeholder="https://" />
                                    {errors.website && <p className="text-xs text-destructive">{errors.website.message}</p>}
                                </div>
                                <div className="space-y-2 md:col-span-2">
                                    <Label htmlFor="giro">Giro <span className="text-destructive">*</span></Label>
                                    <Input id="giro" {...register("giro")} placeholder="Servicios de informática" />
                                    {errors.giro && <p className="text-xs text-destructive">{errors.giro.message}</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="acteco">Código de actividad (acteco) <span className="text-destructive">*</span></Label>
                                    <Input id="acteco" inputMode="numeric" {...register("acteco")} placeholder="620100" />
                                    {errors.acteco
                                        ? <p className="text-xs text-destructive">{errors.acteco.message}</p>
                                        : <p className="text-xs text-muted-foreground">Código de actividad económica del SII (6 dígitos).</p>}
                                </div>
                                <div className="space-y-2">
                                    <Label htmlFor="comuna">Comuna <span className="text-destructive">*</span></Label>
                                    <Input id="comuna" {...register("comuna")} placeholder="Providencia" />
                                    {errors.comuna && <p className="text-xs text-destructive">{errors.comuna.message}</p>}
                                </div>
                            </div>
                        </div>

                        <div className="flex justify-end pt-4 border-t">
                            <Button type="submit" loading={isLoading}>
                                {!isLoading && <Save aria-hidden="true" className="mr-2 h-4 w-4" />}
                                Guardar cambios
                            </Button>
                        </div>
                    </form>
                    )}
                </CardContent>
            </Card>
        </div>
    );
}
