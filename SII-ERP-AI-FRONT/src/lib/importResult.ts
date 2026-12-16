/**
 * Resultado que devuelven las importaciones del backend (facturas del SII y boletas de honorarios).
 */
export interface ImportResult {
    successCount: number;
    errorCount: number;
    message: string;
    duplicateCount?: number;
    details?: string[];
}

export interface ImportSummary {
    tone: 'success' | 'warning' | 'error';
    title: string;
    description?: string;
}

const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;

/** Convierte el resultado en un aviso corto para el usuario, sin esconder las filas que fallaron. */
export interface ImportLabels {
    /** "documento importado", "boleta importada" */
    one: string;
    /** "documentos importados", "boletas importadas" */
    many: string;
    /** "No había documentos nuevos para importar" */
    noneNew: string;
}

export function summarizeImport(result: ImportResult, labels: ImportLabels): ImportSummary {
    const parts: string[] = [];
    if (result.duplicateCount) {
        parts.push(plural(result.duplicateCount, 'ya existía en el sistema', 'ya existían en el sistema'));
    }
    if (result.errorCount) {
        parts.push(plural(result.errorCount, 'fila con error', 'filas con error'));
    }
    const detail = result.details?.length ? result.details.slice(0, 3).join(' · ') : undefined;
    const description = [parts.join(', '), detail].filter(Boolean).join('. ') || undefined;

    if (result.successCount === 0) {
        return {
            tone: result.errorCount ? 'error' : 'warning',
            title: result.errorCount ? 'No se importó nada' : labels.noneNew,
            description: description ?? result.message,
        };
    }
    return {
        tone: result.errorCount ? 'warning' : 'success',
        title: plural(result.successCount, labels.one, labels.many),
        description,
    };
}
