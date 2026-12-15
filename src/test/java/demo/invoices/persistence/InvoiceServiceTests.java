package demo.invoices.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import demo.invoices.TestcontainersConfiguration;
import demo.invoices.application.InvoiceService;
import demo.invoices.application.InvoiceSummary;
import demo.invoices.domain.PaymentMethod;
import demo.invoices.domain.validation.ValidationException;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Przypadki użycia na prawdziwym PostgreSQL. Dane z db/init: 1 000 faktur po 40 pozycji, 12 płatności po 1000,00 i 3 korekty.
 * Liczba zapytań to kontrakt repozytorium - test pada, gdy ktoś doda asocjację albo zapytanie w pętli.
 */
@Import(TestcontainersConfiguration.class)
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
class InvoiceServiceTests {

    @Autowired
    InvoiceService service;

    @Autowired
    EntityManagerFactory emf;

    @Test
    void oneInvoiceIsFourQueries() {
        var invoice = counted(() -> service.summary(1).orElseThrow());

        assertThat(invoice.statements()).isEqualTo(4); // nagłówek, pozycje, płatności, korekty
        assertThat(invoice.value().lineCount()).isEqualTo(40);
        assertThat(invoice.value().paymentCount()).isEqualTo(12);
        assertThat(invoice.value().correctionCount()).isEqualTo(3);
        assertThat(invoice.value().paidTotal()).isEqualByComparingTo("12000.00");
    }

    @Test
    void pageOfFiftyInvoicesIsStillFourQueries() {
        var page = counted(() -> service.list(1, 50));

        assertThat(page.statements()).isEqualTo(4);
        assertThat(page.value()).hasSize(50).extracting(InvoiceSummary::invoiceId).startsWith(1L, 2L).endsWith(50L);
        assertThat(page.value().getFirst()).isEqualTo(service.summary(1).orElseThrow());
        assertThat(page.value()).allSatisfy(i -> assertThat(i.lineCount()).isEqualTo(40));
    }

    @Test
    void tooLargePageIsRefused() {
        assertThatThrownBy(() -> service.list(1, 1 + InvoiceService.MAX_PAGE)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void paymentIsLoadWithLockPlusOneInsert() {
        var before = service.summary(55).orElseThrow();

        var outcome = counted(() -> service.registerPayment(55, new BigDecimal("250.50"), PaymentMethod.TRANSFER).orElseThrow());

        assertThat(outcome.statements()).isEqualTo(5);
        var after = service.summary(55).orElseThrow();
        assertThat(after.paymentCount()).isEqualTo(before.paymentCount() + 1);
        assertThat(after.balance()).isEqualByComparingTo(before.balance().subtract(new BigDecimal("250.50")));
        assertThat(outcome.value()).isEqualTo(after);
    }

    @Test
    void rejectedPaymentWritesNothing() {
        var before = service.summary(56).orElseThrow();

        var overpayment = before.balance().add(new BigDecimal("0.01"));

        assertThatThrownBy(() -> service.registerPayment(56, overpayment, PaymentMethod.TRANSFER))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("przekracza saldo");
        assertThatThrownBy(() -> service.registerPayment(56, BigDecimal.ZERO, PaymentMethod.TRANSFER))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.registerPayment(56, BigDecimal.TEN, PaymentMethod.CASH))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("wymagany przelew albo karta");
        assertThat(service.summary(56).orElseThrow()).isEqualTo(before);
    }

    @Test
    void concurrentPaymentsCannotTogetherExceedBalance() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (long id = 41; id <= 45; id++) {
                var invoiceId = id;
                var sixtyPercent = service.summary(invoiceId).orElseThrow().balance().multiply(new BigDecimal("0.6"))
                        .setScale(2, java.math.RoundingMode.DOWN);
                var start = new CountDownLatch(1);
                Callable<String> pay = () -> {
                    start.await();
                    try {
                        service.registerPayment(invoiceId, sixtyPercent, PaymentMethod.TRANSFER).orElseThrow();
                        return "przyjęta";
                    } catch (ValidationException refused) {
                        return "odrzucona";
                    }
                };
                var futures = new ArrayList<java.util.concurrent.Future<String>>();
                futures.add(pool.submit(pay));
                futures.add(pool.submit(pay));
                start.countDown();
                var results = new ArrayList<String>();
                for (var f : futures) {
                    results.add(f.get());
                }

                assertThat(results).containsExactlyInAnyOrder("przyjęta", "odrzucona");
                assertThat(service.summary(invoiceId).orElseThrow().balance()).isPositive();
            }
        }
    }

    @Test
    void unknownInvoiceIsEmpty() {
        assertThat(service.summary(999_999)).isEmpty();
        assertThat(service.registerPayment(999_999, BigDecimal.TEN, PaymentMethod.TRANSFER)).isEmpty();
        assertThat(service.list(900_000, 900_010)).isEmpty();
    }

    private <T> Counted<T> counted(Supplier<T> call) {
        var statistics = emf.unwrap(SessionFactory.class).getStatistics();
        long before = statistics.getPrepareStatementCount();
        T value = call.get();
        return new Counted<>(value, statistics.getPrepareStatementCount() - before);
    }

    private record Counted<T>(T value, long statements) {}
}
