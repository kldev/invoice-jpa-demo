package demo.invoices.domain;

import demo.invoices.domain.validation.BoundValidator;
import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Reguły płatności: kontekst = faktura, wartość = płatność. Każda reguła to mała klasa bez stanu, a nazwa to zdanie
 * przepisu: co + warunek + {@code Validator}. Składa je tylko {@link InvoiceFactory}.
 */
public final class PaymentRules {

    private PaymentRules() {}

    /** Kwota płatności jest dodatnia. */
    public static final class AmountPositiveValidator extends BoundValidator<Invoice, Payment> {
        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (payment.amount().signum() > 0) {
                return payment;
            }
            throw new ValidationException("Kwota płatności musi być większa od zera (podano " + payment.amount() + ").");
        }
    }

    /**
     * Kwota w pełnych groszach: najwyżej dwa miejsca po przecinku (zera na końcu się nie liczą, 10.100 to 10,10).
     * Bez tej reguły baza zaokrągliłaby kwotę przy zapisie: 10.005 po cichu do 10,01, a 0.001 do 0,00.
     */
    public static final class AmountInWholeGroszeValidator extends BoundValidator<Invoice, Payment> {
        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (payment.amount().stripTrailingZeros().scale() <= 2) {
                return payment;
            }
            throw new ValidationException(
                    "Kwota płatności musi być w pełnych groszach (podano " + payment.amount().toPlainString() + ").");
        }
    }

    /** Płatność nie może być wcześniejsza niż wystawienie faktury. */
    public static final class NotBeforeIssueValidator extends BoundValidator<Invoice, Payment> {
        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (!payment.paidAt().isBefore(invoice.issuedAt())) {
                return payment;
            }
            throw new ValidationException(
                    "Płatność z " + payment.paidAt() + " jest wcześniejsza niż wystawienie " + invoice.number() + ".");
        }
    }

    /** Płatność przelewem albo kartą - bez dodatkowych warunków. */
    public static final class NonCashValidator extends BoundValidator<Invoice, Payment> {
        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (payment.method() != PaymentMethod.CASH) {
                return payment;
            }
            throw new ValidationException("Płatność gotówką wymaga osobnej reguły.");
        }
    }

    /**
     * Gotówka tylko dla transakcji do limitu brutto (w Polsce dla firm 15 000 zł - powyżej płatność przez rachunek).
     * Uproszczenie do przykładu, nie porada podatkowa: transakcją jest tu jedna faktura.
     */
    public static final class CashUpToLimitValidator extends BoundValidator<Invoice, Payment> {

        private final BigDecimal limit;

        public CashUpToLimitValidator(BigDecimal limit) {
            this.limit = Objects.requireNonNull(limit);
        }

        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (payment.method() == PaymentMethod.CASH && invoice.grossTotal().compareTo(limit) <= 0) {
                return payment;
            }
            throw new ValidationException("Gotówką można zapłacić tylko fakturę do " + limit + " brutto, a "
                    + invoice.number() + " ma " + invoice.grossTotal() + " - wymagany przelew albo karta.");
        }
    }

    /** Płatność nie przekracza salda faktury. */
    public static final class NotAboveBalanceValidator extends BoundValidator<Invoice, Payment> {
        @Override
        public Payment validate(Invoice invoice, Payment payment) {
            if (payment.amount().compareTo(invoice.balance()) <= 0) {
                return payment;
            }
            throw new ValidationException("Płatność " + payment.amount() + " przekracza saldo " + invoice.number()
                    + ": " + invoice.balance() + ".");
        }
    }
}
