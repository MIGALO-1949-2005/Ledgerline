package dev.ledgerline.invoicing;

import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.invoicing.InvoiceDtos.InvoiceResponse;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceSummary;
import dev.ledgerline.invoicing.InvoiceDtos.PaymentRequest;
import jakarta.validation.Valid;

@RestController
public class InvoiceController {

	private final InvoiceService service;

	public InvoiceController(InvoiceService service) {
		this.service = service;
	}

	@GetMapping("/api/invoices")
	public List<InvoiceSummary> list() {
		return service.list();
	}

	@GetMapping("/api/invoices/{id}")
	public InvoiceResponse get(@PathVariable Long id) {
		return service.get(id);
	}

	@GetMapping("/api/invoices/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
		InvoiceResponse invoice = service.get(id);
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename(invoice.summary().number() + ".pdf").build().toString())
			.body(InvoicePdf.render(invoice));
	}

	@PostMapping("/api/orders/{orderId}/invoice")
	@ResponseStatus(HttpStatus.CREATED)
	public InvoiceResponse invoiceOrder(@PathVariable Long orderId) {
		return service.invoiceOrder(orderId);
	}

	@PostMapping("/api/invoices/{id}/payments")
	@ResponseStatus(HttpStatus.CREATED)
	public InvoiceResponse pay(@PathVariable Long id, @Valid @RequestBody PaymentRequest request) {
		return service.pay(id, request);
	}

}
