<div align="center">

# invoice-jpa-demo

**Agregat faktury w Spring Boot i JPA bez leniwego ładowania, bez iloczynu kartezjańskiego i bez N+1.**
Faktura z pozycjami, płatnościami i korektami ładowana w całości w stałej liczbie zapytań. Rejestracja płatności
przez agregat z regułą „nie więcej niż saldo”, która trzyma także przy dwóch płatnościach naraz.

![Java 25](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot 4.2](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![Hibernate 7.4](https://img.shields.io/badge/Hibernate-7.4-59666C?logo=hibernate&logoColor=white)
![PostgreSQL 18](https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white)
![Testcontainers](https://img.shields.io/badge/Testcontainers-2-2496ED?logo=docker&logoColor=white)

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
  jednej odrzuconej. Bez blokady obie przechodzą i test pada (sprawdzone).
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
    alt kwota większa niż saldo
        I-->>S: OVERPAYMENT
        S-->>C: 409 z aktualnym saldem
    else kwota poprawna
        I-->>S: REGISTERED
        S->>R: save
        R->>DB: INSERT płatność
        S-->>C: 201 z nowym saldem
    end
```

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

## API

| Żądanie | Odpowiedź |
|---|---|
| `GET /invoices/{id}` | saldo faktury, 404 dla nieznanej |
| `GET /invoices?fromId=1&toId=50` | strona faktur, najwyżej 200 (400 powyżej) |
| `POST /invoices/{id}/payments` `{"amount": 100.00, "method": "Karta"}` | 201, 400 (zła kwota), 409 (nadpłata), 404 |

## Struktura

| Katalog | Co jest w środku |
|---|---|
| `src/main/java/demo/invoices/domain/` | agregat `Invoice`, wartości `InvoiceLine`, `Payment`, `Correction`, port `InvoiceRepository` |
| `src/main/java/demo/invoices/persistence/` | encje `*Entity` bez asocjacji, `JpaInvoiceRepository` |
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
curl "localhost:7300/invoices?fromId=1&toId=50"
curl -X POST localhost:7300/invoices/1/payments -H 'Content-Type: application/json' -d '{"amount": 100.00}'
```

Skrypty z `db/init/` uruchamiają się tylko na pustym wolumenie. Żeby zacząć od nowa:
`docker compose down -v && docker compose up -d --wait`.

## Dane demo

1 000 faktur, każda z 40 pozycjami, 12 płatnościami po 1 000,00 i 3 korektami. Uwagi na fakturze mają ok. 900 znaków,
opis pozycji ok. 180, powód korekty ok. 300. Faktura `FV/2026/00001`: brutto 51 540,00, zapłacono 12 000,00,
saldo 39 540,00.

## Testy

```bash
./mvnw test
```

14 testów: 4 reguły domeny bez bazy, 7 przypadków użycia na PostgreSQL w Testcontainers (liczba zapytań, płatności,
wyścig dwóch płatności), 3 testy HTTP. Testcontainers ładuje te same skrypty `db/init/` co compose.

## Pomiar

Lokalnie, bez sieci między aplikacją a bazą, Ryzen 7 9700X. Mediana z 15–25 wywołań po rozgrzewce, trzy serie:

| | Zapytania | Czas |
|---|---|---|
| jedna faktura | 4 | 1,0–1,8 ms |
| strona 50 faktur | 4 | 4,8–7,9 ms |
