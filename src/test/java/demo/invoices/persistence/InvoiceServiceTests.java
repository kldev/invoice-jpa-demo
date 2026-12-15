package demo.invoices.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import demo.invoices.TestcontainersConfiguration;
import demo.invoices.application.InvoiceService;
import demo.invoices.application.InvoiceSummary;
import demo.invoices.domain.InvoiceLine;
import demo.invoices.domain.PaymentMethod;
import demo.invoices.domain.validation.ValidationException;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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

    private static List<InvoiceLine> lines(int count) {
        return java.util.stream.IntStream.rangeClosed(1, count)
                .mapToObj(i -> new InvoiceLine("Pozycja " + i, BigDecimal.ONE, new BigDecimal("100.00"), new BigDecimal("23")))
                .toList();
    }

    private static long sequenceOf(String number) {
        return Long.parseLong(number.substring(number.lastIndexOf('/') + 1));
    }

    @Test
    void createdInvoiceIsNumberedSavedAndReadBackTheSame() {
        var created = counted(() -> service.create("Nowy Klient", "Termin 14 dni", lines(40)));

        // licznik + nagłówek + nextval sekwencji pozycji + jedna paczka INSERT pozycji
        assertThat(created.statements()).isEqualTo(4);
        assertThat(created.value().number()).matches("FV/\\d{4}/\\d{5}");
        assertThat(created.value().lineCount()).isEqualTo(40);
        assertThat(created.value().grossTotal()).isEqualByComparingTo("4920.00");
        assertThat(service.summary(created.value().invoiceId()).orElseThrow()).isEqualTo(created.value());
    }

    @Test
    void numbersAreConsecutiveAndARefusedInvoiceDoesNotUseANumber() {
        var first = service.create("Klient A", null, lines(1));
        var badLine = new InvoiceLine("Zła stawka", BigDecimal.ONE, BigDecimal.TEN, new BigDecimal("7"));

        assertThatThrownBy(() -> service.create("Klient B", null, List.of(badLine))).isInstanceOf(ValidationException.class);
        var second = service.create("Klient C", null, lines(1));

        assertThat(sequenceOf(second.number())).isEqualTo(sequenceOf(first.number()) + 1);
    }

    @Test
    void concurrentInvoicesGetDifferentConsecutiveNumbers() throws Exception {
        try (var pool = Executors.newFixedThreadPool(4)) {
            var start = new CountDownLatch(1);
            Callable<String> create = () -> {
                start.await();
                return service.create("Równolegle", null, lines(3)).number();
            };
            var futures = new ArrayList<java.util.concurrent.Future<String>>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(create));
            }
            start.countDown();
            var numbers = new ArrayList<Long>();
            for (var f : futures) {
                numbers.add(sequenceOf(f.get()));
            }

            numbers.sort(null);
            assertThat(numbers).doesNotHaveDuplicates();
            assertThat(numbers.getLast() - numbers.getFirst()).isEqualTo(3);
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
