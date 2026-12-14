import { describe, expect, it } from 'vitest';
import { HttpError } from './axios';
import { apiErrorCodeOf, apiErrorMessage } from './api-errors';

describe('F43 / F35: errores de la API por código', () => {
    it('traduce PAYMENT_EXCEEDS_BALANCE aunque el mensaje venga sin formato', () => {
        const error = new HttpError('El monto 3000000 supera el saldo pendiente de la factura (2975000.00).', 422, {
            errorCode: 'PAYMENT_EXCEEDS_BALANCE',
        });
        expect(apiErrorCodeOf(error)).toBe('PAYMENT_EXCEEDS_BALANCE');
        expect(apiErrorMessage(error)).toBe('El monto supera el saldo pendiente de la factura.');
    });

    it('sin código conocido usa el mensaje del backend', () => {
        const error = new HttpError('El período 2026-11 está cerrado.', 422, { errorCode: 'UNPROCESSABLE_ENTITY' });
        expect(apiErrorMessage(error)).toBe('El período 2026-11 está cerrado.');
    });

    it('traduce el 409 crudo "SII Token not found"', () => {
        const error = new HttpError('SII Token not found. Authenticate first.', 409, {});
        expect(apiErrorMessage(error)).toContain('Falta conectar la empresa con el SII');
    });

    it('sin mensaje usa el respaldo', () => {
        expect(apiErrorMessage(null, 'respaldo')).toBe('respaldo');
    });
});

describe('códigos confirmados por el backend (H1)', () => {
    it.each([
        ['PAYMENT_PERIOD_CLOSED', 'período contable'],
        ['PAYMENT_INVOICE_NOT_POSTED', 'asiento contable'],
        ['PAYMENT_INVALID_AMOUNT', 'mayor que cero'],
        ['SII_TOKEN_MISSING', 'SII'],
        ['RATE_LIMITED', 'Demasiadas solicitudes'],
    ])('%s se traduce', (code, text) => {
        expect(apiErrorMessage(new HttpError('raw', 422, { errorCode: code }))).toContain(text);
    });
});
