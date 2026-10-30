package dev.ledgerline.dashboard;

import java.time.Clock;
import java.time.YearMonth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import dev.ledgerline.dashboard.DashboardService.Dashboard;
import dev.ledgerline.dashboard.CashForecastService.Forecast;
import dev.ledgerline.dashboard.FinanceService.Finance;

// Réservé à ADMIN et COMMERCIAL : la règle est dans SecurityConfig.
@RestController
public class DashboardController {

	private final DashboardService service;

	private final FinanceService finance;

	private final CashForecastService forecast;

	private final Clock clock;

	public DashboardController(DashboardService service, FinanceService finance, CashForecastService forecast, Clock clock) {
		this.service = service;
		this.finance = finance;
		this.forecast = forecast;
		this.clock = clock;
	}

	// ?month=2026-10 ; sans paramètre : le mois en cours.
	@GetMapping("/api/dashboard")
	public Dashboard dashboard(@RequestParam(required = false) YearMonth month) {
		return service.dashboard(month != null ? month : YearMonth.now(clock));
	}

	// Prévision de trésorerie des 13 prochaines semaines : ADMIN seulement (SecurityConfig).
	@GetMapping("/api/dashboard/forecast")
	public Forecast forecast() {
		return forecast.forecast();
	}

	// La partie « Finances » : ADMIN seulement (trésorerie, dettes, résultat, échéances de paie).
	@GetMapping("/api/dashboard/finance")
	public Finance finance(@RequestParam(required = false) YearMonth month) {
		return finance.finance(month != null ? month : YearMonth.now(clock));
	}

}
