package demo.invoices.persistence;

import demo.invoices.domain.InvoiceLine;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * Klucz obcy jako zwykła kolumna, nie {@code @ManyToOne}: nic się nie doczyta samo. Nazwy kolumn z domyślnej
 * strategii Springa: pole {@code invoiceId} to kolumna {@code invoice_id}.
 */
@Entity
@Table(schema = "billing", name = "invoice_lines")
class InvoiceLineEntity {

    @Id
    private Long id;

    private long invoiceId;

    private String description;

    private BigDecimal quantity;

    private BigDecimal unitNetPrice;

    private BigDecimal vatRate;

    protected InvoiceLineEntity() {}

    long invoiceId() {
        return invoiceId;
    }

    InvoiceLine toDomain() {
        return new InvoiceLine(description, quantity, unitNetPrice, vatRate);
    }
}
