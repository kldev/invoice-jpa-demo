package demo.invoices.persistence;

import demo.invoices.domain.Correction;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(schema = "billing", name = "invoice_corrections")
class InvoiceCorrectionEntity {

    @Id
    private Long id;

    private long invoiceId;

    private String number;

    private String reason;

    private BigDecimal grossDelta;

    private Instant issuedAt;

    protected InvoiceCorrectionEntity() {}

    long invoiceId() {
        return invoiceId;
    }

    Correction toDomain() {
        return new Correction(number, reason, grossDelta, issuedAt);
    }
}
