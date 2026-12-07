import { Font } from '@react-pdf/renderer';

/**
 * Familia tipográfica de los PDF del sistema.
 *
 * <p>
 * react-pdf solo conoce las familias registradas: un `fontFamily` como
 * "Helvetica, sans-serif" (sintaxis CSS) no existe para él y el PDF falla con
 * "Font family not registered" (F16). Se registra una familia propia que usa
 * las fuentes estándar del PDF (Helvetica y sus variantes), que no requieren
 * descargar archivos y cubren los acentos y la ñ (WinAnsi).
 * </p>
 */
export const PDF_FONT_FAMILY = 'ErpSans';

let registered = false;

export function registerPdfFonts(): void {
    if (registered) return;
    registered = true;
    Font.register({
        family: PDF_FONT_FAMILY,
        fonts: [
            { src: 'Helvetica', fontWeight: 400, fontStyle: 'normal' },
            { src: 'Helvetica-Bold', fontWeight: 700, fontStyle: 'normal' },
            { src: 'Helvetica-Oblique', fontWeight: 400, fontStyle: 'italic' },
            { src: 'Helvetica-BoldOblique', fontWeight: 700, fontStyle: 'italic' },
        ],
    });
    // Sin guiones de corte: un RUT o un folio no deben partirse en dos líneas.
    Font.registerHyphenationCallback((word) => [word]);
}
