import { describe, expect, it } from 'vitest';
import {
    auditDetailLabel,
    dueDateSourceLabel,
    paymentStatusLabel,
    paymentStatusOf,
    siiStatusOf,
    statusLabel,
} from './status-labels';

describe('F40: estados en español en un solo lugar', () => {
    it('una boleta del POS (status PAID, dteStatus PENDIENTE) tiene estado SII y estado de pago', () => {
        const boleta = { status: 'PAID', origin: 'DTE_EMISSION', dteStatus: 'PENDIENTE', ownEmission: true };
        expect(siiStatusOf(boleta)).toBe('PENDING');
        expect(statusLabel(siiStatusOf(boleta))).toBe('Pendiente de envío');
        expect(paymentStatusLabel(boleta.status)).toBe('Pagada');
    });

    it('una factura importada pagada sigue "Registrado en el SII" y además "Pagada"', () => {
        const importada = { status: 'PAID', origin: 'SII_SYNC', ownEmission: false };
        expect(statusLabel(siiStatusOf(importada))).toBe('Registrado en el SII');
        expect(paymentStatusOf(importada.status)).toBe('PAYMENT_PAID');
        expect(statusLabel(paymentStatusOf(importada.status))).toBe('Pagada');
    });

    it('nunca usa el estado de pago como estado SII', () => {
        expect(siiStatusOf({ origin: 'DTE_EMISSION', dteStatus: null })).toBe('PENDING');
        expect(siiStatusOf({ origin: 'DTE_EMISSION', dteStatus: 'ACEPTADO' })).toBe('ACCEPTED');
        expect(siiStatusOf({ origin: 'DTE_EMISSION', dteStatus: 'ACEPTADO_CON_REPAROS' })).toBe(
            'ACCEPTED_WITH_OBJECTIONS',
        );
        expect(siiStatusOf({ origin: 'DTE_EMISSION', dteStatus: 'RECHAZADO' })).toBe('REJECTED');
        expect(siiStatusOf({ origin: 'MANUAL_IMPORT' })).toBe('IMPORTED');
    });

    it('F35: traduce CAF, honorarios y el historial', () => {
        expect(statusLabel('POR_AGOTARSE')).toBe('Por agotarse');
        expect(statusLabel('VALID')).toBe('Vigente');
        expect(paymentStatusLabel('PENDING')).toBe('Pago pendiente');
        expect(paymentStatusLabel('OVERDUE')).toBe('Vencida');
        expect(auditDetailLabel('Invoice folio 201 created')).toBe('Factura folio 201 creada');
        expect(statusLabel('ALGO_NUEVO')).toBe('ALGO_NUEVO');
    });
});

describe('dueDateSource (B33)', () => {
    it('traduce el origen del vencimiento', () => {
        expect(dueDateSourceLabel('CONTADO')).toBe('Contado');
        expect(dueDateSourceLabel('DOCUMENTO')).toBe('Según documento');
        expect(dueDateSourceLabel('PLAZO_LEGAL_30_DIAS')).toBe('Plazo legal 30 días');
        expect(dueDateSourceLabel(null)).toBe('');
    });
});
