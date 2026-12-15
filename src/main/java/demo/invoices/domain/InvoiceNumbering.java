package demo.invoices.domain;

/**
 * Port numeracji faktur: kolejne numery w roku, bez dziur. Implementacja musi oddać numer, gdy transakcja się wycofa
 * (np. reguła odrzuci fakturę), i wydać różne numery równoległym transakcjom.
 */
public interface InvoiceNumbering {

    long next(int year);

    /** FV/2026/01001 - pięć cyfr numeru w roku. */
    static String format(int year, long sequence) {
        return "FV/%d/%05d".formatted(year, sequence);
    }
}
