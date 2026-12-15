package demo.invoices.domain;

import java.util.List;
import java.util.Optional;

/**
 * Port repozytorium. Każda metoda ładuje agregaty w całości i w stałej liczbie zapytań, niezależnej od liczby
 * faktur - kod domeny nigdy niczego nie doczytuje.
 */
public interface InvoiceRepository {

    Optional<Invoice> findById(long id);

    /** Jak {@link #findById}, ale z blokadą wiersza faktury do końca transakcji - przed zmianą agregatu. */
    Optional<Invoice> findByIdForUpdate(long id);

    List<Invoice> findByIdBetween(long fromId, long toId);

    /** Zapisuje nowe płatności istniejącej faktury. */
    void save(Invoice invoice);

    /** Zapisuje nową fakturę z pozycjami i zwraca ją odtworzoną z nadanym id. */
    Invoice add(Invoice invoice);
}
