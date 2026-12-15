package demo.invoices;

import demo.invoices.domain.InvoiceFactory;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class InvoiceJpaDemoApplication {

    public static void main(String[] args) {
        SpringApplication.run(InvoiceJpaDemoApplication.class, args);
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Fabryka faktur z regułami pozycji i płatności; limity i stawki VAT z konfiguracji. */
    @Bean
    InvoiceFactory invoiceFactory(
            @Value("${invoices.cash-limit}") BigDecimal cashLimit,
            @Value("${invoices.vat-rates}") List<BigDecimal> vatRates,
            @Value("${invoices.max-lines}") int maxLines) {
        return new InvoiceFactory(cashLimit, vatRates, maxLines);
    }
}
