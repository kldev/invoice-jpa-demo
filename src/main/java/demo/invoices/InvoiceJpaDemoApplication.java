package demo.invoices;

import demo.invoices.domain.InvoiceFactory;
import java.math.BigDecimal;
import java.time.Clock;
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

    /** Fabryka faktur z regułami płatności; limit gotówki z konfiguracji. */
    @Bean
    InvoiceFactory invoiceFactory(@Value("${invoices.cash-limit}") BigDecimal cashLimit) {
        return new InvoiceFactory(cashLimit);
    }
}
