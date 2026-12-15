package demo.invoices.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/** Pozycja faktury. Wartość: nie ma własnej tożsamości w domenie. */
public record InvoiceLine(String description, BigDecimal quantity, BigDecimal unitNetPrice, BigDecimal vatRate) {

    public InvoiceLine {
        Objects.requireNonNull(description);
        Objects.requireNonNull(quantity);
        Objects.requireNonNull(unitNetPrice);
        Objects.requireNonNull(vatRate);
    }

    /** Brutto pozycji zaokrąglone do groszy (HALF_UP - jak MidpointRounding.AwayFromZero w .NET). */
    public BigDecimal grossAmount() {
        var vatFactor = BigDecimal.ONE.add(vatRate.movePointLeft(2));
        return quantity.multiply(unitNetPrice).multiply(vatFactor).setScale(2, RoundingMode.HALF_UP);
    }
}
