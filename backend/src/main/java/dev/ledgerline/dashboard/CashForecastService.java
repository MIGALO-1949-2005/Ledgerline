package dev.ledgerline.dashboard;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.invoicing.InvoiceRepository;

// Prévision de trésorerie : l'argent disponible aujourd'hui (banque + caisse), puis semaine par semaine ce qui doit
// rentrer (factures clients, à leur échéance) et sortir (fournisseurs, salaires, CNSS, IR, TVA). On voit à l'avance
// la semaine où le compte passerait dans le rouge, pour réagir à temps (relancer, décaler un achat, négocier).
// Ce qui est déjà en retard compte dans la 1re semaine : on suppose que ça se règle tout de suite.
// shortcut: les chèques et LCN reçus et pas encore encaissés (5111, 3425) arrivent tous la 1re semaine,
// sans regarder leur échéance ; à affiner avec la date de chaque effet.
@Service
public class CashForecastService {

	public static final int WEEKS = 13; // un trimestre

	// Semaine du « from » au « to » : ce qui entre, ce qui sort, et le solde à la fin de la semaine.
	public record Week(LocalDate from, LocalDate to, String inflow, String outflow, String balance, boolean negative) {
	}

	public record Forecast(LocalDate at, String opening, List<Week> weeks, String lowest, LocalDate lowestOn) {
	}

	// Un mouvement d'argent prévu : positif = entrée, négatif = sortie.
	record Flow(LocalDate on, BigDecimal amount) {
	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final FinanceService finance;

	private final InvoiceRepository invoices;

	private final Clock clock;

	public CashForecastService(FinanceService finance, InvoiceRepository invoices, Clock clock) {
		this.finance = finance;
		this.invoices = invoices;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Forecast forecast() {
		LocalDate today = LocalDate.now(clock);
		LocalDate end = today.plusDays(7L * WEEKS - 1);
		List<Flow> flows = new ArrayList<>();
		invoices.findAll().stream()
			.filter(i -> i.remaining().signum() > 0)
			.forEach(i -> flows.add(new Flow(i.getDueOn(), i.remaining())));
		BigDecimal effects = finance.balance(today, "5111", "3425");
		if (effects.signum() > 0) {
			flows.add(new Flow(today, effects));
		}
		finance.payables(today, end).forEach(d -> flows.add(new Flow(d.dueOn(), new BigDecimal(d.amount()).negate())));
		return build(today, finance.balance(today, "5141", "5161"), flows);
	}

	// Calcul pur (sans base) : facile à tester. Ce qui tombe après la 13e semaine est ignoré.
	static Forecast build(LocalDate today, BigDecimal opening, List<Flow> flows) {
		BigDecimal[] in = new BigDecimal[WEEKS], out = new BigDecimal[WEEKS];
		for (int w = 0; w < WEEKS; w++) {
			in[w] = ZERO;
			out[w] = ZERO;
		}
		for (Flow f : flows) {
			int w = (int) Math.max(0, ChronoUnit.DAYS.between(today, f.on()) / 7);
			if (w >= WEEKS) {
				continue;
			}
			if (f.amount().signum() > 0) {
				in[w] = in[w].add(f.amount());
			} else {
				out[w] = out[w].add(f.amount().negate());
			}
		}
		List<Week> weeks = new ArrayList<>();
		BigDecimal balance = opening.setScale(2);
		BigDecimal lowest = balance;
		LocalDate lowestOn = today;
		for (int w = 0; w < WEEKS; w++) {
			LocalDate from = today.plusDays(7L * w), to = from.plusDays(6);
			balance = balance.add(in[w]).subtract(out[w]);
			weeks.add(new Week(from, to, in[w].toPlainString(), out[w].toPlainString(), balance.toPlainString(), balance.signum() < 0));
			if (balance.compareTo(lowest) < 0) {
				lowest = balance;
				lowestOn = to;
			}
		}
		return new Forecast(today, opening.setScale(2).toPlainString(), weeks, lowest.toPlainString(), lowestOn);
	}

}
