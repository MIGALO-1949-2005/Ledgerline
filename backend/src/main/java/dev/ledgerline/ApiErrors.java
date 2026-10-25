package dev.ledgerline;

import java.util.Map;
import java.util.TreeMap;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.sales.SalesRuleException;

// Pour toute l'API : transforme les erreurs connues en réponses claires pour l'écran.
@RestControllerAdvice
public class ApiErrors {

	// Donnée @Valid refusée → 400 avec { "champ": "message" }.
	@ExceptionHandler(MethodArgumentNotValidException.class)
	@ResponseStatus(HttpStatus.BAD_REQUEST)
	public Map<String, String> invalid(MethodArgumentNotValidException e) {
		Map<String, String> errors = new TreeMap<>();
		e.getBindingResult().getFieldErrors().forEach(f -> errors.putIfAbsent(f.getField(), f.getDefaultMessage()));
		return errors;
	}

	// Règle métier violée (ex. mauvais changement d'état) → 409 avec { "message": "..." }.
	@ExceptionHandler(SalesRuleException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> rule(SalesRuleException e) {
		return Map.of("message", e.getMessage());
	}

	// Erreur prévue dans notre code (404, 400…) : on garde son code et on renvoie son message.
	@ExceptionHandler(ResponseStatusException.class)
	public ResponseEntity<Map<String, String>> status(ResponseStatusException e) {
		String reason = e.getReason() != null ? e.getReason() : "Erreur.";
		return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", reason));
	}

	// La base refuse (ex. deux commandes pour le même devis en même temps) → 409, pas une erreur 500.
	@ExceptionHandler(DataIntegrityViolationException.class)
	@ResponseStatus(HttpStatus.CONFLICT)
	public Map<String, String> conflict() {
		return Map.of("message", "Cette opération entre en conflit avec des données déjà enregistrées.");
	}

}
