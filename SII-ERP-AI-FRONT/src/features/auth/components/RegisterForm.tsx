"use client";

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
    razonSocial: z.string().min(1, "Razón Social requerida").max(200, "Máximo 200 caracteres"),
    email: z.string().email("Email inválido"),
    password: z.string().min(8, "La contraseña debe tener al menos 8 caracteres").max(72, "La contraseña puede tener hasta 72 caracteres"),
    confirmPassword: z.string(),
    declaresAuthority: z.boolean().refine((v) => v === true, {
        message: "Debes declarar que estás facultado para registrar esta empresa",
    }),
}).refine((data) => data.password === data.confirmPassword, {
    message: "Las contraseñas no coinciden",
    path: ["confirmPassword"],
});

type RegisterFormData = z.infer<typeof registerSchema>;

export function RegisterForm() {
    const router = useRouter();
    const [isLoading, setIsLoading] = useState(false);

    const { register, handleSubmit, setValue, formState: { errors } } = useForm<RegisterFormData>({
        resolver: zodResolver(registerSchema),
        defaultValues: { declaresAuthority: false },
    });

    const onSubmit = async (data: RegisterFormData) => {
        setIsLoading(true);
        try {
            // Register creates the company and user, and might return token/login right away
            // Or just success. Assuming it returns AuthResponse similar to login or we redirect to login.
            // The prompt/plan implied redirect to login, but if register returns token we could auto-login.
            // Let's stick to plan: redirect to login.
            // Wait, if it auto-logs in, that's better UX.
            // The service returns AuthResponse in my implementation plan.

            await authService.register({
                rut: data.rut,
                razonSocial: data.razonSocial,
                adminEmail: data.email,
                adminPassword: data.password,
                declaresAuthority: data.declaresAuthority,
            });

            toast.success("Cuenta creada. Un administrador revisará la empresa antes de habilitar la firma y las consultas al SII. Por favor inicia sesión.");
            router.push("/login");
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
        <Card className="w-full max-w-md">
            <CardHeader>
                <CardTitle className="text-2xl">Crear Cuenta</CardTitle>
                <CardDescription>
                    Registra tu empresa para comenzar
                </CardDescription>
            </CardHeader>
            <form onSubmit={handleSubmit(onSubmit)}>
                <CardContent className="grid gap-4">
                    <div className="grid gap-2">
                        <Label htmlFor="rut">RUT Empresa</Label>
                        <Input
                            id="rut"
                            {...register("rut")}
                            onBlur={(e) => setValue("rut", formatRut(e.target.value))}
                            placeholder="76.543.210-K"
                        />
                        {errors.rut && <span className="text-xs text-destructive">{errors.rut.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="razonSocial">Razón Social</Label>
                        <Input id="razonSocial" {...register("razonSocial")} />
                        {errors.razonSocial && <span className="text-xs text-destructive">{errors.razonSocial.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="email">Email Admin</Label>
                        <Input id="email" type="email" {...register("email")} />
                        {errors.email && <span className="text-xs text-destructive">{errors.email.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="password">Contraseña</Label>
                        <Input id="password" type="password" {...register("password")} />
                        {errors.password && <span className="text-xs text-destructive">{errors.password.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <Label htmlFor="confirmPassword">Confirmar Contraseña</Label>
                        <Input id="confirmPassword" type="password" {...register("confirmPassword")} />
                        {errors.confirmPassword && <span className="text-xs text-destructive">{errors.confirmPassword.message}</span>}
                    </div>
                    <div className="grid gap-2">
                        <label htmlFor="declaresAuthority" className="flex items-start gap-2 text-sm">
                            <input
                                id="declaresAuthority"
                                type="checkbox"
                                className="mt-1"
                                {...register("declaresAuthority")}
                            />
                            <span>
                                Declaro que soy representante legal de esta empresa o que estoy autorizado por ella para
                                registrarla. La firma electrónica y las consultas al SII se habilitan después de una revisión.
                            </span>
                        </label>
                        {errors.declaresAuthority && <span className="text-xs text-destructive">{errors.declaresAuthority.message}</span>}
                    </div>
                </CardContent>
                <CardFooter className="flex flex-col gap-4">
                    <Button className="w-full" type="submit" disabled={isLoading}>
                        {isLoading ? "Creando cuenta..." : "Registrarse"}
                    </Button>
                    <div className="text-sm text-center text-muted-foreground">
                        ¿Ya tienes cuenta?{" "}
                        <Link href="/login" className="underline text-primary">
                            Inicia Sesión
                        </Link>
                    </div>
                </CardFooter>
            </form>
        </Card>
    );
}
