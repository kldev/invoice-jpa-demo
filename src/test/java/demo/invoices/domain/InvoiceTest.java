package demo.invoices.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Reguły agregatu bez bazy i bez Springa. */
class InvoiceTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");

    // 2 × 100,00 netto + 23% = 246,00; 1 × 50,00 + 8% = 54,00; korekta -20,00; zapłacono 100,00 → saldo 180,00
    private static Invoice invoice() {
        return Invoice.restore(
                1,
                "FV/1",
                "Klient",
                NOW,
                List.of(
                        new InvoiceLine("A", new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("23")),
                        new InvoiceLine("B", new BigDecimal("1"), new BigDecimal("50.00"), new BigDecimal("8"))),
                List.of(new Payment(new BigDecimal("100.00"), "Przelew", NOW)),
                List.of(new Correction("KOR/1", "Rabat", new BigDecimal("-20.00"), NOW)));
    }

    @Test
    void balanceIsGrossPlusCorrectionsMinusPayments() {
        var invoice = invoice();

        assertThat(invoice.grossTotal()).isEqualByComparingTo("280.00");
        assertThat(invoice.paidTotal()).isEqualByComparingTo("100.00");
        assertThat(invoice.balance()).isEqualByComparingTo("180.00");
    }

    @Test
    void grossAmountIsRoundedHalfUp() {
        var line = new InvoiceLine("C", new BigDecimal("1"), new BigDecimal("0.05"), new BigDecimal("50"));

        assertThat(line.grossAmount()).isEqualByComparingTo("0.08"); // 0,075 → 0,08
    }

    @Test
    void paymentUpToBalanceIsRegisteredAndHandedToRepositoryOnce() {
        var invoice = invoice();

        var result = invoice.registerPayment(new BigDecimal("180.00"), "Karta", NOW);

        assertThat(result).isEqualTo(PaymentResult.REGISTERED);
        assertThat(invoice.balance()).isEqualByComparingTo("0.00");
        assertThat(invoice.takeNewPayments()).singleElement().extracting(Payment::method).isEqualTo("Karta");
        assertThat(invoice.takeNewPayments()).isEmpty();
    }

    @Test
    void overpaymentAndNonPositiveAmountChangeNothing() {
        var invoice = invoice();

        assertThat(invoice.registerPayment(new BigDecimal("180.01"), "Przelew", NOW)).isEqualTo(PaymentResult.OVERPAYMENT);
        assertThat(invoice.registerPayment(BigDecimal.ZERO, "Przelew", NOW)).isEqualTo(PaymentResult.INVALID_AMOUNT);
        assertThat(invoice.registerPayment(new BigDecimal("-1"), "Przelew", NOW)).isEqualTo(PaymentResult.INVALID_AMOUNT);
        assertThat(invoice.balance()).isEqualByComparingTo("180.00");
        assertThat(invoice.takeNewPayments()).isEmpty();
    }
}
