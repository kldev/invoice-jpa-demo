-- Schemat faktur. Uruchamiany przez obraz postgres przy pierwszym starcie (pusty wolumen) i przez Testcontainers.
CREATE SCHEMA billing;

CREATE TABLE billing.invoices (
    id            bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    number        varchar(50)   NOT NULL UNIQUE,
    customer_name varchar(200)  NOT NULL,
    remarks       varchar(2000) NOT NULL,
    issued_at     timestamptz   NOT NULL
);

CREATE TABLE billing.invoice_lines (
    id             bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id     bigint        NOT NULL REFERENCES billing.invoices ON DELETE CASCADE,
    description    varchar(500)  NOT NULL,
    quantity       numeric(18,3) NOT NULL,
    unit_net_price numeric(18,2) NOT NULL,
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

-- Repozytorium czyta dzieci po fakturze: WHERE invoice_id IN (...).
CREATE INDEX invoice_lines_invoice_id_idx ON billing.invoice_lines (invoice_id);
CREATE INDEX invoice_payments_invoice_id_idx ON billing.invoice_payments (invoice_id);
CREATE INDEX invoice_corrections_invoice_id_idx ON billing.invoice_corrections (invoice_id);
