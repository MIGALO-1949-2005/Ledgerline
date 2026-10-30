package dev.ledgerline.assets;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.assets.AssetDtos.AssetRequest;
import dev.ledgerline.assets.AssetDtos.AssetResponse;
import dev.ledgerline.assets.AssetDtos.YearResult;
import jakarta.validation.Valid;

// Réservé aux ADMIN : la règle est dans SecurityConfig.
@RestController
public class FixedAssetController {

	private final FixedAssetService service;

	public FixedAssetController(FixedAssetService service) {
		this.service = service;
	}

	@GetMapping("/api/fixed-assets")
	public List<AssetResponse> list() {
		return service.list();
	}

	@PostMapping("/api/fixed-assets")
	@ResponseStatus(HttpStatus.CREATED)
	public AssetResponse create(@Valid @RequestBody AssetRequest request) {
		return service.create(request);
	}

	// Ex. POST /api/fixed-assets/depreciation?year=2026 : les dotations de l'année pour tous les biens.
	@PostMapping("/api/fixed-assets/depreciation")
	@ResponseStatus(HttpStatus.CREATED)
	public YearResult depreciate(@RequestParam int year) {
		return service.depreciate(year);
	}

}
