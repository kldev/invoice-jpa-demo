package demo.invoices.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Wystawienie faktury przez fabrykę: reguły nagłówka i pozycji, bez bazy. Stawki 23, 8, 5, 0; najwyżej 3 pozycje. */
class InvoiceCreationTest {

    private static final Instant NOW = Instant.parse("2026-12-15T10:00:00Z");
    private static final InvoiceFactory FACTORY = new InvoiceFactory(
            new BigDecimal("15000.00"),
            List.of(new BigDecimal("23"), new BigDecimal("8"), new BigDecimal("5"), BigDecimal.ZERO),
            3);

    private static InvoiceLine line(String quantity, String price, String vat) {
        return new InvoiceLine("Wdrożenie", new BigDecimal(quantity), new BigDecimal(price), new BigDecimal(vat));
    }

    private static Invoice create(InvoiceLine... lines) {
        return FACTORY.create("FV/2026/01001", "Klient", null, NOW, List.of(lines));
    }

    @Test
    void newInvoiceHasNoIdAndComputesItsGrossTotal() {
        var invoice = create(line("2", "100.00", "23"), line("1", "50.00", "8"));

        assertThat(invoice.isNew()).isTrue();
        assertThat(invoice.id()).isNull();
        assertThat(invoice.number()).isEqualTo("FV/2026/01001");
        assertThat(invoice.remarks()).isEmpty();
        assertThat(invoice.lines()).hasSize(2);
        assertThat(invoice.grossTotal()).isEqualByComparingTo("300.00");
        assertThat(invoice.balance()).isEqualByComparingTo("300.00");
    }

    @Test
    void invoiceWithoutLinesOrCustomerIsRefused() {
        assertThatThrownBy(() -> create()).isInstanceOf(ValidationException.class).hasMessageContaining("co najmniej jedną");
        assertThatThrownBy(() -> FACTORY.create("FV/1", "  ", null, NOW, List.of(line("1", "1.00", "23"))))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Nazwa nabywcy");
    }

    @Test
    void vatRateMustBeAllowedAndTrailingZerosDoNotMatter() {
        assertThat(create(line("1", "10.00", "23.00")).lines()).hasSize(1);
        assertThatThrownBy(() -> create(line("1", "10.00", "7")))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("Stawka VAT 7%");
    }

    @Test
    void quantityAndPriceMustFitTheColumnsWithoutRounding() {
        assertThatThrownBy(() -> create(line("0", "10.00", "23"))).hasMessageContaining("Ilość pozycji");
        assertThatThrownBy(() -> create(line("0.0001", "10.00", "23"))).hasMessageContaining("Ilość pozycji");
        assertThatThrownBy(() -> create(line("1", "0.001", "23"))).hasMessageContaining("Cena netto");
        assertThatThrownBy(() -> create(line("1", "-5.00", "23"))).hasMessageContaining("Cena netto");
        assertThat(create(line("1.500", "10.10", "23")).grossTotal()).isEqualByComparingTo("18.63");
    }

    @Test
    void descriptionIsRequired() {
        var blank = new InvoiceLine(" ", BigDecimal.ONE, BigDecimal.TEN, new BigDecimal("23"));

        assertThatThrownBy(() -> create(blank)).isInstanceOf(ValidationException.class).hasMessageContaining("Opis pozycji");
    }

    @Test
    void lineLimitUsesTheLinesAlreadyOnTheInvoice() {
        var ok = line("1", "1.00", "23");

        assertThat(create(ok, ok, ok).lines()).hasSize(3);
        assertThatThrownBy(() -> create(ok, ok, ok, ok))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("najwyżej 3 pozycji");
    }

    @Test
    void lineRulesRunInTheOrderTheFactoryListsThem() {
        // Pozycja łamie regułę ilości i stawki VAT. Ilość jest wcześniej w składance, więc ona mówi.
        assertThatThrownBy(() -> create(line("0", "10.00", "7"))).hasMessageStartingWith("Ilość pozycji");
    }
}
