import { describe, expect, it, vi } from 'vitest';

vi.mock('@react-pdf/renderer', () => ({
    Document: () => null,
    Page: () => null,
    Text: () => null,
    View: () => null,
    StyleSheet: { create: (styles: unknown) => styles },
    Font: { register: () => undefined },
}));

import { pdfLegalNote, pdfStatusLine } from './InvoicePDF';

describe('F31: PDF de factura', () => {
    it('un documento importado no dice "documento electrónico válido"', () => {
        const importada = { ownEmission: false, origin: 'SII_SYNC', displayStatus: 'IMPORTED_SII' };
        expect(pdfLegalNote(importada)).toContain('Copia informativa de un documento importado');
        expect(pdfLegalNote(importada)).not.toMatch(/válido/i);
    });

    it('un DTE propio no aceptado lo advierte; uno aceptado lo dice', () => {
        expect(pdfLegalNote({ ownEmission: true, displayStatus: 'PENDING' })).toContain('sin validez tributaria');
        expect(pdfLegalNote({ ownEmission: true, displayStatus: 'ACCEPTED' })).toBe(
            'Documento tributario electrónico aceptado por el SII.',
        );
    });

    it('el estado sale traducido, con el estado de pago', () => {
        expect(
            pdfStatusLine({ ownEmission: false, origin: 'SII_SYNC', displayStatus: 'IMPORTED_SII', status: 'PAID' }),
        ).toBe('Estado SII: Registrado en el SII · Pago: Pagada');
    });
});
