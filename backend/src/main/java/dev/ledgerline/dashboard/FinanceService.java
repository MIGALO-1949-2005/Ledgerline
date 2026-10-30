package dev.ledgerline.dashboard;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.accounting.FinancialStatements;

// La partie « Finances » du tableau de bord (admin seulement) : tout vient des écritures comptables,
// sauf les échéances, qui viennent des documents (factures fournisseurs, bulletins de paie).
@Service
@Transactional(readOnly = true)
public class FinanceService {

	// Montants en texte ; une dette est positive (ce qu'on doit), une créance aussi (ce qu'on attend).
	public record Finance(String month, LocalDate at, String bank, String till, String chequesToCash, String receivables,
			String supplierDebts, String payrollDebts, String monthResult, String yearResult, List<Deadline> deadlines) {
	}

	// Une échéance à payer : kind = FOURNISSEUR, SALAIRES, CNSS, IR ou TVA ; late = date dépassée.
	public record Deadline(LocalDate dueOn, String kind, String label, String amount, boolean late) {
	}

	// On regarde les 30 prochains jours (et tout ce qui est déjà en retard).
	static final int HORIZON_DAYS = 30;

	static final int MAX_DEADLINES = 20;

	private final JdbcTemplate jdbc;

	private final FinancialStatements statements;

	private final Clock clock;

	public FinanceService(JdbcTemplate jdbc, FinancialStatements statements, Clock clock) {
		this.jdbc = jdbc;
		this.statements = statements;
		this.clock = clock;
	}

	// Les soldes à la fin du mois choisi (ou aujourd'hui pour le mois en cours) ; les échéances, elles, partent d'aujourd'hui.
	public Finance finance(YearMonth month) {
		LocalDate today = LocalDate.now(clock);
		LocalDate at = month.atEndOfMonth().isAfter(today) ? today : month.atEndOfMonth();
		return new Finance(month.toString(), at, debit(at, "5141"), debit(at, "5161"), debit(at, "5111"),
				debit(at, "3421", "3425"), credit(at, "4411"), credit(at, "4432", "4441", "4452"),
				statements.incomeStatement(month.atDay(1), at).netResult(),
				statements.incomeStatement(at.withDayOfYear(1), at).netResult(), deadlines(today));
	}

	List<Deadline> deadlines(LocalDate today) {
		return payables(today, today.plusDays(HORIZON_DAYS)).stream().limit(MAX_DEADLINES).toList();
	}

	// Tout ce qu'il faudra payer jusqu'à « until » (et ce qui est déjà en retard), la plus proche échéance d'abord.
	// Sert aussi à la prévision de trésorerie (CashForecastService).
	List<Deadline> payables(LocalDate today, LocalDate until) {
		List<Deadline> all = new ArrayList<>();
		// Factures fournisseurs pas encore soldées.
		jdbc.query("""
				SELECT f.due_on, f.supplier_ref, p.name,
				       f.total_incl_vat - coalesce((SELECT sum(amount) FROM supplier_payment s WHERE s.supplier_invoice_id = f.id), 0)
				         - coalesce((SELECT sum(total_incl_vat) FROM supplier_credit_note c WHERE c.supplier_invoice_id = f.id), 0) AS remaining
				FROM supplier_invoice f JOIN partner p ON p.id = f.partner_id
				WHERE f.due_on <= ?""", rs -> {
			BigDecimal remaining = rs.getBigDecimal("remaining");
			if (remaining.signum() > 0) {
				all.add(deadline(rs.getDate("due_on").toLocalDate(), "FOURNISSEUR",
						"Facture %s – %s".formatted(rs.getString("supplier_ref"), rs.getString("name")), remaining, today));
			}
		}, Date.valueOf(until));
		// Paie : par mois, les nets pas encore virés (dus à la fin du mois), puis CNSS (le 10) et IR (fin du mois suivant).
		jdbc.query("""
				SELECT period,
				       sum(net) FILTER (WHERE paid_on IS NULL) AS unpaid,
				       sum(cnss + ipe + amo + employer_cnss + employer_ipe + employer_amo + family_allowance + training_tax) AS cnss,
				       sum(ir) AS ir,
				       EXISTS (SELECT 1 FROM payroll_remittance r WHERE r.period = p.period AND r.kind = 'CNSS') AS cnss_paid,
				       EXISTS (SELECT 1 FROM payroll_remittance r WHERE r.period = p.period AND r.kind = 'IR') AS ir_paid
				FROM payslip p GROUP BY period""", rs -> {
			YearMonth m = YearMonth.from(rs.getDate("period").toLocalDate());
			String label = "%02d/%d".formatted(m.getMonthValue(), m.getYear());
			BigDecimal unpaid = rs.getBigDecimal("unpaid");
			if (unpaid != null && unpaid.signum() > 0) {
				all.add(deadline(m.atEndOfMonth(), "SALAIRES", "Salaires " + label, unpaid, today));
			}
			if (!rs.getBoolean("cnss_paid")) {
				all.add(deadline(m.plusMonths(1).atDay(10), "CNSS", "CNSS " + label, rs.getBigDecimal("cnss"), today));
			}
			if (!rs.getBoolean("ir_paid") && rs.getBigDecimal("ir").signum() > 0) {
				all.add(deadline(m.plusMonths(1).atEndOfMonth(), "IR", "IR salaires " + label, rs.getBigDecimal("ir"), today));
			}
		});
		// TVA déclarée pas encore payée : avant la fin du mois qui suit la période.
		jdbc.query("SELECT period_from, period_to, to_pay FROM vat_declaration WHERE paid_on IS NULL AND to_pay > 0", rs -> {
			YearMonth from = YearMonth.from(rs.getDate("period_from").toLocalDate());
			YearMonth to = YearMonth.from(rs.getDate("period_to").toLocalDate());
			String period = from.equals(to) ? month(to) : month(from) + " à " + month(to); // un mois, ou un trimestre
			all.add(deadline(to.plusMonths(1).atEndOfMonth(), "TVA", "TVA " + period, rs.getBigDecimal("to_pay"), today));
		});
		return all.stream()
			.filter(d -> !d.dueOn().isAfter(until))
			.sorted(Comparator.comparing(Deadline::dueOn).thenComparing(Deadline::label))
			.toList();
	}

	private static String month(YearMonth m) {
		return "%02d/%d".formatted(m.getMonthValue(), m.getYear());
	}

	private static Deadline deadline(LocalDate dueOn, String kind, String label, BigDecimal amount, LocalDate today) {
		return new Deadline(dueOn, kind, label, amount.setScale(2).toPlainString(), dueOn.isBefore(today));
	}

	// Solde débiteur (débit − crédit) des comptes donnés, jusqu'à la date.
	private String debit(LocalDate at, String... accounts) {
		return balance(at, accounts).toPlainString();
	}

	// Solde créditeur (crédit − débit) : ce qu'on doit.
	private String credit(LocalDate at, String... accounts) {
		return balance(at, accounts).negate().toPlainString();
	}

	BigDecimal balance(LocalDate at, String... accounts) {
		String in = String.join(",", java.util.Collections.nCopies(accounts.length, "?"));
		Object[] args = new Object[accounts.length + 1];
		System.arraycopy(accounts, 0, args, 0, accounts.length);
		args[accounts.length] = Date.valueOf(at);
		return jdbc.queryForObject("""
				SELECT coalesce(sum(l.debit - l.credit), 0) FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code IN (%s) AND e.entry_date <= ?""".formatted(in), BigDecimal.class, args).setScale(2);
	}

}
