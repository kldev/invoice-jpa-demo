-- Schemat faktur. Uruchamiany przez obraz postgres przy pierwszym starcie (pusty wolumen) i przez Testcontainers.
CREATE SCHEMA billing;

CREATE TABLE billing.invoices (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number        varchar(50)   NOT NULL UNIQUE,
    customer_name varchar(200)  NOT NULL,
    remarks       varchar(2000) NOT NULL,
    issued_at     timestamptz   NOT NULL
);

-- Sekwencja z krokiem 50: aplikacja rezerwuje 50 id jednym nextval i wstawia pozycje paczką JDBC
-- (optymalizator pooled w Hibernate). Zwykła sekwencja, nie IDENTITY: tę Hibernate widzi przy ddl-auto: validate.
CREATE SEQUENCE billing.invoice_lines_id_seq INCREMENT BY 50;

CREATE TABLE billing.invoice_lines (
    id             bigint PRIMARY KEY DEFAULT nextval('billing.invoice_lines_id_seq'),
    invoice_id     bigint        NOT NULL REFERENCES billing.invoices ON DELETE CASCADE,
    description    varchar(500)  NOT NULL,
    quantity       numeric(18,3) NOT NULL CHECK (quantity > 0),
    unit_net_price numeric(18,2) NOT NULL CHECK (unit_net_price > 0),
    vat_rate       numeric(5,2)  NOT NULL
);

CREATE TABLE billing.invoice_payments (
    id         bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id bigint        NOT NULL REFERENCES billing.invoices ON DELETE CASCADE,
    amount     numeric(18,2) NOT NULL CHECK (amount > 0),
    method     varchar(50)   NOT NULL,
    paid_at    timestamptz   NOT NULL
);

CREATE TABLE billing.invoice_corrections (
    id          bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id  bigint        NOT NULL REFERENCES billing.invoices ON DELETE CASCADE,
    number      varchar(50)   NOT NULL,
    reason      varchar(1000) NOT NULL,
    gross_delta numeric(18,2) NOT NULL,
    issued_at   timestamptz   NOT NULL
);

ALTER SEQUENCE billing.invoice_lines_id_seq OWNED BY billing.invoice_lines.id;

-- Numeracja faktur: ostatni wydany numer w roku. Wiersz blokowany przy wystawianiu, więc bez dziur i duplikatów.
CREATE TABLE billing.invoice_numbering (
    year        integer PRIMARY KEY,
    last_number bigint  NOT NULL CHECK (last_number > 0)
);

-- Repozytorium czyta dzieci po fakturze: WHERE invoice_id IN (...).
CREATE INDEX invoice_lines_invoice_id_idx ON billing.invoice_lines (invoice_id);
CREATE INDEX invoice_payments_invoice_id_idx ON billing.invoice_payments (invoice_id);
CREATE INDEX invoice_corrections_invoice_id_idx ON billing.invoice_corrections (invoice_id);
