package dev.ledgerline.manufacturing;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.manufacturing.ManufacturingDtos.BomRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.BomResponse;
import dev.ledgerline.manufacturing.ManufacturingDtos.OrderRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.OrderResponse;
import jakarta.validation.Valid;

// Écritures réservées à ADMIN et MAGASINIER : la règle est dans SecurityConfig.
@RestController
public class ManufacturingController {

	private final ManufacturingService service;

	public ManufacturingController(ManufacturingService service) {
		this.service = service;
	}

	@GetMapping("/api/products/{productId}/bom")
	public BomResponse bom(@PathVariable Long productId) {
		return service.getBom(productId);
	}

	@PutMapping("/api/products/{productId}/bom")
	public BomResponse setBom(@PathVariable Long productId, @Valid @RequestBody BomRequest request) {
		return service.setBom(productId, request);
	}

	@GetMapping("/api/manufacturing")
	public List<OrderResponse> list() {
		return service.list();
	}

	@GetMapping("/api/manufacturing/{id}")
	public OrderResponse get(@PathVariable Long id) {
		return service.get(id);
	}

	@PostMapping("/api/manufacturing")
	@ResponseStatus(HttpStatus.CREATED)
	public OrderResponse plan(@Valid @RequestBody OrderRequest request) {
		return service.plan(request);
	}

	@PostMapping("/api/manufacturing/{id}/complete")
	public OrderResponse complete(@PathVariable Long id) {
		return service.complete(id);
	}

}
