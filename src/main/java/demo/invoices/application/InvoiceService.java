package demo.invoices.application;

import demo.invoices.domain.InvoiceFactory;
import demo.invoices.domain.InvoiceLine;
import demo.invoices.domain.InvoiceNumbering;
import demo.invoices.domain.InvoiceRepository;
import demo.invoices.domain.PaymentMethod;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Przypadki użycia. Granica transakcji; reguły biznesowe są w agregacie. */
@Service
public class InvoiceService {

    public static final int MAX_PAGE = 200;

    /** Rok numeracji liczony w strefie wystawcy: faktura z 31 grudnia 23:30 czasu polskiego jest z tego roku. */
    static final ZoneId ISSUER_ZONE = ZoneId.of("Europe/Warsaw");

    private final InvoiceRepository invoices;
    private final InvoiceNumbering numbering;
    private final InvoiceFactory factory;
    private final Clock clock;

    InvoiceService(InvoiceRepository invoices, InvoiceNumbering numbering, InvoiceFactory factory, Clock clock) {
        this.invoices = invoices;
        this.numbering = numbering;
        this.factory = factory;
        this.clock = clock;
    }

    /**
     * Wystawienie faktury: numer z licznika roku, agregat z fabryki (reguły pozycji), zapis. Gdy reguła odrzuci
     * fakturę ({@code ValidationException}), transakcja się wycofuje razem z licznikiem - numer nie przepada.
     */
    @Transactional
    public InvoiceSummary create(String customerName, String remarks, List<InvoiceLine> lines) {
        var issuedAt = clock.instant();
        var year = issuedAt.atZone(ISSUER_ZONE).getYear();
        var number = InvoiceNumbering.format(year, numbering.next(year));
        var invoice = factory.create(number, customerName, remarks, issuedAt, lines);
        return InvoiceSummary.of(invoices.add(invoice));
    }

    @Transactional(readOnly = true)
    public Optional<InvoiceSummary> summary(long id) {
        return invoices.findById(id).map(InvoiceSummary::of);
    }

    @Transactional(readOnly = true)
    public List<InvoiceSummary> list(long fromId, long toId) {
        if (toId < fromId || toId - fromId >= MAX_PAGE) {
            throw new IllegalArgumentException("Zakres od " + fromId + " do " + toId + " - najwyżej " + MAX_PAGE + " faktur.");
        }
        return invoices.findByIdBetween(fromId, toId).stream().map(InvoiceSummary::of).toList();
    }

    /**
     * Płatność przez agregat. Reguła odrzuca ją wyjątkiem {@code ValidationException}; transakcja się wycofuje i nic nie
     * jest zapisane. Faktura jest zablokowana do końca transakcji, więc saldo nie zmieni się w trakcie.
     */
    @Transactional
    public Optional<InvoiceSummary> registerPayment(long id, BigDecimal amount, PaymentMethod method) {
        return invoices.findByIdForUpdate(id).map(invoice -> {
            invoice.registerPayment(amount, method, clock.instant());
            invoices.save(invoice);
            return InvoiceSummary.of(invoice);
        });
    }
}
