package dev.ledgerline.audit;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.PageResponse;
import dev.ledgerline.audit.AuditLog.AuditEvent;

// Réservé aux ADMIN : la règle est dans SecurityConfig.
@RestController
public class AuditController {

	private final AuditLog log;

	public AuditController(AuditLog log) {
		this.log = log;
	}

	@GetMapping("/api/audit")
	public PageResponse<AuditEvent> page(@RequestParam(required = false) String actor,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
		return log.page(actor, PageResponse.request(page, size, Sort.unsorted()));
	}

}
