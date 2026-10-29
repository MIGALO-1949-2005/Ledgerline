package dev.ledgerline.stock;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.stock.StockDtos.InventoryRequest;
import dev.ledgerline.stock.StockDtos.InventoryResponse;
import dev.ledgerline.stock.StockDtos.MinStockRequest;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockDtos.MoveResponse;
import dev.ledgerline.stock.StockDtos.StockLevel;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/stock")
public class StockController {

	private final StockService service;

	public StockController(StockService service) {
		this.service = service;
	}

	@GetMapping
	public List<StockLevel> levels() {
		return service.levels();
	}

	@GetMapping("/{productId}/moves")
	public List<MoveResponse> history(@PathVariable Long productId) {
		return service.history(productId);
	}

	@PostMapping("/moves")
	@ResponseStatus(HttpStatus.CREATED)
	public MoveResponse move(@Valid @RequestBody MoveRequest request) {
		return service.move(request);
	}

	// Les inventaires passés, le plus récent d'abord.
	@GetMapping("/inventories")
	public List<InventoryResponse> inventories() {
		return service.inventories();
	}

	@PostMapping("/inventories")
	@ResponseStatus(HttpStatus.CREATED)
	public InventoryResponse inventory(@Valid @RequestBody InventoryRequest request) {
		return service.inventory(request);
	}

	@PutMapping("/{productId}/min-stock")
	public StockLevel setMinStock(@PathVariable Long productId, @Valid @RequestBody MinStockRequest request) {
		return service.setMinStock(productId, request.minStock());
	}

}
