import {
    AlertTriangle,
    Ban,
    CheckCircle2,
    Clock,
    FileSignature,
    FileText,
    Send,
    XCircle,
    type LucideIcon,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { cn } from '@/lib/utils';
import {
    PAYMENT_STATUS,
    paymentStatusOf,
    siiStatusOf,
    statusInfo,
    type StatusTone,
} from '@/lib/status-labels';

/**
 * Badge de un estado. La etiqueta en español sale de `lib/status-labels.ts`
 * (único mapa de estados, F40); aquí solo se decide el color y el ícono.
 */
const TONE_CLASS: Record<StatusTone, string> = {
    neutral: 'border-neutral-subtle-foreground/20 bg-neutral-subtle text-neutral-subtle-foreground',
    info: 'border-info-subtle-foreground/25 bg-info-subtle text-info-subtle-foreground',
    success: 'border-success-subtle-foreground/25 bg-success-subtle text-success-subtle-foreground',
    warning: 'border-warning-subtle-foreground/25 bg-warning-subtle text-warning-subtle-foreground',
    danger: 'border-destructive-subtle-foreground/25 bg-destructive-subtle text-destructive-subtle-foreground',
    signed: 'border-signed-subtle-foreground/25 bg-signed-subtle text-signed-subtle-foreground',
};

const ICONS: Record<string, LucideIcon> = {
    SIGNED: FileSignature,
    SENT: Send,
    ACCEPTED: CheckCircle2,
    ACCEPTED_WITH_OBJECTIONS: AlertTriangle,
    REJECTED: XCircle,
    CANCELLED: Ban,
    IMPORTED_SII: CheckCircle2,
    PAYMENT_PAID: CheckCircle2,
    PAYMENT_PENDING: Clock,
    PAYMENT_OVERDUE: AlertTriangle,
};

const TONE_ICON: Record<StatusTone, LucideIcon> = {
    neutral: FileText,
    info: FileText,
    success: CheckCircle2,
    warning: AlertTriangle,
    danger: XCircle,
    signed: FileSignature,
};

interface StatusBadgeProps {
    status: string;
    className?: string;
    /** Qué estado es (por ejemplo "Estado SII" o "Pago"); va en el tooltip. */
    kind?: string;
}

export function StatusBadge({ status, className, kind }: StatusBadgeProps) {
    const key = typeof status === 'string' ? status.trim().toUpperCase() : '';
    const info = statusInfo(key);

    // Un estado desconocido se muestra tal cual llega, sin inventar semántica.
    if (!info) {
        return (
            <Badge variant="outline" className={cn('whitespace-nowrap', className)}>
                {status}
            </Badge>
        );
    }

    const Icon = ICONS[key] ?? TONE_ICON[info.tone];

    return (
        <Badge
            variant="outline"
            title={kind ? `${kind}: ${info.label}` : undefined}
            data-status={key}
            data-kind={kind}
            className={cn('gap-1 whitespace-nowrap font-medium', TONE_CLASS[info.tone], className)}
        >
            <Icon aria-hidden="true" className="h-3.5 w-3.5 shrink-0" />
            {info.label}
        </Badge>
    );
}

interface InvoiceStatusSource {
    status?: string | null;
    origin?: string | null;
    dteStatus?: string | null;
    ownEmission?: boolean;
    displayStatus?: string | null;
}

/**
 * Los dos estados de una factura (F40): el del SII y el de pago. Se muestran
 * los dos badges cuando el backend entrega ambos.
 */
export function InvoiceStatusBadges({
    invoice,
    className,
}: {
    invoice: InvoiceStatusSource;
    className?: string;
}) {
    const sii = invoice.displayStatus ?? siiStatusOf(invoice);
    const payment = paymentStatusOf(invoice.status);
    return (
        <span className={cn('inline-flex flex-wrap items-center gap-1', className)} data-testid="estado-factura">
            <StatusBadge status={sii} kind="Estado SII" />
            {payment && PAYMENT_STATUS[payment] ? <StatusBadge status={payment} kind="Pago" /> : null}
        </span>
    );
}
