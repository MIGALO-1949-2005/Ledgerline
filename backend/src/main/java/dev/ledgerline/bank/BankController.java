package dev.ledgerline.bank;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.bank.BankDtos.AutoMatchResult;
import dev.ledgerline.bank.BankDtos.BookLine;
import dev.ledgerline.bank.BankDtos.BookRequest;
import dev.ledgerline.bank.BankDtos.ImportRequest;
import dev.ledgerline.bank.BankDtos.ImportResult;
import dev.ledgerline.bank.BankDtos.MatchRequest;
import dev.ledgerline.bank.BankDtos.Reconciliation;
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

	@PostMapping("/statement/{id}/match")
	public StatementLineResponse match(@PathVariable Long id, @Valid @RequestBody MatchRequest request) {
		return service.match(id, request.journalLineId());
	}

	// Frais, agios, intérêts reçus : crée l'écriture depuis la ligne du relevé et la pointe.
	@PostMapping("/statement/{id}/book")
	public StatementLineResponse book(@PathVariable Long id, @Valid @RequestBody BookRequest request) {
		return service.book(id, request.account());
	}

	@DeleteMapping("/statement/{id}/match")
	public StatementLineResponse unmatch(@PathVariable Long id) {
		return service.unmatch(id);
	}

	// Pointe tout seul les cas sans ambiguïté, jusqu'à la date donnée.
	@PostMapping("/auto-match")
	public AutoMatchResult autoMatch(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate at) {
		return service.autoMatch(at);
	}

	// Les écritures 5141 pas encore pointées, pour choisir à la main.
	@GetMapping("/book-lines")
	public List<BookLine> bookLines(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate at) {
		return service.freeBookLines(at);
	}

	@GetMapping("/reconciliation")
	public Reconciliation reconciliation(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate at) {
		return service.reconciliation(at);
	}

}
