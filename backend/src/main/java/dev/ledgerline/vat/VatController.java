package dev.ledgerline.vat;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.vat.VatService.VatReport;

// Réservé aux ADMIN : la règle est dans SecurityConfig. Ex. /api/vat?from=2026-10-01&to=2026-10-31
@RestController
public class VatController {

	private final VatService service;

	public VatController(VatService service) {
		this.service = service;
	}

	@GetMapping("/api/vat")
	public VatReport report(@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
			@RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to) {
		// Une déclaration couvre un mois ou un trimestre : au-delà d'un an, c'est sûrement une erreur de saisie.
		if (to.isBefore(from) || to.isAfter(from.plusYears(1))) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Période invalide : du ≤ au, et un an au plus.");
		}
		return service.report(from, to);
	}

}
