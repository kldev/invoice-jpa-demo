package demo.invoices.application;

import demo.invoices.domain.InvoiceRepository;
import demo.invoices.domain.PaymentResult;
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

    @Transactional
    public Optional<PaymentOutcome> registerPayment(long id, BigDecimal amount, String method) {
        return invoices.findByIdForUpdate(id).map(invoice -> {
            var result = invoice.registerPayment(amount, method, clock.instant());
            if (result == PaymentResult.REGISTERED) {
                invoices.save(invoice);
            }
            return new PaymentOutcome(result, InvoiceSummary.of(invoice));
        });
    }

    public record PaymentOutcome(PaymentResult result, InvoiceSummary invoice) {}
}
