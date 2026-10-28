package dev.ledgerline.purchasing;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseResponse;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceResponse;
import jakarta.validation.Valid;

// Écritures réservées à ADMIN et MAGASINIER : la règle est dans SecurityConfig.
@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

	private final PurchaseService service;

	public PurchaseController(PurchaseService service) {
		this.service = service;
	}

	@GetMapping
	public List<PurchaseResponse> list() {
		return service.list();
	}

	@GetMapping("/{id}")
	public PurchaseResponse get(@PathVariable Long id) {
		return service.get(id);
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public PurchaseResponse create(@Valid @RequestBody PurchaseRequest request) {
		return service.create(request);
	}

	@PostMapping("/{id}/send")
	public PurchaseResponse send(@PathVariable Long id) {
		return service.send(id);
	}

	@PostMapping("/{id}/receive")
	public PurchaseResponse receive(@PathVariable Long id) {
		return service.receive(id);
	}

	// Saisir la facture que le fournisseur a envoyée pour cet achat (une fois réceptionné).
	@PostMapping("/{id}/supplier-invoice")
	@ResponseStatus(HttpStatus.CREATED)
	public SupplierInvoiceResponse registerInvoice(@PathVariable Long id, @Valid @RequestBody SupplierInvoiceRequest request) {
		return service.registerInvoice(id, request);
	}

}
