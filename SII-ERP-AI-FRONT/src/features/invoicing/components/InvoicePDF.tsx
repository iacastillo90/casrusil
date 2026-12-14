import React from 'react';
import { Document, Page, Text, View, StyleSheet } from '@react-pdf/renderer';
import { formatCLP, formatDate, formatRut } from '@/lib/formatters';
import { Invoice } from '@/features/invoicing/types/invoice.types';
import { dueDateSourceLabel, paymentStatusOf, siiStatusOf, statusLabel } from '@/lib/status-labels';
import { PDF_FONT_FAMILY } from '@/lib/pdf-fonts';

// Styles for the PDF
const styles = StyleSheet.create({
    page: {
        flexDirection: 'column',
        padding: 30,
        fontFamily: PDF_FONT_FAMILY,
        backgroundColor: '#ffffff',
    },
    header: {
        borderBottomWidth: 2,
        borderBottomColor: '#000000',
        paddingBottom: 15,
        marginBottom: 20,
    },
    title: {
        fontSize: 24,
        fontWeight: 700,
        marginBottom: 5,
    },
    subtitle: {
        fontSize: 12,
        color: '#666666',
    },
    invoiceInfo: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        marginBottom: 30,
    },
    invoiceDetails: {
        width: '50%',
    },
    invoiceMeta: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        marginTop: 10,
    },
    metaLabel: {
        fontSize: 10,
        color: '#666666',
    },
    metaValue: {
        fontSize: 10,
        fontWeight: 500,
    },
    section: {
        marginBottom: 20,
    },
    sectionTitle: {
        fontSize: 14,
        fontWeight: 600,
        marginBottom: 10,
        paddingBottom: 5,
        borderBottomWidth: 1,
        borderBottomColor: '#e0e0e0',
    },
    tableHeader: {
        flexDirection: 'row',
        backgroundColor: '#f5f5f5',
    },
    tableRow: {
        flexDirection: 'row',
        borderStyle: 'solid',
        borderWidth: 1,
        borderLeftWidth: 0,
        borderBottomWidth: 0,
    },
    tableCol: {
        borderStyle: 'solid',
        borderWidth: 1,
        borderLeftWidth: 0,
        borderBottomWidth: 0,
        padding: 8,
    },
    descriptionCol: {
        width: '40%',
    },
    quantityCol: {
        width: '15%',
    },
    priceCol: {
        width: '15%',
    },
    totalCol: {
        width: '15%',
    },
    tableCell: {
        fontSize: 10,
    },
    tableCellBold: {
        fontSize: 10,
        fontWeight: 500,
    },
    footer: {
        marginTop: 30,
        paddingTop: 20,
        borderTopWidth: 2,
        borderTopColor: '#000000',
    },
    summaryRow: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        paddingVertical: 5,
    },
    summaryLabel: {
        fontSize: 12,
        color: '#666666',
    },
    summaryValue: {
        fontSize: 12,
        fontWeight: 500,
    },
    totalRow: {
        flexDirection: 'row',
        justifyContent: 'space-between',
        paddingVertical: 10,
        borderTopWidth: 1,
        borderTopColor: '#000000',
    },
    totalLabel: {
        fontSize: 14,
        fontWeight: 700,
    },
    totalValue: {
        fontSize: 16,
        fontWeight: 700,
        color: '#000000',
    },
    footerText: {
        fontSize: 10,
        color: '#999999',
        textAlign: 'center',
        marginTop: 20,
    },
});

// Status colors

/**
 * Leyenda legal del pie (F31). Solo un DTE emitido aquí y aceptado por el SII
 * se presenta como documento tributario; un importado o uno no aceptado lo dice.
 */
export const pdfLegalNote = (invoice: Pick<Invoice, 'ownEmission' | 'origin' | 'displayStatus'>): string => {
    const sii = invoice.displayStatus ?? siiStatusOf(invoice);
    const own = invoice.ownEmission ?? invoice.origin === 'DTE_EMISSION';
    if (!own) {
        return 'Copia informativa de un documento importado del registro del SII. No reemplaza al documento tributario original.';
    }
    if (sii === 'ACCEPTED' || sii === 'ACCEPTED_WITH_OBJECTIONS') {
        return 'Documento tributario electrónico aceptado por el SII.';
    }
    return 'Documento no aceptado por el SII: copia informativa sin validez tributaria.';
};

/** Línea de estado del PDF: estado SII y, si viene, estado de pago (F31, F40). */
export const pdfStatusLine = (invoice: Pick<Invoice, 'ownEmission' | 'origin' | 'displayStatus' | 'dteStatus' | 'status'>): string => {
    const sii = statusLabel(invoice.displayStatus ?? siiStatusOf(invoice));
    const payment = paymentStatusOf(invoice.status);
    return payment ? `Estado SII: ${sii} · Pago: ${statusLabel(payment)}` : `Estado SII: ${sii}`;
};

interface InvoicePDFProps {
    invoice: Invoice;
}

export const InvoicePDF: React.FC<InvoicePDFProps> = ({ invoice }) => {
    // Totales calculados por el backend (no se recalculan en el cliente).
    const netAmount = invoice.netAmount;
    const taxAmount = invoice.taxAmount;
    const totalAmount = invoice.totalAmount;

    return (
        <Document>
            <Page size="A4" style={styles.page}>
                {/* Header with Title */}
                <View style={styles.header}>
                    <Text style={styles.title}>FACTURA ELECTRÓNICA</Text>
                    <View style={{ marginTop: 5 }}>
                        <Text style={styles.subtitle}>{pdfStatusLine(invoice)}</Text>
                    </View>
                </View>

                {/* Invoice Metadata */}
                <View style={styles.invoiceInfo}>
                    {/* Emisor */}
                    <View style={styles.invoiceDetails}>
                        <Text style={styles.sectionTitle}>Emisor</Text>
                        <View style={styles.invoiceMeta}>
                            <View>
                                <Text style={styles.metaLabel}>Razón Social:</Text>
                                <Text style={styles.metaValue}>{invoice.issuerName || 'N/A'}</Text>
                            </View>
                            <View style={{ marginTop: 5 }}>
                                <Text style={styles.metaLabel}>RUT Emisor:</Text>
                                <Text style={styles.metaValue}>{invoice.issuerRut || 'N/A'}</Text>
                            </View>
                        </View>
                    </View>

                    {/* Receptor */}
                    <View style={styles.invoiceDetails}>
                        <Text style={styles.sectionTitle}>Receptor</Text>
                        <View style={styles.invoiceMeta}>
                            <View>
                                <Text style={styles.metaLabel}>Razón Social:</Text>
                                <Text style={styles.metaValue}>
                                    {invoice.recipientName ||
                                        (invoice.recipientRut ? formatRut(invoice.recipientRut) : 'N/A')}
                                </Text>
                            </View>
                            <View style={{ marginTop: 5 }}>
                                <Text style={styles.metaLabel}>RUT:</Text>
                                <Text style={styles.metaValue}>{invoice.recipientRut || 'N/A'}</Text>
                            </View>
                        </View>
                    </View>
                </View>

                {/* Invoice Details */}
                <View style={styles.invoiceInfo}>
                    <View style={styles.invoiceDetails}>
                        <Text style={styles.metaLabel}>Folio:</Text>
                        <Text style={styles.metaValue}>{invoice.folio || 'Por generar'}</Text>
                    </View>
                    <View style={styles.invoiceDetails}>
                        <Text style={styles.metaLabel}>Fecha de Emisión:</Text>
                        <Text style={styles.metaValue}>{invoice.issueDate ? formatDate(invoice.issueDate) : 'N/A'}</Text>
                    </View>
                    {invoice.dueDate && (
                        <View style={styles.invoiceDetails}>
                            <Text style={styles.metaLabel}>Fecha de Vencimiento:</Text>
                            <Text style={styles.metaValue}>
                                {formatDate(invoice.dueDate)}
                                {dueDateSourceLabel(invoice.dueDateSource) ? ` (${dueDateSourceLabel(invoice.dueDateSource)})` : ''}
                            </Text>
                        </View>
                    )}
                </View>

                {/* Line Items Table */}
                <View style={styles.section}>
                    <Text style={styles.sectionTitle}>Detalle de Líneas</Text>
                    <View style={styles.tableHeader}>
                        <View style={styles.descriptionCol}>
                            <Text style={styles.tableCellBold}>Descripción</Text>
                        </View>
                        <View style={styles.quantityCol}>
                            <Text style={styles.tableCellBold}>Cant.</Text>
                        </View>
                        <View style={styles.priceCol}>
                            <Text style={styles.tableCellBold}>Precio</Text>
                        </View>
                        <View style={styles.totalCol}>
                            <Text style={styles.tableCellBold}>Total</Text>
                        </View>
                    </View>
                    {invoice.lines.map((line, index) => (
                        <View key={line.id || index} style={styles.tableRow}>
                            <View style={styles.descriptionCol}>
                                <Text style={styles.tableCell}>{line.description}</Text>
                            </View>
                            <View style={styles.quantityCol}>
                                <Text style={{ ...styles.tableCell, textAlign: 'right' }}>
                                    {line.quantity}
                                </Text>
                            </View>
                            <View style={styles.priceCol}>
                                <Text style={styles.tableCell}>
                                    {formatCLP(line.unitPrice)}
                                </Text>
                            </View>
                            <View style={styles.totalCol}>
                                <Text style={styles.tableCell}>
                                    {formatCLP(line.lineTotal || line.quantity * line.unitPrice)}
                                </Text>
                            </View>
                        </View>
                    ))}
                </View>

                {/* Summary/Totals */}
                <View style={styles.footer}>
                    <View style={styles.summaryRow}>
                        <Text style={styles.summaryLabel}>Neto:</Text>
                        <Text style={styles.summaryValue}>{formatCLP(netAmount)}</Text>
                    </View>
                    <View style={styles.summaryRow}>
                        <Text style={styles.summaryLabel}>IVA (19%):</Text>
                        <Text style={styles.summaryValue}>{formatCLP(taxAmount)}</Text>
                    </View>
                    <View style={styles.totalRow}>
                        <Text style={styles.totalLabel}>Total:</Text>
                        <Text style={styles.totalValue}>
                            {formatCLP(totalAmount)}
                        </Text>
                    </View>
                </View>

                {/* Footer */}
                <Text style={styles.footerText}>
                    {pdfLegalNote(invoice)}
                </Text>
                <Text style={styles.footerText}>
                    Generado el: {formatDate(new Date().toISOString())}
                </Text>
            </Page>
        </Document>
    );
};

export default InvoicePDF;