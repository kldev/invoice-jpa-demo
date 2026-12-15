package demo.invoices.domain.validation;

import java.util.Objects;

/**
 * Reguła, która potrzebuje kontekstu (np. faktury, do której dodajemy płatność).
 *
 * <ul>
 *   <li>{@link #bind} zapamiętuje kontekst i zwraca zwykły {@link Validator} - częściowe zastosowanie funkcji.
 *   <li>{@link #and} - obie reguły po kolei: najpierw ta, druga dostaje wynik pierwszej.
 *   <li>{@link #or} - najpierw ta; gdy rzuci {@link ValidationException}, decyduje druga. Innych wyjątków nie łapie.
 * </ul>
 *
 * Złożenia same są {@code BoundValidator} (Composite), więc jedno {@code validate} na korzeniu uruchamia całe drzewo.
 */
public abstract class BoundValidator<C, T> {

    public abstract T validate(C context, T value);

    public final Validator<T> bind(C context) {
        Objects.requireNonNull(context);
        return value -> validate(context, value);
    }

    /** Obie reguły, po kolei: najpierw ta, potem {@code next}. */
    public final BoundValidator<C, T> and(BoundValidator<C, T> next) {
        return new Both<>(this, Objects.requireNonNull(next));
    }

    /** Wystarczy jedna: najpierw ta, a gdy odrzuci - {@code other}. */
    public final BoundValidator<C, T> or(BoundValidator<C, T> other) {
        return new Either<>(this, Objects.requireNonNull(other));
    }

    private static final class Both<C, T> extends BoundValidator<C, T> {

        private final BoundValidator<C, T> first;
        private final BoundValidator<C, T> second;

        Both(BoundValidator<C, T> first, BoundValidator<C, T> second) {
            this.first = first;
            this.second = second;
        }

        @Override
        public T validate(C context, T value) {
            return second.validate(context, first.validate(context, value));
        }
    }

    private static final class Either<C, T> extends BoundValidator<C, T> {

        private final BoundValidator<C, T> left;
        private final BoundValidator<C, T> right;

        Either(BoundValidator<C, T> left, BoundValidator<C, T> right) {
            this.left = left;
            this.right = right;
        }

        @Override
        public T validate(C context, T value) {
            try {
                return left.validate(context, value);
            } catch (ValidationException rejected) {
                return right.validate(context, value);
            }
        }
    }
}
