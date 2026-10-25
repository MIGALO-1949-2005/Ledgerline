package dev.ledgerline.dashboard;

import java.time.Clock;
import java.time.YearMonth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.dashboard.DashboardService.Dashboard;

// Réservé à ADMIN et COMMERCIAL : la règle est dans SecurityConfig.
@RestController
public class DashboardController {

	private final DashboardService service;

	private final Clock clock;

	public DashboardController(DashboardService service, Clock clock) {
		this.service = service;
		this.clock = clock;
	}

	// ?month=2026-10 ; sans paramètre : le mois en cours.
	@GetMapping("/api/dashboard")
	public Dashboard dashboard(@RequestParam(required = false) YearMonth month) {
		return service.dashboard(month != null ? month : YearMonth.now(clock));
	}

}
