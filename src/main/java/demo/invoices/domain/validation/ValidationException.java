package demo.invoices.domain.validation;

/** Odrzucenie przez regułę biznesową. Komunikat mówi, który przepis i dla czego został złamany. */
public final class ValidationException extends RuntimeException {

    public ValidationException(String message) {
        super(message);
    }
}
