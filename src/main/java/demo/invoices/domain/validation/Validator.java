package demo.invoices.domain.validation;

/**
 * Reguła jako funkcja: zwraca tę samą, już poprawną wartość albo rzuca {@link ValidationException}. Wynik walidacji
 * jest więc dowodem poprawności (parse, don't validate), a reguły składa się jak funkcje.
 */
@FunctionalInterface
public interface Validator<T> {

    T validate(T value);
}
