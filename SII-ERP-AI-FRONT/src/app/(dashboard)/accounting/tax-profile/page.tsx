'use client';

import { PageHeader } from '@/features/accounting/components/PageHeader';
import { TaxProfileForm } from '@/features/accounting/components/TaxProfileForm';

/** Perfil tributario (régimen y tasa PPM). Solo ADMIN y ACCOUNTANT (RoleGuard). */
export default function TaxProfilePage() {
    return (
        <div className="space-y-6">
            <PageHeader
                title="Perfil tributario"
                description="Régimen tributario y tasa de PPM de la empresa. Se usan en el borrador del F22 y en el PPM del F29."
            />
            <TaxProfileForm />
        </div>
    );
}
