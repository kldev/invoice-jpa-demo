package demo.invoices.domain;

import demo.invoices.domain.validation.BoundValidator;
import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Jedyne miejsce, które zna całą politykę faktury: składa reguły pozycji i płatności z {@code and} i {@code or} i
 * podaje je fakturze. Faktura nie wie, ile jest reguł ani jakie. Nowy przepis to nowa klasa w {@link LineRules} albo
 * {@link PaymentRules} i jedna linia tutaj.
 */
public final class InvoiceFactory {

    public static final int MAX_CUSTOMER_NAME = 200;
    public static final int MAX_REMARKS = 2000;

    private final BoundValidator<Invoice, InvoiceLine> lineRule;
    private final BoundValidator<Invoice, Payment> paymentRule;

    public InvoiceFactory(BigDecimal cashLimit, List<BigDecimal> vatRates, int maxLines) {
        // Limit pozycji I opis I ilość I cena I stawka VAT. Limit pierwszy: przy za dużej fakturze nie ma sensu
        // sprawdzać kolejnej pozycji.
        this.lineRule = new LineRules.LineLimitValidator(maxLines)
                .and(new LineRules.DescriptionRequiredValidator())
                .and(new LineRules.QuantityPositiveValidator())
                .and(new LineRules.UnitNetPriceInWholeGroszeValidator())
                .and(new LineRules.VatRateAllowedValidator(vatRates));

        // Kwota dodatnia I w pełnych groszach I nie przed wystawieniem I (przelew/karta ALBO gotówka do limitu)
        // I nie ponad saldo. Saldo na końcu: komunikat o metodzie albo dacie jest ważniejszy niż o kwocie.
        this.paymentRule = new PaymentRules.AmountPositiveValidator()
                .and(new PaymentRules.AmountInWholeGroszeValidator())
                .and(new PaymentRules.NotBeforeIssueValidator())
                .and(new PaymentRules.NonCashValidator().or(new PaymentRules.CashUpToLimitValidator(cashLimit)))
                .and(new PaymentRules.NotAboveBalanceValidator());
    }

    /**
     * Wystawienie nowej faktury: nagłówek, potem każda pozycja przez regułę pozycji. Bez pozycji faktury nie ma.
     * Rzuca {@link ValidationException} przy pierwszym złamanym przepisie.
     */
    public Invoice create(String number, String customerName, String remarks, Instant issuedAt, List<InvoiceLine> lines) {
        if (customerName == null || customerName.isBlank() || customerName.length() > MAX_CUSTOMER_NAME) {
            throw new ValidationException("Nazwa nabywcy jest wymagana i ma najwyżej " + MAX_CUSTOMER_NAME + " znaków.");
        }
        var text = remarks == null ? "" : remarks;
        if (text.length() > MAX_REMARKS) {
            throw new ValidationException("Uwagi mają najwyżej " + MAX_REMARKS + " znaków.");
        }
        if (lines.isEmpty()) {
            throw new ValidationException("Faktura musi mieć co najmniej jedną pozycję.");
        }
        var invoice = new Invoice(
                lineRule, paymentRule, null, number, customerName.strip(), text, issuedAt, List.of(), List.of(), List.of());
        lines.forEach(invoice::addLine);
        return invoice;
    }

    /** Odtworzenie zapisanej faktury - z regułami, więc odtworzony agregat pilnuje ich tak samo jak nowy. */
    public Invoice restore(
            long id,
            String number,
            String customerName,
            String remarks,
            Instant issuedAt,
            List<InvoiceLine> lines,
            List<Payment> payments,
            List<Correction> corrections) {
        return new Invoice(
                lineRule, paymentRule, id, number, customerName, remarks, issuedAt, lines, payments, corrections);
    }
}
