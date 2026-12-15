package demo.invoices.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

public record Payment(BigDecimal amount, String method, Instant paidAt) {

    public Payment {
        Objects.requireNonNull(amount);
        Objects.requireNonNull(method);
        Objects.requireNonNull(paidAt);
    }
}
