package demo.invoices.domain;

import demo.invoices.domain.validation.BoundValidator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Jedyne miejsce, które zna całą politykę płatności: składa reguły z {@code and} i {@code or} i podaje je fakturze.
 * Faktura nie wie, ile jest reguł ani jakie. Nowy przepis to nowa klasa w {@link PaymentRules} i jedna linia tutaj.
 */
public final class InvoiceFactory {

    private final BoundValidator<Invoice, Payment> paymentRule;

    public InvoiceFactory(BigDecimal cashLimit) {
        // Kwota dodatnia I w pełnych groszach I nie przed wystawieniem I (przelew/karta ALBO gotówka do limitu) I nie ponad saldo.
        // Saldo na końcu: komunikat o metodzie albo dacie jest ważniejszy niż o kwocie.
        this.paymentRule = new PaymentRules.AmountPositiveValidator()
                .and(new PaymentRules.AmountInWholeGroszeValidator())
                .and(new PaymentRules.NotBeforeIssueValidator())
                .and(new PaymentRules.NonCashValidator().or(new PaymentRules.CashUpToLimitValidator(cashLimit)))
                .and(new PaymentRules.NotAboveBalanceValidator());
    }

    /** Odtworzenie zapisanej faktury - z regułami, więc odtworzony agregat pilnuje ich tak samo jak nowy. */
    public Invoice restore(
            long id,
            String number,
            String customerName,
            Instant issuedAt,
            List<InvoiceLine> lines,
            List<Payment> payments,
            List<Correction> corrections) {
        return new Invoice(paymentRule, id, number, customerName, issuedAt, lines, payments, corrections);
    }
}
