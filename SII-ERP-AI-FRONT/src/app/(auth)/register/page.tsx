"use client";

import { Suspense } from "react";
import { useSearchParams } from "next/navigation";
import { RegisterForm } from "@/features/auth/components/RegisterForm";
import { AcceptInvitationForm } from "@/features/auth/components/AcceptInvitationForm";

/** Con ?token= es el enlace de una invitación; sin él, el registro de una empresa nueva. */
function Register() {
    const token = useSearchParams().get("token");
    return token ? <AcceptInvitationForm token={token} /> : <RegisterForm />;
}

export default function RegisterPage() {
    return (
        <Suspense fallback={null}>
            <Register />
        </Suspense>
    );
}
