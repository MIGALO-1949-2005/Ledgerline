package dev.ledgerline.audit;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.audit.AuditLog.AuditEvent;

// Réservé aux ADMIN : la règle est dans SecurityConfig.
@RestController
public class AuditController {

	private final AuditLog log;

	public AuditController(AuditLog log) {
		this.log = log;
	}

	@GetMapping("/api/audit")
	public List<AuditEvent> latest() {
		return log.latest();
	}

}
