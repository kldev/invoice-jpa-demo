package demo.invoices.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Agregat i reguły płatności z fabryki, bez bazy i bez Springa. Limit gotówki 15 000,00. */
class InvoiceTest {

    private static final Instant ISSUED = Instant.parse("2026-12-01T10:00:00Z");
    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final InvoiceFactory FACTORY =
            new InvoiceFactory(new BigDecimal("15000.00"), List.of(new BigDecimal("23"), new BigDecimal("8")), 200);

    // 2 × 100,00 netto + 23% = 246,00; 1 × 50,00 + 8% = 54,00; korekta -20,00; zapłacono 100,00 → saldo 180,00
    private static Invoice smallInvoice() {
        return FACTORY.restore(
                1,
                "FV/1",
                "Klient",
                "",
                ISSUED,
                List.of(
                        new InvoiceLine("A", new BigDecimal("2"), new BigDecimal("100.00"), new BigDecimal("23")),
                        new InvoiceLine("B", new BigDecimal("1"), new BigDecimal("50.00"), new BigDecimal("8"))),
                List.of(new Payment(new BigDecimal("100.00"), PaymentMethod.TRANSFER, ISSUED)),
                List.of(new Correction("KOR/1", "Rabat", new BigDecimal("-20.00"), ISSUED)));
    }

    // 20 000,00 netto + 23% = 24 600,00 brutto - powyżej limitu gotówki
    private static Invoice largeInvoice() {
        return FACTORY.restore(
                2,
                "FV/2",
                "Klient",
                "",
                ISSUED,
                List.of(new InvoiceLine("C", BigDecimal.ONE, new BigDecimal("20000.00"), new BigDecimal("23"))),
                List.of(),
                List.of());
    }

    @Test
    void balanceIsGrossPlusCorrectionsMinusPayments() {
        var invoice = smallInvoice();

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
        var invoice = smallInvoice();

        invoice.registerPayment(new BigDecimal("180.00"), PaymentMethod.CARD, NOW);

        assertThat(invoice.balance()).isEqualByComparingTo("0.00");
        assertThat(invoice.takeNewPayments()).singleElement().extracting(Payment::method).isEqualTo(PaymentMethod.CARD);
        assertThat(invoice.takeNewPayments()).isEmpty();
    }

    @Test
    void nonPositiveAmountIsRefused() {
        var invoice = smallInvoice();

        assertRefused(invoice, BigDecimal.ZERO, PaymentMethod.TRANSFER, NOW, "większa od zera");
        assertRefused(invoice, new BigDecimal("-1"), PaymentMethod.TRANSFER, NOW, "większa od zera");
    }

    @Test
    void amountBelowOneGroszIsRefused() {
        var invoice = smallInvoice();

        assertRefused(invoice, new BigDecimal("0.001"), PaymentMethod.TRANSFER, NOW, "pełnych groszach");
        assertRefused(invoice, new BigDecimal("10.005"), PaymentMethod.TRANSFER, NOW, "pełnych groszach");
    }

    @Test
    void amountInWholeGroszeIsAcceptedEvenWithTrailingZeros() {
        var invoice = smallInvoice();

        invoice.registerPayment(new BigDecimal("0.01"), PaymentMethod.TRANSFER, NOW);
        invoice.registerPayment(new BigDecimal("10.100"), PaymentMethod.TRANSFER, NOW);

        assertThat(invoice.balance()).isEqualByComparingTo("169.89");
    }

    @Test
    void paymentBeforeTheInvoiceWasIssuedIsRefused() {
        assertRefused(smallInvoice(), BigDecimal.TEN, PaymentMethod.TRANSFER, ISSUED.minusSeconds(1), "wcześniejsza niż wystawienie FV/1");
    }

    @Test
    void overpaymentIsRefused() {
        assertRefused(smallInvoice(), new BigDecimal("180.01"), PaymentMethod.TRANSFER, NOW, "przekracza saldo FV/1: 180.00");
    }

    @Test
    void cashIsAcceptedForAnInvoiceUpToTheLimit() {
        var invoice = smallInvoice();

        invoice.registerPayment(new BigDecimal("50.00"), PaymentMethod.CASH, NOW);

        assertThat(invoice.balance()).isEqualByComparingTo("130.00");
    }

    @Test
    void cashIsRefusedForAnInvoiceAboveTheLimitButATransferIsNot() {
        var invoice = largeInvoice();

        assertRefused(invoice, new BigDecimal("100.00"), PaymentMethod.CASH, NOW, "wymagany przelew albo karta");
        invoice.registerPayment(new BigDecimal("100.00"), PaymentMethod.TRANSFER, NOW);

        assertThat(invoice.paidTotal()).isEqualByComparingTo("100.00");
    }

    @Test
    void rulesRunInTheOrderTheFactoryListsThem() {
        // Gotówka ponad saldo na dużej fakturze łamie dwie reguły. Reguła metody jest przed regułą salda, więc ona mówi.
        var invoice = largeInvoice();

        assertRefused(invoice, new BigDecimal("999999.00"), PaymentMethod.CASH, NOW, "Gotówką można zapłacić");
    }

    private static void assertRefused(Invoice invoice, BigDecimal amount, PaymentMethod method, Instant paidAt, String message) {
        var balanceBefore = invoice.balance();

        assertThatThrownBy(() -> invoice.registerPayment(amount, method, paidAt))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining(message);
        assertThat(invoice.balance()).isEqualByComparingTo(balanceBefore);
        assertThat(invoice.takeNewPayments()).isEmpty();
    }
}
