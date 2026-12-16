import { describe, expect, it } from 'vitest';
import { summarizeImport } from './importResult';

const noun = {
    one: 'documento importado',
    many: 'documentos importados',
    noneNew: 'No había documentos nuevos para importar',
};

describe('summarizeImport', () => {
    it('informa los importados sin aviso cuando todo salió bien', () => {
        expect(summarizeImport({ successCount: 3, errorCount: 0, message: 'ok' }, noun)).toEqual({
            tone: 'success',
            title: '3 documentos importados',
            description: undefined,
        });
    });

    it('avisa duplicados y filas con error junto a los importados', () => {
        const summary = summarizeImport(
            { successCount: 1, errorCount: 2, duplicateCount: 1, message: '', details: ['Línea 4: falta fecha'] },
            noun,
        );
        expect(summary.tone).toBe('warning');
        expect(summary.title).toBe('1 documento importado');
        expect(summary.description).toBe('1 ya existía en el sistema, 2 filas con error. Línea 4: falta fecha');
    });

    it('marca error cuando no se importó nada y hubo fallas', () => {
        const summary = summarizeImport({ successCount: 0, errorCount: 2, message: 'Procesado: 0 éxitos' }, noun);
        expect(summary.tone).toBe('error');
        expect(summary.title).toBe('No se importó nada');
        expect(summary.description).toBe('2 filas con error');
    });

    it('distingue un archivo que solo traía duplicados', () => {
        const summary = summarizeImport({ successCount: 0, errorCount: 0, duplicateCount: 2, message: '' }, noun);
        expect(summary.tone).toBe('warning');
        expect(summary.title).toBe('No había documentos nuevos para importar');
    });
});
