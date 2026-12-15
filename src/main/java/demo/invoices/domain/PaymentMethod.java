package demo.invoices.domain;

import java.util.Arrays;

/** Metoda płatności; {@code label} to wartość zapisywana w bazie i przyjmowana w API. */
public enum PaymentMethod {
    TRANSFER("Przelew"),
    CARD("Karta"),
    CASH("Gotówka");

    private final String label;

    PaymentMethod(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static PaymentMethod fromLabel(String label) {
        return Arrays.stream(values())
                .filter(m -> m.label.equals(label))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "Nieznana metoda płatności: " + label + " (dozwolone: Przelew, Karta, Gotówka)."));
    }
}
