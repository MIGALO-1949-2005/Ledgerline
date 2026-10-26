package dev.ledgerline.purchasing;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.purchasing.PurchaseDtos.SupplierInvoiceResponse;

// Les factures fournisseurs, la plus proche échéance d'abord (lecture pour tous les rôles connectés).
@RestController
public class SupplierInvoiceController {

	private final PurchaseService service;

	public SupplierInvoiceController(PurchaseService service) {
		this.service = service;
	}

	@GetMapping("/api/supplier-invoices")
	public List<SupplierInvoiceResponse> list() {
		return service.supplierInvoices();
	}

}
