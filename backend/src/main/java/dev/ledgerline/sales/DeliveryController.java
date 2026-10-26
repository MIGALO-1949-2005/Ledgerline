package dev.ledgerline.sales;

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

import dev.ledgerline.sales.SalesDtos.Deliveries;
import dev.ledgerline.sales.SalesDtos.DeliveryRequest;
import jakarta.validation.Valid;

// Lecture pour tous ; livrer est réservé à ADMIN et MAGASINIER (c'est une opération d'entrepôt, cf. SecurityConfig).
@RestController
public class DeliveryController {

	private final DeliveryService service;

	public DeliveryController(DeliveryService service) {
		this.service = service;
	}

	@GetMapping("/api/orders/{id}/deliveries")
	public Deliveries deliveries(@PathVariable Long id) {
		return service.deliveries(id);
	}

	@PostMapping("/api/orders/{id}/deliveries")
	@ResponseStatus(HttpStatus.CREATED)
	public Deliveries deliver(@PathVariable Long id, @Valid @RequestBody DeliveryRequest request) {
		return service.deliver(id, request);
	}

	@GetMapping("/api/deliveries/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
		String number = service.note(id).number();
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(number + ".pdf").build().toString())
			.body(service.pdf(id));
	}

}
