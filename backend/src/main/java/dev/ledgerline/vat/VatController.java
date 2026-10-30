package dev.ledgerline.vat;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.vat.VatDeclarationService.Declaration;
import dev.ledgerline.vat.VatService.VatReport;

// Réservé aux ADMIN : la règle est dans SecurityConfig. Ex. /api/vat?from=2026-10-01&to=2026-10-31
@RestController
public class VatController {

	private final VatService service;

	private final VatDeclarationService declarations;

	public VatController(VatService service, VatDeclarationService declarations) {
		this.service = service;
		this.declarations = declarations;
	}

	@GetMapping("/api/vat/declarations")
	public List<Declaration> declarations() {
		return declarations.declarations();
	}

	// Ex. POST /api/vat/declarations?from=2026-09-01&to=2026-09-30 (période terminée, après la précédente).
	@PostMapping("/api/vat/declarations")
	@ResponseStatus(HttpStatus.CREATED)
	public Declaration declare(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return declarations.declare(from, to);
	}

	@PostMapping("/api/vat/declarations/{id}/pay")
	public Declaration pay(@PathVariable Long id, @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
		return declarations.pay(id, date);
	}

	@GetMapping("/api/vat")
	public VatReport report(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		check(from, to);
		return service.report(from, to);
	}

	// Une déclaration couvre un mois ou un trimestre : au-delà d'un an, c'est sûrement une erreur de saisie.
	private static void check(LocalDate from, LocalDate to) {
		if (to.isBefore(from) || to.isAfter(from.plusYears(1))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période invalide : du ≤ au, et un an au plus.");
		}
	}

}
