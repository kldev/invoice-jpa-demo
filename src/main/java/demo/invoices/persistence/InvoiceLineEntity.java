package demo.invoices.persistence;

import demo.invoices.domain.InvoiceLine;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import java.math.BigDecimal;

/**
 * Klucz obcy jako zwykła kolumna, nie {@code @ManyToOne}: nic się nie doczyta samo. Nazwy kolumn z domyślnej
 * strategii Springa: pole {@code invoiceId} to kolumna {@code invoice_id}.
 *
 * <p>Id z sekwencji z krokiem 50 (pooled): Hibernate rezerwuje 50 id jednym {@code nextval} i wstawia pozycje
 * paczką JDBC. Z {@code IDENTITY} każda pozycja byłaby osobnym {@code INSERT}.
 */
@Entity
@Table(schema = "billing", name = "invoice_lines")
class InvoiceLineEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "invoice_lines_id")
    @SequenceGenerator(name = "invoice_lines_id", schema = "billing", sequenceName = "invoice_lines_id_seq", allocationSize = 50)
    private Long id;

    private long invoiceId;

    private String description;

    private BigDecimal quantity;

    private BigDecimal unitNetPrice;

    private BigDecimal vatRate;

    protected InvoiceLineEntity() {}

    InvoiceLineEntity(long invoiceId, InvoiceLine line) {
        this.invoiceId = invoiceId;
        this.description = line.description();
        this.quantity = line.quantity();
        this.unitNetPrice = line.unitNetPrice();
        this.vatRate = line.vatRate();
    }

    long invoiceId() {
        return invoiceId;
    }

    InvoiceLine toDomain() {
        return new InvoiceLine(description, quantity, unitNetPrice, vatRate);
    }
}
