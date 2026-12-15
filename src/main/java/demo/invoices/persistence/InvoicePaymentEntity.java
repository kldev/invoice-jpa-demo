package demo.invoices.persistence;

import demo.invoices.domain.Payment;
import demo.invoices.domain.PaymentMethod;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(schema = "billing", name = "invoice_payments")
class InvoicePaymentEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private long invoiceId;

    private BigDecimal amount;

    private String method;

    private Instant paidAt;

    protected InvoicePaymentEntity() {}

    InvoicePaymentEntity(long invoiceId, Payment payment) {
        this.invoiceId = invoiceId;
        this.amount = payment.amount();
        this.method = payment.method().label();
        this.paidAt = payment.paidAt();
    }

    long invoiceId() {
        return invoiceId;
    }

    Payment toDomain() {
        return new Payment(amount, PaymentMethod.fromLabel(method), paidAt);
    }
}
