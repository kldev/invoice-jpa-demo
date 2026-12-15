package demo.invoices.web;

import demo.invoices.application.InvoiceService;
import demo.invoices.application.InvoiceSummary;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/invoices")
class InvoiceController {

    private final InvoiceService service;

    InvoiceController(InvoiceService service) {
        this.service = service;
    }

    @GetMapping("/{id}")
    ResponseEntity<InvoiceSummary> get(@PathVariable long id) {
        return ResponseEntity.of(service.summary(id));
    }

    @GetMapping
    List<InvoiceSummary> list(@RequestParam(defaultValue = "1") long fromId, @RequestParam(defaultValue = "50") long toId) {
        return service.list(fromId, toId);
    }

    @PostMapping("/{id}/payments")
    ResponseEntity<?> registerPayment(@PathVariable long id, @RequestBody PaymentRequest request) {
        if (request.amount() == null) {
            return problem(HttpStatus.BAD_REQUEST, "Podaj kwotę płatności.");
        }
        var method = request.method() == null || request.method().isBlank() ? "Przelew" : request.method();
        return service.registerPayment(id, request.amount(), method)
                .<ResponseEntity<?>>map(outcome -> switch (outcome.result()) {
                    case REGISTERED -> ResponseEntity.status(HttpStatus.CREATED).body(outcome.invoice());
                    case INVALID_AMOUNT -> problem(HttpStatus.BAD_REQUEST, "Kwota musi być większa od zera.");
                    case OVERPAYMENT -> problem(
                            HttpStatus.CONFLICT, "Płatność przekracza saldo faktury: " + outcome.invoice().balance());
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    record PaymentRequest(BigDecimal amount, String method) {}

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> badRequest(IllegalArgumentException ex) {
        return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }
}
