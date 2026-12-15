package demo.invoices.persistence;

import demo.invoices.domain.Invoice;
import demo.invoices.domain.InvoiceFactory;
import demo.invoices.domain.InvoiceRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.ToLongFunction;
import java.util.stream.Collectors;
import org.springframework.stereotype.Repository;

/**
 * Jawne ładowanie: jedno zapytanie na tabelę - nagłówki, pozycje, płatności, korekty. Dla jednej faktury i dla
 * strony faktur to zawsze 4 zapytania, bez iloczynu kartezjańskiego i bez N+1. Dzieci nie powtarzają kolumn
 * nagłówka. Encje nie mają asocjacji, więc nie ma leniwego ładowania, które mogłoby to po cichu zmienić.
 */
@Repository
class JpaInvoiceRepository implements InvoiceRepository {

    @PersistenceContext
    private EntityManager em;

    private final InvoiceFactory factory;

    JpaInvoiceRepository(InvoiceFactory factory) {
        this.factory = factory;
    }

    @Override
    public Optional<Invoice> findById(long id) {
        return Optional.ofNullable(em.find(InvoiceEntity.class, id)).map(header -> assemble(List.of(header)).getFirst());
    }

    @Override
    public Optional<Invoice> findByIdForUpdate(long id) {
        // SELECT ... FOR NO KEY UPDATE: równoległa płatność tej samej faktury czeka, aż ta transakcja się skończy,
        // i dopiero wtedy czyta płatności - reguła "nie więcej niż saldo" działa też przy wyścigu.
        return Optional.ofNullable(em.find(InvoiceEntity.class, id, LockModeType.PESSIMISTIC_WRITE))
                .map(header -> assemble(List.of(header)).getFirst());
    }

    @Override
    public List<Invoice> findByIdBetween(long fromId, long toId) {
        var headers = em.createQuery(
                        "select i from InvoiceEntity i where i.id between :fromId and :toId order by i.id",
                        InvoiceEntity.class)
                .setParameter("fromId", fromId)
                .setParameter("toId", toId)
                .getResultList();
        return headers.isEmpty() ? List.of() : assemble(headers);
    }

    @Override
    public void save(Invoice invoice) {
        if (invoice.isNew()) {
            throw new IllegalArgumentException("Nowa faktura - zapisz ją przez add.");
        }
        for (var payment : invoice.takeNewPayments()) {
            em.persist(new InvoicePaymentEntity(invoice.id(), payment));
        }
    }

    @Override
    public Invoice add(Invoice invoice) {
        if (!invoice.isNew()) {
            throw new IllegalArgumentException("Faktura " + invoice.number() + " jest już zapisana.");
        }
        // INSERT nagłówka od razu (IDENTITY), potem pozycje paczką JDBC; flush teraz, żeby błąd bazy
        // (np. duplikat numeru) wyszedł w tej metodzie, a nie przy commicie.
        var header = new InvoiceEntity(invoice.number(), invoice.customerName(), invoice.remarks(), invoice.issuedAt());
        em.persist(header);
        for (var line : invoice.lines()) {
            em.persist(new InvoiceLineEntity(header.id(), line));
        }
        em.flush();
        return factory.restore(
                header.id(),
                header.number(),
                header.customerName(),
                header.remarks(),
                header.issuedAt(),
                invoice.lines(),
                List.of(),
                List.of());
    }

    private List<Invoice> assemble(List<InvoiceEntity> headers) {
        var ids = headers.stream().map(InvoiceEntity::id).toList();
        var lines = children(InvoiceLineEntity.class, ids, InvoiceLineEntity::invoiceId, InvoiceLineEntity::toDomain);
        var payments = children(InvoicePaymentEntity.class, ids, InvoicePaymentEntity::invoiceId, InvoicePaymentEntity::toDomain);
        var corrections = children(
                InvoiceCorrectionEntity.class, ids, InvoiceCorrectionEntity::invoiceId, InvoiceCorrectionEntity::toDomain);
        return headers.stream()
                .map(h -> factory.restore(
                        h.id(),
                        h.number(),
                        h.customerName(),
                        h.remarks(),
                        h.issuedAt(),
                        lines.getOrDefault(h.id(), List.of()),
                        payments.getOrDefault(h.id(), List.of()),
                        corrections.getOrDefault(h.id(), List.of())))
                .toList();
    }

    /** Dzieci wszystkich podanych faktur jednym zapytaniem, pogrupowane po fakturze w kolejności id. */
    private <E, D> Map<Long, List<D>> children(
            Class<E> entity, List<Long> invoiceIds, ToLongFunction<E> invoiceId, Function<E, D> toDomain) {
        var jpql = "select c from " + entity.getSimpleName() + " c where c.invoiceId in :ids order by c.id";
        return em.createQuery(jpql, entity)
                .setParameter("ids", invoiceIds)
                .getResultStream()
                .collect(Collectors.groupingBy(
                        invoiceId::applyAsLong, Collectors.mapping(toDomain, Collectors.toList())));
    }
}
