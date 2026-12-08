"use client";

import { useEffect } from "react";

import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import * as z from "zod";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { useRouter } from "next/navigation";
import { useState } from "react";
import { toast } from "sonner";
import Link from "next/link";
import { validateRut, formatRut } from "@/lib/formatters";
import { authService } from "../services/auth.service";

const registerSchema = z.object({
    rut: z.string().refine(validateRut, "RUT inválido"),
    razonSocial: z.string().min(1, "Razón Social requerida"),
    email: z.string().email("Email inválido"),
    password: z.string().min(6, "Contraseña debe tener al menos 6 caracteres"),
    confirmPassword: z.string()
}).refine((data) => data.password === data.confirmPassword, {
    message: "Las contraseñas no coinciden",
    path: ["confirmPassword"],
});

type RegisterFormData = z.infer<typeof registerSchema>;

export function RegisterForm() {
    const router = useRouter();
    const [isLoading, setIsLoading] = useState(false);
    // Evita el submit nativo antes de hidratar (no debe haber datos en la URL).
    const [hydrated, setHydrated] = useState(false);

    useEffect(() => setHydrated(true), []);

    const { register, handleSubmit, setValue, formState: { errors } } = useForm<RegisterFormData>({
        resolver: zodResolver(registerSchema),
    });

    const onSubmit = async (data: RegisterFormData) => {
        setIsLoading(true);
        try {
            // El backend deja la sesión iniciada (cookie httpOnly) y devuelve
            // la identidad: se sigue directo al onboarding de la empresa en vez
            // de volver al login sin aviso (F22).
            const result = await authService.register({
                rut: data.rut,
                razonSocial: data.razonSocial,
                adminEmail: data.email,
                adminPassword: data.password
            });

            if (result?.userId) {
                toast.success("Cuenta creada", {
                    description: "Completa los datos de tu empresa para empezar a emitir.",
                });
                router.push("/onboarding");
            } else {
                toast.success("Cuenta creada. Inicia sesión para continuar.");
                router.push("/login?registered=1");
            }
        } catch (error: unknown) {
            const errorMessage = error instanceof Error
                ? error.message
                : 'Error al crear cuenta';

            toast.error(errorMessage);
        } finally {
            setIsLoading(false);
        }
    };

    return (
        <Card className="w-full max-w-md border-border/60 shadow-sm">
            <CardHeader className="space-y-1">
                <CardTitle className="text-2xl font-semibold tracking-tight">Crear Cuenta</CardTitle>
                <CardDescription>
                    Registra tu empresa para comenzar
                </CardDescription>
            </CardHeader>
            <form method="post" action="" onSubmit={handleSubmit(onSubmit)}>
                <CardContent className="grid gap-4">
                    <div className="grid gap-2">
                        <Label htmlFor="rut">RUT Empresa</Label>
                        <Input
                            id="rut"
                            autoComplete="off"
                            {...register("rut")}
                            onBlur={(e) => setValue("rut", formatRut(e.target.value))}
                            placeholder="76.543.210-K"
                        />
                        {errors.rut && <span className="text-xs text-destructive">{errors.rut.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="razonSocial">Razón Social</Label>
                        <Input id="razonSocial" autoComplete="organization" {...register("razonSocial")} />
                        {errors.razonSocial && <span className="text-xs text-destructive">{errors.razonSocial.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="email">Email Admin</Label>
                        <Input id="email" type="email" autoComplete="email" {...register("email")} />
                        {errors.email && <span className="text-xs text-destructive">{errors.email.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="password">Contraseña</Label>
                        <Input id="password" type="password" autoComplete="new-password" {...register("password")} />
                        {errors.password && <span className="text-xs text-destructive">{errors.password.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="confirmPassword">Confirmar Contraseña</Label>
                        <Input id="confirmPassword" type="password" autoComplete="new-password" {...register("confirmPassword")} />
                        {errors.confirmPassword && <span className="text-xs text-destructive">{errors.confirmPassword.message}</span>}
                    </div>
                </CardContent>
                <CardFooter className="flex flex-col gap-4">
                    <Button
                        className="w-full"
                        type="submit"
                        loading={isLoading}
                        disabled={!hydrated}
                    >
                        Registrarse
                    </Button>
                    <div className="text-sm text-center text-muted-foreground">
                        ¿Ya tienes cuenta?{" "}
                        <Link href="/login" className="font-medium text-primary underline-offset-4 hover:underline">
                            Inicia Sesión
                        </Link>
                    </div>
                </CardFooter>
            </form>
        </Card>
    );
}
