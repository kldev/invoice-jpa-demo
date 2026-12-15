package demo.invoices.web;

import demo.invoices.application.InvoiceService;
import demo.invoices.application.InvoiceSummary;
import demo.invoices.domain.InvoiceLine;
import demo.invoices.domain.PaymentMethod;
import demo.invoices.domain.validation.ValidationException;
import java.math.BigDecimal;
import java.net.URI;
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

    @PostMapping
    ResponseEntity<?> create(@RequestBody CreateInvoiceRequest request) {
        if (request.customerName() == null || request.lines() == null) {
            return problem(HttpStatus.BAD_REQUEST, "Podaj nabywcę (customerName) i pozycje (lines).");
        }
        if (request.lines().stream().anyMatch(CreateInvoiceRequest.Line::incomplete)) {
            return problem(
                    HttpStatus.BAD_REQUEST, "Każda pozycja potrzebuje description, quantity, unitNetPrice i vatRate.");
        }
        var lines = request.lines().stream().map(CreateInvoiceRequest.Line::toDomain).toList();
        var created = service.create(request.customerName(), request.remarks(), lines);
        return ResponseEntity.created(URI.create("/invoices/" + created.invoiceId())).body(created);
    }

    record CreateInvoiceRequest(String customerName, String remarks, List<Line> lines) {

        record Line(String description, BigDecimal quantity, BigDecimal unitNetPrice, BigDecimal vatRate) {

            boolean incomplete() {
                return description == null || quantity == null || unitNetPrice == null || vatRate == null;
            }

            InvoiceLine toDomain() {
                return new InvoiceLine(description, quantity, unitNetPrice, vatRate);
            }
        }
    }

    @PostMapping("/{id}/payments")
    ResponseEntity<?> registerPayment(@PathVariable long id, @RequestBody PaymentRequest request) {
        if (request.amount() == null) {
            return problem(HttpStatus.BAD_REQUEST, "Podaj kwotę płatności.");
        }
        var method = request.method() == null || request.method().isBlank()
                ? PaymentMethod.TRANSFER
                : PaymentMethod.fromLabel(request.method());
        return service.registerPayment(id, request.amount(), method)
                .<ResponseEntity<?>>map(invoice -> ResponseEntity.status(HttpStatus.CREATED).body(invoice))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    record PaymentRequest(BigDecimal amount, String method) {}

    /** Reguła biznesowa odrzuciła płatność: żądanie poprawne, ale nie do wykonania dla tej faktury. */
    @ExceptionHandler(ValidationException.class)
    ResponseEntity<ProblemDetail> ruleViolated(ValidationException ex) {
        return problem(HttpStatus.UNPROCESSABLE_CONTENT, ex.getMessage());
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ProblemDetail> badRequest(IllegalArgumentException ex) {
        return problem(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
        return ResponseEntity.of(ProblemDetail.forStatusAndDetail(status, detail)).build();
    }
}
