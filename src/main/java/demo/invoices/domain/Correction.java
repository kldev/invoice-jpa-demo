package demo.invoices.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/** Korekta faktury: zmiana kwoty brutto (zwykle ujemna). */
public record Correction(String number, String reason, BigDecimal grossDelta, Instant issuedAt) {

    public Correction {
        Objects.requireNonNull(grossDelta);
    }
}
