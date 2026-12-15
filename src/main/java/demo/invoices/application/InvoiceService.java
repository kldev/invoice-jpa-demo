package demo.invoices.application;

import demo.invoices.domain.InvoiceRepository;
import demo.invoices.domain.PaymentMethod;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Przypadki użycia. Granica transakcji; reguły biznesowe są w agregacie. */
@Service
public class InvoiceService {

    public static final int MAX_PAGE = 200;

    private final InvoiceRepository invoices;
    private final Clock clock;

    InvoiceService(InvoiceRepository invoices, Clock clock) {
        this.invoices = invoices;
        this.clock = clock;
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
