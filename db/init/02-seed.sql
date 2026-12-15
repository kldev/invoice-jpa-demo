-- Dane demo: 1 000 faktur, każda z 40 pozycjami, 12 płatnościami po 1 000,00 i 3 korektami.
-- Kolumny tekstowe celowo szerokie (uwagi ok. 900 znaków), jak w prawdziwych dokumentach.
INSERT INTO billing.invoices (number, customer_name, remarks, issued_at)
SELECT 'FV/2026/' || to_char(i, 'FM00000'), 'Klient ' || (1 + i % 97),
       repeat('Uwagi do faktury: warunki płatności, dostawy i gwarancji. ', 15),
       timestamptz '2026-01-01 08:00:00+00' + make_interval(hours => i * 7)
FROM generate_series(1, 1000) AS i;

-- Id pozycji podane wprost (sekwencja ma krok 50), potem sekwencja ustawiona za ostatnim.
INSERT INTO billing.invoice_lines (id, invoice_id, description, quantity, unit_net_price, vat_rate)
SELECT row_number() OVER (ORDER BY inv.id, l), inv.id,
       'Pozycja ' || l || ': ' || repeat('usługa wdrożeniowa i konfiguracja ', 5),
       1 + l % 5, 100 + (l % 20) * 25, CASE l % 10 WHEN 0 THEN 8 ELSE 23 END
FROM billing.invoices AS inv CROSS JOIN generate_series(1, 40) AS l;
SELECT setval('billing.invoice_lines_id_seq', (SELECT max(id) FROM billing.invoice_lines));

INSERT INTO billing.invoice_payments (invoice_id, amount, method, paid_at)
SELECT inv.id, 1000.00, (ARRAY['Przelew', 'Karta', 'Gotówka'])[1 + p % 3], inv.issued_at + make_interval(days => p)
FROM billing.invoices AS inv CROSS JOIN generate_series(1, 12) AS p;

INSERT INTO billing.invoice_corrections (invoice_id, number, reason, gross_delta, issued_at)
SELECT inv.id, 'KOR/' || inv.number || '/' || c, repeat('Korekta ceny po reklamacji klienta. ', 8),
       -100.00 * c, inv.issued_at + make_interval(days => 10 * c)
FROM billing.invoices AS inv CROSS JOIN generate_series(1, 3) AS c;

-- Licznik numeracji zgodny z danymi: ostatni numer w każdym roku.
INSERT INTO billing.invoice_numbering (year, last_number)
SELECT extract(year FROM issued_at AT TIME ZONE 'Europe/Warsaw')::int, count(*)
FROM billing.invoices
GROUP BY 1;
