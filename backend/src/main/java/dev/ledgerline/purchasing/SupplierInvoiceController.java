package dev.ledgerline.purchasing;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.purchasing.PurchaseDtos.SupplierCreditRequest;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceResponse;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierLedger;
import dev.ledgerline.purchasing.PurchaseDtos.SupplierPaymentRequest;
import jakarta.validation.Valid;

// Les factures fournisseurs, la plus proche échéance d'abord (lecture pour tous les rôles connectés), et leurs paiements.
@RestController
public class SupplierInvoiceController {

	private final PurchaseService service;

	public SupplierInvoiceController(PurchaseService service) {
		this.service = service;
	}

	@GetMapping("/api/supplier-invoices")
	public SupplierLedger list() {
		return service.supplierInvoices();
	}

	// Payer un fournisseur : réservé à l'ADMIN (c'est de l'argent qui sort, cf. SecurityConfig).
	@PostMapping("/api/supplier-invoices/{id}/credit-notes")
	@ResponseStatus(HttpStatus.CREATED)
	public SupplierInvoiceResponse creditNote(@PathVariable Long id, @Valid @RequestBody SupplierCreditRequest request) {
		return service.creditNote(id, request);
	}

	@PostMapping("/api/supplier-invoices/{id}/payments")
	@ResponseStatus(HttpStatus.CREATED)
	public SupplierInvoiceResponse pay(@PathVariable Long id, @Valid @RequestBody SupplierPaymentRequest request) {
		return service.paySupplier(id, request);
	}

}
