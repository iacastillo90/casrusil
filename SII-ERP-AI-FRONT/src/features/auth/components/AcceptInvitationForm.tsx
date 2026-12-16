"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import * as z from "zod";
import { useRouter } from "next/navigation";
import { useQuery } from "@tanstack/react-query";
import { Loader2 } from "lucide-react";
import { toast } from "sonner";
import Link from "next/link";

import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Form, FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import { Card, CardContent, CardDescription, CardFooter, CardHeader, CardTitle } from "@/components/ui/card";
import { roleLabel } from "@/features/settings/roles";
import { authService } from "../services/auth.service";
import { invitationService } from "../services/invitation.service";

export const acceptInvitationSchema = z.object({
    fullName: z.string().trim().min(2, "Ingresa tu nombre").max(120, "Máximo 120 caracteres"),
    password: z.string().min(8, "Mínimo 8 caracteres").max(72, "Máximo 72 caracteres"),
    confirmPassword: z.string(),
}).refine((d) => d.password === d.confirmPassword, {
    path: ["confirmPassword"],
    message: "Las contraseñas no coinciden",
});

type AcceptInvitationValues = z.infer<typeof acceptInvitationSchema>;

/** Pantalla del enlace de invitación (/register?token=...): crea la cuenta y entra. */
export function AcceptInvitationForm({ token }: { token: string }) {
    const router = useRouter();
    const [isSubmitting, setIsSubmitting] = useState(false);
    const invitation = useQuery({
        queryKey: ["invitation", token],
        queryFn: () => invitationService.get(token),
        retry: false,
    });

    const form = useForm<AcceptInvitationValues>({
        resolver: zodResolver(acceptInvitationSchema),
        defaultValues: { fullName: "", password: "", confirmPassword: "" },
    });

    async function onSubmit(values: AcceptInvitationValues) {
        if (!invitation.data) return;
        setIsSubmitting(true);
        try {
            await invitationService.accept(token, values.fullName.trim(), values.password);
            await authService.login({ email: invitation.data.email, password: values.password });
            toast.success(`Bienvenido a ${invitation.data.companyName}`);
            router.push("/dashboard");
        } catch (error) {
            toast.error("No se pudo crear la cuenta", {
                description: error instanceof Error ? error.message : "Inténtalo nuevamente",
            });
        } finally {
            setIsSubmitting(false);
        }
    }

    if (invitation.isLoading) {
        return (
            <Card>
                <CardContent className="flex items-center gap-2 py-8 text-sm text-muted-foreground">
                    <Loader2 className="h-4 w-4 animate-spin" /> Revisando la invitación...
                </CardContent>
            </Card>
        );
    }

    if (invitation.isError || !invitation.data) {
        return (
            <Card>
                <CardHeader>
                    <CardTitle className="text-2xl">Invitación no válida</CardTitle>
                    <CardDescription>
                        El enlace venció o ya se usó. Pídele a quien te invitó que te envíe una invitación nueva.
                    </CardDescription>
                </CardHeader>
                <CardFooter>
                    <Link href="/login" className="text-sm underline">Ir a iniciar sesión</Link>
                </CardFooter>
            </Card>
        );
    }

    const { email, companyName, role } = invitation.data;

    return (
        <Card>
            <CardHeader>
                <CardTitle className="text-2xl">Únete a {companyName}</CardTitle>
                <CardDescription>
                    Te invitaron como <strong>{roleLabel(role)}</strong> con el correo <strong>{email}</strong>.
                    Elige tu nombre y una contraseña para entrar.
                </CardDescription>
            </CardHeader>
            <CardContent>
                <Form {...form}>
                    <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4">
                        <FormField
                            control={form.control}
                            name="fullName"
                            render={({ field }) => (
                                <FormItem>
                                    <FormLabel>Nombre completo</FormLabel>
                                    <FormControl>
                                        <Input autoComplete="name" disabled={isSubmitting} {...field} />
                                    </FormControl>
                                    <FormMessage />
                                </FormItem>
                            )}
                        />
                        <FormField
                            control={form.control}
                            name="password"
                            render={({ field }) => (
                                <FormItem>
                                    <FormLabel>Contraseña</FormLabel>
                                    <FormControl>
                                        <Input type="password" autoComplete="new-password" disabled={isSubmitting} {...field} />
                                    </FormControl>
                                    <FormMessage />
                                </FormItem>
                            )}
                        />
                        <FormField
                            control={form.control}
                            name="confirmPassword"
                            render={({ field }) => (
                                <FormItem>
                                    <FormLabel>Repite la contraseña</FormLabel>
                                    <FormControl>
                                        <Input type="password" autoComplete="new-password" disabled={isSubmitting} {...field} />
                                    </FormControl>
                                    <FormMessage />
                                </FormItem>
                            )}
                        />
                        <Button type="submit" className="w-full" disabled={isSubmitting}>
                            {isSubmitting && <Loader2 className="mr-2 h-4 w-4 animate-spin" />}
                            Crear cuenta y entrar
                        </Button>
                    </form>
                </Form>
            </CardContent>
        </Card>
    );
}
