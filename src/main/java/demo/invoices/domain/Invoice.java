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
 * {@link InvoiceFactory} - nowa ({@code create}) albo odtworzona z bazy ({@code restore}). Fabryka podaje reguły pozycji
 * i płatności; faktura wiąże je ze sobą ({@code bind}) i każda pozycja i płatność przechodzi przez regułę, zanim trafi na
 * listę. Nowa faktura nie ma id, dopóki repozytorium jej nie zapisze.
 */
public final class Invoice {

    private final Long id;
    private final String number;
    private final String customerName;
    private final String remarks;
    private final Instant issuedAt;
    private final List<InvoiceLine> lines;
    private final List<Payment> payments;
    private final List<Correction> corrections;
    private final List<Payment> newPayments = new ArrayList<>();
    private final Validator<InvoiceLine> lineValidator;
    private final Validator<Payment> paymentValidator;

    Invoice(
            BoundValidator<Invoice, InvoiceLine> lineRule,
            BoundValidator<Invoice, Payment> paymentRule,
            Long id,
            String number,
            String customerName,
            String remarks,
            Instant issuedAt,
            List<InvoiceLine> lines,
            List<Payment> payments,
            List<Correction> corrections) {
        this.id = id;
        this.number = Objects.requireNonNull(number);
        this.customerName = Objects.requireNonNull(customerName);
        this.remarks = Objects.requireNonNull(remarks);
        this.issuedAt = Objects.requireNonNull(issuedAt);
        this.lines = new ArrayList<>(lines);
        this.payments = new ArrayList<>(payments);
        this.corrections = List.copyOf(corrections);
        this.lineValidator = lineRule.bind(this);
        this.paymentValidator = paymentRule.bind(this);
    }

    /**
     * Dodaje pozycję przy wystawianiu faktury (woła tylko {@link InvoiceFactory#create}) albo rzuca
     * {@link ValidationException}. Wystawionej faktury nie zmienia się pozycjami - do tego są korekty.
     */
    void addLine(InvoiceLine line) {
        lines.add(lineValidator.validate(line));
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

    /** Id z bazy; {@code null} dla nowej, jeszcze niezapisanej faktury. */
    public Long id() {
        return id;
    }

    public boolean isNew() {
        return id == null;
    }

    public String number() {
        return number;
    }

    public String customerName() {
        return customerName;
    }

    public String remarks() {
        return remarks;
    }

    public Instant issuedAt() {
        return issuedAt;
    }

    public List<InvoiceLine> lines() {
        return List.copyOf(lines);
    }

    public List<Payment> payments() {
        return List.copyOf(payments);
    }

    public List<Correction> corrections() {
        return corrections;
    }
}
