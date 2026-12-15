package demo.invoices.domain;

import demo.invoices.domain.validation.BoundValidator;
import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.util.List;

/**
 * Reguły pozycji: kontekst = wystawiana faktura, wartość = pozycja. Kolumny w bazie to numeric(18,3) dla ilości i
 * numeric(18,2) dla ceny - reguły precyzji pilnują, żeby baza niczego po cichu nie zaokrągliła.
 */
public final class LineRules {

    public static final int MAX_DESCRIPTION = 500;

    private LineRules() {}

    /** Opis jest podany i mieści się w kolumnie. */
    public static final class DescriptionRequiredValidator extends BoundValidator<Invoice, InvoiceLine> {
        @Override
        public InvoiceLine validate(Invoice invoice, InvoiceLine line) {
            if (!line.description().isBlank() && line.description().length() <= MAX_DESCRIPTION) {
                return line;
            }
            throw new ValidationException("Opis pozycji jest wymagany i ma najwyżej " + MAX_DESCRIPTION + " znaków.");
        }
    }

    /** Ilość dodatnia, najwyżej trzy miejsca po przecinku. */
    public static final class QuantityPositiveValidator extends BoundValidator<Invoice, InvoiceLine> {
        @Override
        public InvoiceLine validate(Invoice invoice, InvoiceLine line) {
            if (line.quantity().signum() > 0 && line.quantity().stripTrailingZeros().scale() <= 3) {
                return line;
            }
            throw new ValidationException("Ilość pozycji „" + line.description()
                    + "” musi być dodatnia i mieć najwyżej 3 miejsca po przecinku (podano "
                    + line.quantity().toPlainString() + ").");
        }
    }

    /** Cena netto dodatnia, w pełnych groszach. */
    public static final class UnitNetPriceInWholeGroszeValidator extends BoundValidator<Invoice, InvoiceLine> {
        @Override
        public InvoiceLine validate(Invoice invoice, InvoiceLine line) {
            if (line.unitNetPrice().signum() > 0 && line.unitNetPrice().stripTrailingZeros().scale() <= 2) {
                return line;
            }
            throw new ValidationException("Cena netto pozycji „" + line.description()
                    + "” musi być dodatnia i w pełnych groszach (podano " + line.unitNetPrice().toPlainString() + ").");
        }
    }

    /** Stawka VAT z listy dozwolonych (23 i 23.00 to ta sama stawka). */
    public static final class VatRateAllowedValidator extends BoundValidator<Invoice, InvoiceLine> {

        private final List<BigDecimal> allowed;

        public VatRateAllowedValidator(List<BigDecimal> allowed) {
            this.allowed = List.copyOf(allowed);
        }

        @Override
        public InvoiceLine validate(Invoice invoice, InvoiceLine line) {
            if (allowed.stream().anyMatch(rate -> rate.compareTo(line.vatRate()) == 0)) {
                return line;
            }
            throw new ValidationException("Stawka VAT " + line.vatRate().toPlainString() + "% pozycji „"
                    + line.description() + "” nie jest dozwolona (dozwolone: "
                    + allowed.stream().map(BigDecimal::toPlainString).toList() + ").");
        }
    }

    /** Faktura ma najwyżej {@code max} pozycji - reguła korzysta z kontekstu: liczy pozycje już dodane. */
    public static final class LineLimitValidator extends BoundValidator<Invoice, InvoiceLine> {

        private final int max;

        public LineLimitValidator(int max) {
            this.max = max;
        }

        @Override
        public InvoiceLine validate(Invoice invoice, InvoiceLine line) {
            if (invoice.lines().size() < max) {
                return line;
            }
            throw new ValidationException("Faktura " + invoice.number() + " może mieć najwyżej " + max + " pozycji.");
        }
    }
}
