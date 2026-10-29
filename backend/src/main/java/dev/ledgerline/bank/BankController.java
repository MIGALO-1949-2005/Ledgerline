package dev.ledgerline.bank;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.bank.BankDtos.ImportRequest;
import dev.ledgerline.bank.BankDtos.ImportResult;
import dev.ledgerline.bank.BankDtos.StatementLineResponse;
import jakarta.validation.Valid;

// Réservé aux ADMIN : la règle est dans SecurityConfig.
@RestController
@RequestMapping("/api/bank")
public class BankController {

	private final BankService service;

	public BankController(BankService service) {
		this.service = service;
	}

	@PostMapping("/statement")
	public ImportResult importStatement(@Valid @RequestBody ImportRequest request) {
		return service.importStatement(request.csv());
	}

	// Ex. /api/bank/statement?from=2026-10-01&to=2026-10-31
	@GetMapping("/statement")
	public List<StatementLineResponse> statement(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		return service.statement(from, to);
	}

}
