package dev.ledgerline.accounting;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.Company;
import dev.ledgerline.accounting.AccountingService.Account;
import dev.ledgerline.accounting.AccountingService.CatchUp;
import dev.ledgerline.accounting.AccountingService.EntryResponse;
import dev.ledgerline.accounting.AccountingService.Ledger;
import dev.ledgerline.accounting.AccountingService.TrialBalance;
import dev.ledgerline.accounting.FinancialStatements.BalanceSheet;
import dev.ledgerline.accounting.FinancialStatements.IncomeStatement;
import dev.ledgerline.accounting.JournalEntry.Journal;

// Réservé aux ADMIN : la règle est dans SecurityConfig.
@RestController
@RequestMapping("/api/accounting")
public class AccountingController {

	private final AccountingService service;

	private final FinancialStatements statements;

	private final Company company;

	private final ClosingService closings;

	public AccountingController(AccountingService service, FinancialStatements statements, Company company,
			ClosingService closings) {
		this.service = service;
		this.statements = statements;
		this.company = company;
		this.closings = closings;
	}

	// Les exercices clos (le plus récent d'abord) et le prochain à clôturer (null : rien à clôturer).
	public record Closings(List<ClosingService.Closing> closed, Integer next) {
	}

	@GetMapping("/closings")
	public Closings closings() {
		return new Closings(closings.closings(), closings.nextYear());
	}

	// Ex. POST /api/accounting/closings?year=2026 : irréversible, l'écran demande confirmation.
	@PostMapping("/closings")
	public ClosingService.Closing close(@RequestParam int year) {
		return closings.close(year);
	}

	// Ex. /api/accounting/journal?journal=VT&from=2026-10-01&to=2026-10-31 (sans journal = tous)
	@GetMapping("/journal")
	public List<EntryResponse> journal(@RequestParam(required = false) Journal journal,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return service.journal(journal, from, to);
	}

	@GetMapping("/ledger")
	public Ledger ledger(@RequestParam String account, @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return service.ledger(account, from, to);
	}

	@GetMapping("/trial-balance")
	public TrialBalance trialBalance(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return service.trialBalance(from, to);
	}

	// Bilan à une date, ex. /api/accounting/balance-sheet?at=2026-12-31
	@GetMapping("/balance-sheet")
	public BalanceSheet balanceSheet(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate at) {
		return statements.balanceSheet(at);
	}

	// CPC d'une période, ex. /api/accounting/income-statement?from=2026-01-01&to=2026-12-31
	@GetMapping("/income-statement")
	public IncomeStatement incomeStatement(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return statements.incomeStatement(from, to);
	}

	@GetMapping("/balance-sheet/pdf")
	public ResponseEntity<byte[]> balanceSheetPdf(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate at) {
		return pdf("bilan-" + at, FinancialStatementsPdf.balanceSheet(company, statements.balanceSheet(at)));
	}

	@GetMapping("/income-statement/pdf")
	public ResponseEntity<byte[]> incomeStatementPdf(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return pdf("cpc-" + from + "-" + to, FinancialStatementsPdf.incomeStatement(company, statements.incomeStatement(from, to)));
	}

	private static ResponseEntity<byte[]> pdf(String name, byte[] body) {
		return ResponseEntity.ok()
			.contentType(MediaType.APPLICATION_PDF)
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename(name + ".pdf").build().toString())
			.body(body);
	}

	// Pour l'expert-comptable (CSV pour Excel). Ex. /api/accounting/journal.csv?from=2026-01-01&to=2026-12-31
	@GetMapping("/journal.csv")
	public ResponseEntity<byte[]> journalCsv(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return csv("journal-" + from + "-" + to, service.journalCsv(from, to));
	}

	@GetMapping("/trial-balance.csv")
	public ResponseEntity<byte[]> trialBalanceCsv(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return csv("balance-" + from + "-" + to, service.trialBalanceCsv(from, to));
	}

	private static ResponseEntity<byte[]> csv(String name, byte[] body) {
		return ResponseEntity.ok()
			.contentType(new MediaType("text", "csv", java.nio.charset.StandardCharsets.UTF_8))
			.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name + ".csv").build().toString())
			.body(body);
	}

	// Le plan comptable de l'appli (comptes CGNC utilisés), pour choisir un compte à l'écran.
	@GetMapping("/accounts")
	public List<Account> accounts() {
		return service.accounts();
	}

	@PostMapping("/catch-up")
	public CatchUp catchUp() {
		return service.catchUp();
	}

	// Un exercice comptable dure un an : au-delà, c'est sûrement une erreur de saisie.
	private static void check(LocalDate from, LocalDate to) {
		if (to.isBefore(from) || to.isAfter(from.plusYears(1))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période invalide : du ≤ au, et un an au plus.");
		}
	}

}
