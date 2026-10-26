package dev.ledgerline.invoicing;

import java.time.LocalDate;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.invoicing.EffectService.EffectResponse;
import dev.ledgerline.invoicing.EffectService.Portfolio;
import dev.ledgerline.invoicing.Payment.EffectStatus;

// Chèques et LCN. Lecture pour tous ; les changements d'état sont réservés à ADMIN et COMMERCIAL (SecurityConfig).
@RestController
@RequestMapping("/api/effects")
public class EffectController {

	// Date lue sur le relevé bancaire (facultative : aujourd'hui par défaut).
	public record SettleRequest(LocalDate on) {
	}

	private final EffectService service;

	public EffectController(EffectService service) {
		this.service = service;
	}

	@GetMapping
	public Portfolio portfolio(@RequestParam(required = false) EffectStatus status) {
		return service.portfolio(status);
	}

	@PostMapping("/{id}/deposit")
	public EffectResponse deposit(@PathVariable Long id) {
		return service.deposit(id);
	}

	@PostMapping("/{id}/clear")
	public EffectResponse clear(@PathVariable Long id, @RequestBody(required = false) SettleRequest request) {
		return service.clear(id, request == null ? null : request.on());
	}

	@PostMapping("/{id}/bounce")
	public EffectResponse bounce(@PathVariable Long id, @RequestBody(required = false) SettleRequest request) {
		return service.bounce(id, request == null ? null : request.on());
	}

}
