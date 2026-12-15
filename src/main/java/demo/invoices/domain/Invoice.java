package demo.invoices.domain;

import demo.invoices.domain.validation.BoundValidator;
import demo.invoices.domain.validation.ValidationException;
import demo.invoices.domain.validation.Validator;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Agregat faktury. Zwykła klasa Javy: nie wie nic o JPA, nie ma leniwych kolekcji ani proxy. Powstaje tylko przez
 * {@link InvoiceFactory}, która podaje regułę płatności; faktura wiąże ją ze sobą ({@code bind}) i każda płatność
 * przechodzi przez nią, zanim trafi na listę. Zmiany repozytorium odbiera przez {@link #takeNewPayments()}.
 */
public final class Invoice {

    private final long id;
    private final String number;
    private final String customerName;
    private final Instant issuedAt;
    private final List<InvoiceLine> lines;
    private final List<Payment> payments;
    private final List<Correction> corrections;
    private final List<Payment> newPayments = new ArrayList<>();
    private final Validator<Payment> paymentValidator;

    Invoice(
            BoundValidator<Invoice, Payment> paymentRule,
            long id,
            String number,
            String customerName,
            Instant issuedAt,
            List<InvoiceLine> lines,
            List<Payment> payments,
            List<Correction> corrections) {
        this.id = id;
        this.number = Objects.requireNonNull(number);
        this.customerName = Objects.requireNonNull(customerName);
        this.issuedAt = Objects.requireNonNull(issuedAt);
        this.lines = List.copyOf(lines);
        this.payments = new ArrayList<>(payments);
        this.corrections = List.copyOf(corrections);
        this.paymentValidator = paymentRule.bind(this);
    }

    /**
     * Rejestruje płatność albo rzuca {@link ValidationException} - wtedy faktura zostaje bez zmian. Na listę trafia
     * wynik walidacji, a nie surowe wejście.
     */
    public Payment registerPayment(BigDecimal amount, PaymentMethod method, Instant paidAt) {
        var payment = paymentValidator.validate(new Payment(amount, method, paidAt));
        payments.add(payment);
        newPayments.add(payment);
        return payment;
    }

    public BigDecimal grossTotal() {
        var linesTotal = lines.stream().map(InvoiceLine::grossAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var corrected = corrections.stream().map(Correction::grossDelta).reduce(BigDecimal.ZERO, BigDecimal::add);
        return linesTotal.add(corrected);
    }

    public BigDecimal paidTotal() {
        return payments.stream().map(Payment::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    public BigDecimal balance() {
        return grossTotal().subtract(paidTotal());
    }

    /** Płatności dodane od odtworzenia; po odebraniu lista jest pusta (repozytorium zapisuje je raz). */
    public List<Payment> takeNewPayments() {
        var taken = List.copyOf(newPayments);
        newPayments.clear();
        return taken;
    }

    public long id() {
        return id;
    }

    public String number() {
        return number;
    }

    public String customerName() {
        return customerName;
    }

    public Instant issuedAt() {
        return issuedAt;
    }

    public List<InvoiceLine> lines() {
        return lines;
    }

    public List<Payment> payments() {
        return List.copyOf(payments);
    }

    public List<Correction> corrections() {
        return corrections;
    }
}
