package demo.invoices.persistence;

import demo.invoices.domain.InvoiceNumbering;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

/**
 * Licznik w tabeli, wiersz na rok. Jedno zapytanie: pierwszy numer w roku zakłada wiersz, kolejne go podbijają.
 * {@code UPDATE} blokuje wiersz licznika do końca transakcji, więc równoległe wystawienia dostają kolejne numery,
 * a wycofana transakcja oddaje swój numer - bez dziur. Ceną jest to, że wystawienia w danym roku idą po kolei.
 * Sekwencja PostgreSQL byłaby szybsza, ale nie cofa się przy rollbacku (dziury w numeracji).
 */
@Repository
class JpaInvoiceNumbering implements InvoiceNumbering {

    @PersistenceContext
    private EntityManager em;

    @Override
    public long next(int year) {
        var last = em.createNativeQuery(
                        """
                        insert into billing.invoice_numbering (year, last_number) values (:year, 1)
                        on conflict (year) do update set last_number = billing.invoice_numbering.last_number + 1
                        returning last_number""")
                .setParameter("year", year)
                .getSingleResult();
        return ((Number) last).longValue();
    }
}
