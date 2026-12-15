package demo.invoices.application;

import demo.invoices.domain.Invoice;
import java.math.BigDecimal;

public record InvoiceSummary(
        long invoiceId,
        String number,
        String customerName,
        int lineCount,
        int paymentCount,
        int correctionCount,
        BigDecimal grossTotal,
        BigDecimal paidTotal,
        BigDecimal balance) {

    static InvoiceSummary of(Invoice invoice) {
        return new InvoiceSummary(
                invoice.id(),
                invoice.number(),
                invoice.customerName(),
                invoice.lines().size(),
                invoice.payments().size(),
                invoice.corrections().size(),
                invoice.grossTotal(),
                invoice.paidTotal(),
                invoice.balance());
    }
}
