package dev.ledgerline.sales;

import java.util.List;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import dev.ledgerline.Company;
import dev.ledgerline.sales.SalesDtos.OrderResponse;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesDtos.QuoteResponse;
import dev.ledgerline.mail.EmailRequest;
import dev.ledgerline.mail.MailService;
import dev.ledgerline.mail.MailService.Mail;
import dev.ledgerline.mail.MailService.SentMail;
import jakarta.validation.Valid;

@RestController
public class SalesController {

	private final SalesService service;

	private final Company company;

	private final MailService mail;

	public SalesController(SalesService service, Company company, MailService mail) {
		this.service = service;
		this.company = company;
		this.mail = mail;
	}

	// Envoie le devis en PDF au client (ou à l'adresse saisie). Sans serveur SMTP : envoi simulé, mais noté.
	@PostMapping("/api/quotes/{id}/email")
	public SentMail email(@PathVariable Long id, @Valid @RequestBody EmailRequest request, @AuthenticationPrincipal Jwt jwt) {
		QuoteResponse quote = service.getQuote(id);
		String text = """
				Bonjour,

				Veuillez trouver ci-joint notre devis %s d'un montant de %s DH TTC.

				Cordialement,
				%s""".formatted(quote.number(), quote.totalInclVat(), company.name());
		return mail.send(new Mail(request.toOr(service.clientEmail(id)), "Devis %s – %s".formatted(quote.number(), company.name()),
				text, quote.number(), quote.number() + ".pdf", QuotePdf.render(company, quote)), jwt.getSubject());
	}

	@GetMapping("/api/quotes")
	public List<QuoteResponse> quotes() {
		return service.listQuotes();
	}

	@GetMapping("/api/quotes/{id}")
	public QuoteResponse quote(@PathVariable Long id) {
		return service.getQuote(id);
	}

	@PostMapping("/api/quotes")
	@ResponseStatus(HttpStatus.CREATED)
	public QuoteResponse create(@Valid @RequestBody QuoteRequest request) {
		return service.createQuote(request);
	}

	@PutMapping("/api/quotes/{id}")
	public QuoteResponse update(@PathVariable Long id, @Valid @RequestBody QuoteRequest request) {
		return service.updateQuote(id, request);
	}

	@PostMapping("/api/quotes/{id}/send")
	public QuoteResponse send(@PathVariable Long id) {
		return service.send(id);
	}

	@PostMapping("/api/quotes/{id}/accept")
	public QuoteResponse accept(@PathVariable Long id) {
		return service.accept(id);
	}

	@PostMapping("/api/quotes/{id}/order")
	public QuoteResponse order(@PathVariable Long id) {
		return service.convertToOrder(id);
	}

	@GetMapping("/api/quotes/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
		QuoteResponse quote = service.getQuote(id);
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION,
					ContentDisposition.inline().filename(quote.number() + ".pdf").build().toString())
			.body(QuotePdf.render(company, quote));
	}

	@GetMapping("/api/orders")
	public List<OrderResponse> orders() {
		return service.listOrders();
	}

}
