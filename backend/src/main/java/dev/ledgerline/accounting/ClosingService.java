package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;

// Clôture d'un exercice (une année civile), en deux écritures au journal OD :
// 1. le 31/12, chaque compte de charges (6) et de produits (7) de l'année est remis à zéro ; la différence va en 1191 ;
// 2. le 01/01 suivant, le résultat quitte 1191 pour 1161 Report à nouveau (l'affectation la plus simple).
// Ensuite l'année est verrouillée (Bookkeeper.checkOpen et un déclencheur de la base).
@Service
@Transactional
public class ClosingService {

	public record Closing(int year, String result, String closedAt) {
	}

	static final String RESULT = "1191";
	static final String RETAINED = "1161";

	private final JournalEntryRepository entries;

	private final JdbcTemplate jdbc;

	private final Clock clock;

	public ClosingService(JournalEntryRepository entries, JdbcTemplate jdbc, Clock clock) {
		this.entries = entries;
		this.jdbc = jdbc;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<Closing> closings() {
		return jdbc.query("SELECT year, result, closed_at FROM fiscal_year_close ORDER BY year DESC",
				(rs, i) -> new Closing(rs.getInt("year"), rs.getBigDecimal("result").toPlainString(),
						rs.getObject("closed_at", java.time.OffsetDateTime.class).toString()));
	}

	// L'année à clôturer ensuite : celle qui suit la dernière close, ou la première année qui a des écritures.
	// null : rien à clôturer.
	@Transactional(readOnly = true)
	public Integer nextYear() {
		Integer closed = entries.lastClosedYear();
		if (closed != null) {
			return closed + 1;
		}
		return jdbc.queryForObject("SELECT CAST(min(extract(year FROM entry_date)) AS INT) FROM journal_entry", Integer.class);
	}

	public Closing close(int year) {
		// Verrou de la table : deux clôtures en même temps ne passent pas toutes les deux.
		jdbc.execute("LOCK TABLE fiscal_year_close IN EXCLUSIVE MODE");
		Integer expected = nextYear();
		if (expected == null || year != expected) {
			throw new BusinessRuleException(expected == null ? "Aucune écriture : rien à clôturer."
					: "Les exercices se clôturent dans l'ordre : le prochain est %d.".formatted(expected));
		}
		if (LocalDate.now(clock).getYear() <= year) {
			throw new BusinessRuleException("L'exercice %d n'est pas terminé : on le clôture à partir du 1er janvier %d."
				.formatted(year, year + 1));
		}
		LocalDate last = LocalDate.of(year, 12, 31);
		JournalEntry closing = new JournalEntry(Journal.OD, last, "Clôture de l'exercice " + year, SourceType.CLOTURE, (long) year);
		BigDecimal result = BigDecimal.ZERO.setScale(2); // produits − charges
		for (var row : jdbc.queryForList("""
				SELECT l.account_code, sum(l.debit - l.credit) AS balance
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code ~ '^[67]' AND e.entry_date BETWEEN ? AND ?
				GROUP BY l.account_code ORDER BY l.account_code""", Date.valueOf(LocalDate.of(year, 1, 1)), Date.valueOf(last))) {
			String account = (String) row.get("account_code");
			BigDecimal balance = (BigDecimal) row.get("balance"); // débit − crédit
			// Solder le compte : l'écriture inverse de son solde.
			if (balance.signum() > 0) {
				closing.credit(account, balance);
			} else {
				closing.debit(account, balance.negate());
			}
			result = result.subtract(balance);
		}
		if (result.signum() > 0) {
			closing.credit(RESULT, result); // bénéfice
		} else {
			closing.debit(RESULT, result.negate()); // perte (rien si 0)
		}
		if (!closing.getLines().isEmpty()) {
			entries.save(closing.checked());
		}
		if (result.signum() != 0) {
			JournalEntry allocation = new JournalEntry(Journal.OD, last.plusDays(1),
					"Affectation du résultat " + year + " en report à nouveau", SourceType.AFFECTATION, (long) year);
			entries.save((result.signum() > 0 ? allocation.debit(RESULT, result).credit(RETAINED, result)
					: allocation.debit(RETAINED, result.negate()).credit(RESULT, result.negate())).checked());
		}
		// Les écritures d'abord : une fois l'année marquée close, la base refuserait celle du 31/12.
		entries.flush();
		jdbc.update("INSERT INTO fiscal_year_close (year, result) VALUES (?, ?)", year, result);
		return closings().get(0);
	}

}
