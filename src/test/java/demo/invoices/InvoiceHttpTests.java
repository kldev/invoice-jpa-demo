package demo.invoices;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class InvoiceHttpTests {

    @Value("${local.server.port}")
    int port;

    private RestClient client() {
        return RestClient.create("http://localhost:" + port);
    }

    private ResponseEntity<String> get(String path) {
        return client().get().uri(path).retrieve().onStatus(s -> true, (req, res) -> {}).toEntity(String.class);
    }

    private ResponseEntity<String> pay(long id, String json) {
        return client().post()
                .uri("/invoices/{id}/payments", id)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
                .retrieve()
                .onStatus(s -> true, (req, res) -> {})
                .toEntity(String.class);
    }

    @Test
    void getInvoice() {
        var response = get("/invoices/1");

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).contains("\"number\":\"FV/2026/00001\"", "\"lineCount\":40", "\"paidTotal\":12000.00");
        assertThat(get("/invoices/999999").getStatusCode().value()).isEqualTo(404);
    }

    @Test
    void listAndPageLimit() {
        assertThat(get("/invoices?fromId=1&toId=10").getBody()).contains("FV/2026/00010").doesNotContain("FV/2026/00011");
        assertThat(get("/invoices?fromId=1&toId=1000").getStatusCode().value()).isEqualTo(400);
    }

    private ResponseEntity<String> post(String path, String json) {
        return client().post()
                .uri(path)
                .contentType(MediaType.APPLICATION_JSON)
                .body(json)
                .retrieve()
                .onStatus(s -> true, (req, res) -> {})
                .toEntity(String.class);
    }

    @Test
    void createInvoice() {
        var response = post("/invoices", """
                {"customerName": "Nowy Klient", "remarks": "Termin 14 dni",
                 "lines": [{"description": "Wdrożenie", "quantity": 2, "unitNetPrice": 100.00, "vatRate": 23},
                           {"description": "Szkolenie", "quantity": 1, "unitNetPrice": 50.00, "vatRate": 8}]}""");

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody()).contains("\"lineCount\":2", "\"grossTotal\":300.00", "\"number\":\"FV/");
        var location = response.getHeaders().getLocation();
        assertThat(location).isNotNull();
        assertThat(get(location.getPath()).getBody()).isEqualTo(response.getBody());
    }

    @Test
    void createInvoiceStatuses() {
        assertThat(post("/invoices", "{\"customerName\": \"Klient\"}").getStatusCode().value()).isEqualTo(400);
        assertThat(post("/invoices", """
                {"customerName": "Klient", "lines": [{"description": "X", "quantity": 1}]}""").getStatusCode().value())
                .isEqualTo(400);
        assertThat(post("/invoices", """
                {"customerName": "Klient", "lines": []}""").getStatusCode().value()).isEqualTo(422);
        var badVat = post("/invoices", """
                {"customerName": "Klient", "lines": [{"description": "X", "quantity": 1, "unitNetPrice": 10, "vatRate": 7}]}""");
        assertThat(badVat.getStatusCode().value()).isEqualTo(422);
        assertThat(badVat.getBody()).contains("Stawka VAT 7%");
    }

    @Test
    void paymentBelowOneGroszIsRefusedAndNothingIsSaved() {
        var before = get("/invoices/31").getBody();

        var response = pay(31, "{\"amount\":0.001}");

        assertThat(response.getStatusCode().value()).isEqualTo(422);
        assertThat(response.getBody()).contains("pełnych groszach");
        assertThat(get("/invoices/31").getBody()).isEqualTo(before);
    }

    @Test
    void paymentStatuses() {
        assertThat(pay(30, "{\"amount\":100.00,\"method\":\"Karta\"}").getStatusCode().value()).isEqualTo(201);
        assertThat(pay(30, "{}").getStatusCode().value()).isEqualTo(400);
        assertThat(pay(30, "{\"amount\":1.00,\"method\":\"Bitcoin\"}").getStatusCode().value()).isEqualTo(400);
        assertThat(pay(30, "{\"amount\":0}").getStatusCode().value()).isEqualTo(422);
        assertThat(pay(30, "{\"amount\":99999999.00}").getStatusCode().value()).isEqualTo(422);
        var cash = pay(30, "{\"amount\":10.00,\"method\":\"Gotówka\"}");
        assertThat(cash.getStatusCode().value()).isEqualTo(422);
        assertThat(cash.getBody()).contains("wymagany przelew albo karta");
        assertThat(pay(999999, "{\"amount\":1.00}").getStatusCode().value()).isEqualTo(404);
    }
}
