package demo.invoices.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Wiersz faktury. Bez kolekcji: dzieci ładuje repozytorium osobnymi zapytaniami. */
@Entity
@Table(schema = "billing", name = "invoices")
class InvoiceEntity {

    @Id
    private Long id;

    private String number;

    private String customerName;

    private Instant issuedAt;

    protected InvoiceEntity() {}

    long id() {
        return id;
    }

    String number() {
        return number;
    }

    String customerName() {
        return customerName;
    }

    Instant issuedAt() {
        return issuedAt;
    }
}
