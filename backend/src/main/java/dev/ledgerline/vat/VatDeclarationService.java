package dev.ledgerline.vat;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.vat.VatService.VatReport;

// Déclarer la TVA d'une période (finie), puis la payer. Chaque période commence après la précédente déclarée :
// pas de chevauchement, et le crédit de TVA reporté (3456) reste juste.
@Service
@Transactional
public class VatDeclarationService {

	// dueOn : à déclarer et payer avant la fin du mois qui suit la période (régime mensuel ou trimestriel).
	public record Declaration(Long id, LocalDate from, LocalDate to, String collected, String deductible, String creditUsed,
			String toPay, String newCredit, LocalDate dueOn, LocalDate paidOn) {
	}

	private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final VatService vat;

	private final JdbcTemplate jdbc;

	private final Bookkeeper bookkeeper;

	private final Clock clock;

	public VatDeclarationService(VatService vat, JdbcTemplate jdbc, Bookkeeper bookkeeper, Clock clock) {
		this.vat = vat;
		this.jdbc = jdbc;
		this.bookkeeper = bookkeeper;
		this.clock = clock;
	}

	public Declaration declare(LocalDate from, LocalDate to) {
		if (!to.isBefore(LocalDate.now(clock))) {
			throw new BusinessRuleException("On déclare une période terminée : le %s doit être passé.".formatted(to.format(DAY)));
		}
		jdbc.execute("LOCK TABLE vat_declaration IN EXCLUSIVE MODE"); // deux déclarations en même temps : l'une attend
		LocalDate last = jdbc.queryForObject("SELECT max(period_to) FROM vat_declaration", LocalDate.class);
		if (last != null && !from.isAfter(last)) {
			throw new BusinessRuleException("Déjà déclaré jusqu'au %s : la prochaine période commence après.".formatted(last.format(DAY)));
		}
		VatReport report = vat.report(from, to);
		BigDecimal collected = new BigDecimal(report.totalCollected());
		BigDecimal deductible = new BigDecimal(report.totalDeductible());
		// Le crédit des déclarations précédentes : le solde du compte 3456.
		BigDecimal carried = jdbc.queryForObject("SELECT coalesce(sum(debit - credit), 0) FROM journal_line WHERE account_code = '3456'",
				BigDecimal.class).setScale(2);
		BigDecimal net = collected.subtract(deductible).subtract(carried);
		BigDecimal toPay = net.max(BigDecimal.ZERO).setScale(2);
		BigDecimal newCredit = net.negate().max(BigDecimal.ZERO).setScale(2);
		Long id = jdbc.queryForObject("""
				INSERT INTO vat_declaration (period_from, period_to, collected, deductible, credit_used, to_pay, new_credit)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class, Date.valueOf(from), Date.valueOf(to), collected,
				deductible, carried, toPay, newCredit);
		bookkeeper.vatDeclared(id, to, "Déclaration de TVA du %s au %s".formatted(from.format(DAY), to.format(DAY)), collected,
				deductible, carried, toPay, newCredit);
		return find(id);
	}

	public Declaration pay(Long id, LocalDate day) {
		jdbc.execute("LOCK TABLE vat_declaration IN EXCLUSIVE MODE");
		Declaration d = find(id);
		if (d.paidOn() != null) {
			throw new BusinessRuleException("Cette TVA est déjà payée (le %s).".formatted(d.paidOn().format(DAY)));
		}
		if (new BigDecimal(d.toPay()).signum() == 0) {
			throw new BusinessRuleException("Rien à payer : cette déclaration se termine en crédit de TVA.");
		}
		if (day.isAfter(LocalDate.now(clock)) || !day.isAfter(d.to())) {
			throw new BusinessRuleException("La date de paiement doit être après le %s et au plus tard aujourd'hui."
				.formatted(d.to().format(DAY)));
		}
		jdbc.update("UPDATE vat_declaration SET paid_on = ? WHERE id = ?", Date.valueOf(day), id);
		bookkeeper.vatPaid(id, day, "Paiement TVA du %s au %s".formatted(d.from().format(DAY), d.to().format(DAY)),
				new BigDecimal(d.toPay()));
		return find(id);
	}

	@Transactional(readOnly = true)
	public List<Declaration> declarations() {
		return jdbc.query(SELECT + " ORDER BY period_from DESC", VatDeclarationService::map);
	}

	private Declaration find(Long id) {
		return jdbc.query(SELECT + " WHERE id = ?", VatDeclarationService::map, id).stream().findFirst()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Déclaration introuvable."));
	}

	private static final String SELECT = """
			SELECT id, period_from, period_to, collected, deductible, credit_used, to_pay, new_credit, paid_on
			FROM vat_declaration""";

	private static Declaration map(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
		LocalDate to = rs.getDate("period_to").toLocalDate();
		return new Declaration(rs.getLong("id"), rs.getDate("period_from").toLocalDate(), to,
				rs.getBigDecimal("collected").toPlainString(), rs.getBigDecimal("deductible").toPlainString(),
				rs.getBigDecimal("credit_used").toPlainString(), rs.getBigDecimal("to_pay").toPlainString(),
				rs.getBigDecimal("new_credit").toPlainString(), YearMonth.from(to).plusMonths(1).atEndOfMonth(),
				rs.getDate("paid_on") == null ? null : rs.getDate("paid_on").toLocalDate());
	}

}
