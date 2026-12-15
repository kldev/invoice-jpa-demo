<div align="center">

# invoice-jpa-demo

**Agregat faktury w Spring Boot i JPA bez leniwego ładowania, bez iloczynu kartezjańskiego i bez N+1.**
Faktura z pozycjami, płatnościami i korektami ładowana w całości w stałej liczbie zapytań. Wystawianie z numeracją
`FV/rok/numer` bez dziur i duplikatów. Pozycje i płatności przechodzą przez reguły złożone z małych walidatorów,
a reguła salda trzyma także przy dwóch płatnościach naraz.

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![Hibernate 7.4](https://img.shields.io/badge/Hibernate-7.4-59666C?logo=hibernate&logoColor=white)
![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white)
![Testcontainers](https://img.shields.io/badge/Testcontainers-2-2496ED?logo=docker&logoColor=white)
![License MIT](https://img.shields.io/badge/license-MIT-blue)

</div>

---

## Dlaczego to jest ciekawe

- **Jedna faktura i strona 50 faktur to zawsze 4 zapytania.** Nagłówki, pozycje, płatności i korekty, każda tabela
  jednym `WHERE invoice_id IN (...)`. Pilnuje tego test (`InvoiceServiceTests`, Hibernate Statistics).
- **Encje JPA nie mają asocjacji.** `invoice_id` to zwykła kolumna (pole `invoiceId`), a nie `@OneToMany` ani `@ManyToOne`. Nic się nie
  doczytuje w ukryciu przy wywołaniu gettera i nie ma `LazyInitializationException`.
- **Domena to czysta Java.** `Invoice`, `InvoiceLine`, `Payment` i `Correction` nie znają JPA ani Springa.
  Ich reguły testuje `InvoiceTest` bez bazy.
- **Równoległe płatności nie przekroczą salda.** Zapis ładuje fakturę z `PESSIMISTIC_WRITE`
  (`SELECT ... FOR NO KEY UPDATE`). Test puszcza dwie płatności po 60% salda naraz i oczekuje jednej przyjętej i
  jednej odrzuconej. Bez blokady obie przechodzą i test pada (sprawdzone). Szczegóły w
  [Blokada przy płatności](#blokada-przy-płatności).
- **Numeracja bez dziur i duplikatów.** Licznik w tabeli, wiersz na rok, podbijany jednym
  `INSERT ... ON CONFLICT DO UPDATE ... RETURNING`. Odrzucona faktura wycofuje też licznik, równoległe wystawienia
  dostają kolejne numery. Pilnują tego testy (`InvoiceServiceTests`).
- **Nowa faktura z 40 pozycjami to 4 zapytania.** Licznik, nagłówek, jedno `nextval` na 50 id i jedna paczka JDBC
  z pozycjami (sekwencja z krokiem 50, `jdbc.batch_size`). Z `IDENTITY` byłoby 40 osobnych `INSERT`.
- **Reguły pozycji i płatności to złożone walidatory z kontekstem.** `BoundValidator<Invoice, InvoiceLine>` i `BoundValidator<Invoice, Payment>` z `bind`, `and` i `or`;
  jedno miejsce (`InvoiceFactory`) składa przepis, a faktura tylko go stosuje. Opis wzorca niżej.
- **Dzieci nie powtarzają kolumn nagłówka.** Przy `JOIN FETCH` uwagi faktury (ok. 900 znaków) wracałyby z każdym
  wierszem dziecka. Tu nagłówek jest czytany raz.

### Dla porównania: typowe mapowanie

Ta sama faktura (40 pozycji, 12 płatności, 3 korekty) zmierzona w tym samym środowisku na mapowaniu z `@OneToMany`:

| Sposób | Zapytania | Wynik |
|---|---|---|
| `JOIN FETCH` trzech kolekcji `List` | – | `MultipleBagFetchException` |
| `JOIN FETCH` trzech kolekcji `Set` | 1 | 1 440 wierszy na fakturę; 50 faktur: 72 000 wierszy, 229–460 ms |
| domyślne `LAZY` na liście 50 faktur | 151 | N+1 |
| **ten projekt**, strona 50 faktur | **4** | **5–8 ms** |

## Architektura

```mermaid
flowchart TB
    client["🧑‍💻 klient HTTP"]
    subgraph app["Spring Boot · port 7300"]
        web["web/<br/>InvoiceController"]
        application["application/<br/>InvoiceService · transakcje"]
        domain["domain/<br/>Invoice · reguły · port InvoiceRepository"]
        persistence["persistence/<br/>JpaInvoiceRepository · encje bez asocjacji"]
    end
    db[("PostgreSQL 18<br/>schemat billing · port 7433")]
    client -->|"JSON"| web --> application
    application --> domain
    persistence -.->|"implementuje port"| domain
    application --> persistence
    persistence -->|"4 × SELECT ... IN · INSERT"| db
    classDef proc fill:#eef4ff,stroke:#1e4f91,color:#0b1f3a
    class web,application,domain,persistence proc
```

Zależności idą do domeny. `persistence/` implementuje `InvoiceRepository` z domeny, a domena nie importuje nic z JPA
ani ze Springa. Spring otwiera transakcję w serwisie. `open-in-view` jest wyłączone, więc poza nim nie ma SQL.

### Rejestracja płatności

```mermaid
sequenceDiagram
    autonumber
    actor C as Klient
    participant S as InvoiceService
    participant R as JpaInvoiceRepository
    participant I as Invoice
    participant DB as PostgreSQL
    C->>S: POST /invoices/42/payments
    S->>R: findByIdForUpdate 42
    R->>DB: SELECT faktura FOR NO KEY UPDATE
    Note over R,DB: druga płatność tej faktury czeka tutaj
    R->>DB: SELECT pozycje · płatności · korekty
    R-->>S: Invoice w całości
    S->>I: registerPayment
    alt reguła odrzuca
        I-->>S: ValidationException
        S-->>C: 422 z komunikatem reguły · rollback
    else wszystkie reguły przechodzą
        I-->>S: płatność dopisana
        S->>R: save
        R->>DB: INSERT płatność
        S-->>C: 201 z nowym saldem
    end
```

### Blokada przy płatności

Blokada **nie jest domyślna w JPA**. `em.find` i zapytania JPQL domyślnie niczego nie blokują (`LockModeType.NONE`),
a blokada optymistyczna działa tylko dla encji z `@Version` i tylko przy `UPDATE` tej encji. Płatność to `INSERT` do
innej tabeli, więc bez jawnej blokady dwie równoległe płatności widzą to samo saldo i obie przechodzą.

Blokada jest ustawiona w jednym miejscu, w `JpaInvoiceRepository.findByIdForUpdate`:

```java
em.find(InvoiceEntity.class, id, LockModeType.PESSIMISTIC_WRITE)
```

Hibernate tłumaczy `PESSIMISTIC_WRITE` na SQL bazy. Na PostgreSQL to (z logu `org.hibernate.SQL`):

```sql
select ie1_0.id, ie1_0.customer_name, ie1_0.issued_at, ie1_0.number
from billing.invoices ie1_0
where ie1_0.id = ?
for no key update of ie1_0
```

`FOR NO KEY UPDATE` to łagodniejsza odmiana `FOR UPDATE`: druga transakcja, która chce zablokować tę samą fakturę,
czeka, ale wstawianie wierszy z kluczem obcym do faktury nie jest blokowane. Na SQL Serverze ten sam `LockModeType`
dałby `WITH (UPDLOCK, HOLDLOCK, ROWLOCK)`.

- **Tylko zapis.** Blokadę bierze `InvoiceService.registerPayment` (przez `findByIdForUpdate`). Odczyty (`findById`,
  `findByIdBetween`) nie blokują.
- **Do końca transakcji.** Blokada trwa przez całą transakcję `@Transactional` serwisu: wczytanie płatności, reguły
  i `INSERT`. Druga płatność czyta płatności dopiero po zatwierdzeniu pierwszej, więc widzi nowe saldo.
- **Alternatywa: blokada optymistyczna.** `@Version` na `InvoiceEntity` i `LockModeType.OPTIMISTIC_FORCE_INCREMENT`
  (podbicie wersji faktury przy każdej płatności). Druga płatność nie czeka, tylko kończy się konfliktem, który trzeba
  ponowić albo zwrócić klientowi jako 409. Przy płatnościach jednej faktury blokada pesymistyczna jest prostsza.

### Ładowanie strony faktur

```mermaid
flowchart LR
    h["SELECT faktury<br/>WHERE id BETWEEN"] --> ids["lista id"]
    ids --> l["SELECT pozycje<br/>WHERE invoice_id IN"]
    ids --> p["SELECT płatności<br/>WHERE invoice_id IN"]
    ids --> k["SELECT korekty<br/>WHERE invoice_id IN"]
    l --> a["Invoice.restore<br/>dla każdej faktury"]
    p --> a
    k --> a
    classDef proc fill:#eef4ff,stroke:#1e4f91,color:#0b1f3a
    class a proc
```

## Reguły: walidatory z kontekstem

Walidator to funkcja `T → T`: zwraca tę samą, już poprawną wartość albo rzuca `ValidationException`
(*parse, don't validate*). Reguła, która potrzebuje kontekstu, dziedziczy po `BoundValidator<C, T>`:

- `bind(faktura)` zapamiętuje kontekst i zwraca zwykły `Validator<Payment>` (albo `Validator<InvoiceLine>`);
- `and(next)` uruchamia obie reguły po kolei, druga dostaje wynik pierwszej; pierwsze odrzucenie przerywa;
- `or(other)` uruchamia drugą tylko wtedy, gdy pierwsza rzuci `ValidationException` (innych wyjątków nie łapie);
- złożenia same są `BoundValidator`, więc jedno `validate` na korzeniu przechodzi przez całe drzewo.

| Reguła (`PaymentRules`) | Przepis |
|---|---|
| `AmountPositiveValidator` | kwota płatności jest dodatnia |
| `AmountInWholeGroszeValidator` | kwota w pełnych groszach; bez tej reguły baza zaokrągliłaby `0.001` do `0,00` (500 z `CHECK`), a `10.005` po cichu do `10,01` |
| `NotBeforeIssueValidator` | płatność nie jest wcześniejsza niż wystawienie faktury |
| `NonCashValidator` | przelew albo karta |
| `CashUpToLimitValidator` | gotówka tylko dla faktury do limitu brutto (`invoices.cash-limit`, domyślnie 15 000,00) |
| `NotAboveBalanceValidator` | płatność nie przekracza salda |

| Reguła (`LineRules`) | Przepis |
|---|---|
| `LineLimitValidator` | najwyżej `invoices.max-lines` pozycji (domyślnie 200); korzysta z kontekstu: liczy pozycje już dodane |
| `DescriptionRequiredValidator` | opis podany, najwyżej 500 znaków |
| `QuantityPositiveValidator` | ilość dodatnia, najwyżej 3 miejsca po przecinku (`numeric(18,3)`) |
| `UnitNetPriceInWholeGroszeValidator` | cena netto dodatnia, w pełnych groszach (`numeric(18,2)`) |
| `VatRateAllowedValidator` | stawka z `invoices.vat-rates` (domyślnie 23, 8, 5, 0); `23` i `23.00` to ta sama stawka |

Reguły precyzji pilnują, żeby baza niczego po cichu nie zaokrągliła. `InvoiceFactory` to jedyne miejsce, które zna
cały przepis:

```java
lineRule = new LineLimitValidator(maxLines)
        .and(new DescriptionRequiredValidator())
        .and(new QuantityPositiveValidator())
        .and(new UnitNetPriceInWholeGroszeValidator())
        .and(new VatRateAllowedValidator(vatRates));

paymentRule = new AmountPositiveValidator()
        .and(new AmountInWholeGroszeValidator())
        .and(new NotBeforeIssueValidator())
        .and(new NonCashValidator().or(new CashUpToLimitValidator(cashLimit)))
        .and(new NotAboveBalanceValidator());
```

Fabryka tworzy nową fakturę (`create`) albo odtwarza zapisaną (`restore`), a `Invoice` w konstruktorze wiąże obie
reguły ze sobą (`bind(this)`). `addLine` i `registerPayment` dopisują wynik walidacji, a nie surowe wejście. Odrzucona
pozycja albo płatność nie zmienia faktury, serwis wycofuje transakcję, a API zwraca 422 z komunikatem reguły. Nowy
przepis to nowa klasa w `LineRules` albo `PaymentRules` i jedna linia w fabryce; `Invoice` się nie zmienia. Testy pilnują kolejności: odwrócone `and` wywraca trzy z nich.

> Limit gotówki to uproszczenie do przykładu, nie porada podatkowa: transakcją jest tu jedna faktura.

## Wystawianie faktury i numeracja

`POST /invoices` w jednej transakcji:

1. **Numer.** `JpaInvoiceNumbering` podbija licznik roku jednym zapytaniem:

   ```sql
   insert into billing.invoice_numbering (year, last_number) values (:year, 1)
   on conflict (year) do update set last_number = billing.invoice_numbering.last_number + 1
   returning last_number
   ```

   Rok liczony w strefie `Europe/Warsaw`, numer `FV/2026/01001`. `UPDATE` blokuje wiersz licznika do końca
   transakcji: równoległe wystawienia w tym samym roku czekają na siebie i dostają kolejne numery.
2. **Agregat.** `InvoiceFactory.create` sprawdza nabywcę i przepuszcza każdą pozycję przez `lineRule`. Faktura bez
   pozycji nie powstaje.
3. **Zapis.** `JpaInvoiceRepository.add`: `INSERT` nagłówka (id z `IDENTITY`), potem pozycje paczką JDBC. Id pozycji
   bierze z sekwencji `billing.invoice_lines_id_seq` z krokiem 50 (optymalizator `pooled`). Hibernate nie umie
   wstawiać paczkami encji z `IDENTITY`, bo po każdym `INSERT` musi odczytać id.
4. **Odpowiedź.** 201, `Location: /invoices/{id}` i saldo nowej faktury.

Gdy reguła odrzuci fakturę, wycofuje się cała transakcja, razem z licznikiem, więc numer nie przepada. Sekwencja
PostgreSQL byłaby szybsza, ale nie cofa się przy rollbacku i zostawia dziury w numeracji. Testy sprawdzają kolejne
numery po odrzuconej fakturze i cztery wystawienia naraz.

## API

| Żądanie | Odpowiedź |
|---|---|
| `GET /invoices/{id}` | saldo faktury, 404 dla nieznanej |
| `GET /invoices?fromId=1&toId=50` | strona faktur, najwyżej 200 (400 powyżej) |
| `POST /invoices` `{"customerName": "Klient", "remarks": "…", "lines": [{"description": "Wdrożenie", "quantity": 2, "unitNetPrice": 100.00, "vatRate": 23}]}` | 201 z `Location`; 400 bez nabywcy, pozycji albo pola pozycji; 422, gdy odrzuci reguła |
| `POST /invoices/{id}/payments` `{"amount": 100.00, "method": "Karta"}` | 201; 400 bez kwoty albo z nieznaną metodą; 422, gdy odrzuci reguła; 404 |

## Struktura

| Katalog | Co jest w środku |
|---|---|
| `src/main/java/demo/invoices/domain/` | agregat `Invoice`, `InvoiceFactory` (składa reguły), `LineRules`, `PaymentRules`, wartości `InvoiceLine`, `Payment`, `PaymentMethod`, `Correction`, porty `InvoiceRepository` i `InvoiceNumbering` |
| `src/main/java/demo/invoices/domain/validation/` | `Validator`, `BoundValidator` (`bind`, `and`, `or`), `ValidationException` |
| `src/main/java/demo/invoices/persistence/` | encje `*Entity` bez asocjacji, `JpaInvoiceRepository`, `JpaInvoiceNumbering` (licznik numerów) |
| `src/main/java/demo/invoices/application/` | `InvoiceService` (transakcje, limit strony), `InvoiceSummary` |
| `src/main/java/demo/invoices/web/` | `InvoiceController`, błędy jako `ProblemDetail` |
| `db/init/` | schemat `billing` (tabele i kolumny w snake_case) i dane demo; używane przez `docker-compose.yml` i przez Testcontainers |

## Stack

| Obszar | Wybór |
|---|---|
| Język | Java 25 |
| Framework | Spring Boot 4.2 (Web MVC, Data JPA) |
| ORM | Hibernate 7.4, bez asocjacji między encjami; nazwy kolumn z domyślnej strategii Springa (`unitNetPrice` → `unit_net_price`), `ddl-auto: validate` |
| Baza | PostgreSQL 18.7 (`postgres:18.7-alpine`) |
| Testy | JUnit 5, AssertJ, Testcontainers |
| Build | Maven Wrapper |

## Uruchomienie

Wymagane: JDK 25 i Docker.

```bash
docker compose up -d --wait          # PostgreSQL na 127.0.0.1:7433, schemat i dane z db/init/
./mvnw spring-boot:run               # http://localhost:7300

curl localhost:7300/invoices/1
curl -X POST localhost:7300/invoices -H 'Content-Type: application/json' \
  -d '{"customerName": "Nowy Klient", "lines": [{"description": "Wdrożenie", "quantity": 2, "unitNetPrice": 100.00, "vatRate": 23}]}'
curl "localhost:7300/invoices?fromId=1&toId=50"
curl -X POST localhost:7300/invoices/1/payments -H 'Content-Type: application/json' -d '{"amount": 100.00}'
```

Skrypty z `db/init/` uruchamiają się tylko na pustym wolumenie. Żeby zacząć od nowa:
`docker compose down -v && docker compose up -d --wait`.

## Dane demo

1 000 faktur, każda z 40 pozycjami, 12 płatnościami po 1 000,00 i 3 korektami. Uwagi na fakturze mają ok. 900 znaków,
opis pozycji ok. 180, powód korekty ok. 300. Faktura `FV/2026/00001`: brutto 51 540,00, zapłacono 12 000,00,
saldo 39 540,00. Licznik numeracji na 2026 stoi na 1000, więc pierwsza wystawiona faktura to `FV/2026/01001`.

## Testy

```bash
./mvnw test
```

40 testów: 6 kombinatorów `BoundValidator`, 11 reguł płatności i 7 reguł wystawiania bez bazy, 10 przypadków użycia na
PostgreSQL w Testcontainers (liczba zapytań, płatności, wyścig dwóch płatności, numeracja po odrzuceniu, cztery
wystawienia naraz), 6 testów HTTP. Testcontainers ładuje te same skrypty `db/init/` co compose.

## Pomiar

Lokalnie, bez sieci między aplikacją a bazą, Ryzen 7 9700X. Mediana z 15–25 wywołań po rozgrzewce, trzy serie:

| | Zapytania | Czas |
|---|---|---|
| jedna faktura | 4 | 1,0–1,8 ms |
| strona 50 faktur | 4 | 4,8–7,9 ms |
| wystawienie faktury z 40 pozycjami | 4 | nie mierzone |

## Licencja

[MIT](LICENSE) - invoice-jpa-demo contributors.
