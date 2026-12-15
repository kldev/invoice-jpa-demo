package demo.invoices.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Agregat faktury. Zwykła klasa Javy: nie wie nic o JPA, nie ma leniwych kolekcji ani proxy. Repozytorium
 * odtwarza ją w całości ({@link #restore}), a zmiany odbiera przez {@link #takeNewPayments()}.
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

    private Invoice(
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
    }

    /** Odtworzenie istniejącej faktury z zapisanego stanu. */
    public static Invoice restore(
            long id,
            String number,
            String customerName,
            Instant issuedAt,
            List<InvoiceLine> lines,
            List<Payment> payments,
            List<Correction> corrections) {
        return new Invoice(id, number, customerName, issuedAt, lines, payments, corrections);
    }

    /** Reguła: kwota dodatnia i nie większa niż saldo. */
    public PaymentResult registerPayment(BigDecimal amount, String method, Instant paidAt) {
        if (amount.signum() <= 0) {
            return PaymentResult.INVALID_AMOUNT;
        }
        if (amount.compareTo(balance()) > 0) {
            return PaymentResult.OVERPAYMENT;
        }
        var payment = new Payment(amount, method, paidAt);
        payments.add(payment);
        newPayments.add(payment);
        return PaymentResult.REGISTERED;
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
