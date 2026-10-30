package dev.ledgerline.accounting;

import java.time.LocalDate;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.accounting.AgedBalanceService.AgedBalance;
import dev.ledgerline.accounting.AgedBalanceService.Side;

// Sous /api/accounting : réservé aux ADMIN (SecurityConfig). Ex. /api/accounting/aged-balance?side=CLIENTS
@RestController
public class AgedBalanceController {

	private final AgedBalanceService service;

	public AgedBalanceController(AgedBalanceService service) {
		this.service = service;
	}

	@GetMapping("/api/accounting/aged-balance")
	public AgedBalance agedBalance(@RequestParam Side side) {
		return service.of(side);
	}

	@GetMapping("/api/accounting/aged-balance.csv")
	public ResponseEntity<byte[]> agedBalanceCsv(@RequestParam Side side) {
		String name = "balance-agee-" + side.name().toLowerCase() + "-" + LocalDate.now();
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name + ".csv").build().toString())
			.body(service.csv(side));
	}

}
