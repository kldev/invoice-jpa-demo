package demo.invoices.persistence;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/** Wiersz faktury. Bez kolekcji: dzieci ładuje i zapisuje repozytorium osobnymi zapytaniami. */
@Entity
@Table(schema = "billing", name = "invoices")
class InvoiceEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String number;

    private String customerName;

    private String remarks;

    private Instant issuedAt;

    protected InvoiceEntity() {}

    InvoiceEntity(String number, String customerName, String remarks, Instant issuedAt) {
        this.number = number;
        this.customerName = customerName;
        this.remarks = remarks;
        this.issuedAt = issuedAt;
    }

    long id() {
        return id;
    }

    String number() {
        return number;
    }

    String customerName() {
        return customerName;
    }

    String remarks() {
        return remarks;
    }

    Instant issuedAt() {
        return issuedAt;
    }
}
