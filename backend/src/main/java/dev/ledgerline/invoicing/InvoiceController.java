package dev.ledgerline.invoicing;

import java.nio.charset.StandardCharsets;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.Company;
import dev.ledgerline.PageResponse;
import dev.ledgerline.invoicing.InvoiceDtos.CancelRequest;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceResponse;
import dev.ledgerline.invoicing.InvoiceDtos.OverdueInvoice;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceSummary;
import dev.ledgerline.invoicing.InvoiceDtos.PaymentRequest;
import jakarta.validation.Valid;

@RestController
public class InvoiceController {

	private final InvoiceService service;

	private final Company company;

	public InvoiceController(InvoiceService service, Company company) {
		this.service = service;
		this.company = company;
	}

	// Ex. /api/invoices?q=alpha&status=NON_PAYEE&status=PARTIELLE&page=0&size=20&sort=dueOn&dir=asc
	@GetMapping("/api/invoices")
	public PageResponse<InvoiceSummary> list(InvoiceFilter filter, @RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size, @RequestParam(defaultValue = "number") String sort,
			@RequestParam(defaultValue = "desc") String dir) {
		return service.list(filter, PageResponse.request(page, size, InvoiceFilter.sort(sort, dir)));
	}

	// Mêmes filtres que la liste ; « attachment » : le navigateur enregistre le fichier au lieu de l'afficher.
	@GetMapping("/api/invoices/export")
	public ResponseEntity<byte[]> export(InvoiceFilter filter, @RequestParam(defaultValue = "number") String sort,
			@RequestParam(defaultValue = "desc") String dir) {
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("factures.csv").build().toString())
			.body(service.exportCsv(filter, InvoiceFilter.sort(sort, dir)));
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
			.body(InvoicePdf.render(company, invoice));
	}

	@PostMapping("/api/invoices/{id}/credit-note")
	@ResponseStatus(HttpStatus.CREATED)
	public InvoiceResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
		return service.cancel(id, request);
	}

	@GetMapping("/api/invoices/{id}/credit-note/pdf")
	public ResponseEntity<byte[]> creditNotePdf(@PathVariable Long id) {
		return pdfResponse("avoir-facture-" + id + ".pdf", service.creditNotePdf(id));
	}

	@GetMapping("/api/reminders")
	public List<OverdueInvoice> overdue() {
		return service.overdue();
	}

	@PostMapping("/api/invoices/{id}/reminders")
	@ResponseStatus(HttpStatus.CREATED)
	public InvoiceResponse remind(@PathVariable Long id) {
		return service.remind(id);
	}

	@GetMapping("/api/invoices/{id}/reminders/{level}/pdf")
	public ResponseEntity<byte[]> reminderPdf(@PathVariable Long id, @PathVariable int level) {
		return pdfResponse("relance-" + level + "-facture-" + id + ".pdf", service.reminderPdf(id, level));
	}

	private static ResponseEntity<byte[]> pdfResponse(String filename, byte[] pdf) {
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(filename).build().toString())
			.body(pdf);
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
