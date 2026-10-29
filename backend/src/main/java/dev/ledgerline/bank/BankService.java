package dev.ledgerline.bank;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.bank.BankDtos.AutoMatchResult;
import dev.ledgerline.bank.BankDtos.BookLine;
import dev.ledgerline.bank.BankDtos.ImportResult;
import dev.ledgerline.bank.BankDtos.Reconciliation;
import dev.ledgerline.bank.BankDtos.StatementLineResponse;
import dev.ledgerline.bank.StatementCsv.InvalidStatement;
import dev.ledgerline.bank.StatementCsv.Line;

// Rapprochement bancaire : le relevé de la banque face au compte 5141 Banques.
// shortcut: le relevé est supposé commencer à l'ouverture du compte (solde 0) : son solde = somme des lignes importées.
// Pour un compte déjà ancien, importer d'abord une ligne « Solde initial ».
@Service
@Transactional
public class BankService {

	static final String BANK_ACCOUNT = "5141";

	// Le pointage automatique cherche l'écriture à 7 jours au plus de l'opération de la banque.
	static final int AUTO_MATCH_DAYS = 7;

	private static final LocalDate FOREVER = LocalDate.of(9999, 12, 31);

	private final BankStatementLineRepository lines;

	// Les comptes possibles pour une opération que seule la banque connaît, selon le sens de l'argent.
	static final Set<String> CHARGES = Set.of("6147", "6311"); // frais bancaires, agios

	static final Set<String> INCOME = Set.of("7381"); // intérêts reçus

	private final JdbcTemplate jdbc;

	private final Bookkeeper bookkeeper;

	public BankService(BankStatementLineRepository lines, JdbcTemplate jdbc, Bookkeeper bookkeeper) {
		this.lines = lines;
		this.jdbc = jdbc;
		this.bookkeeper = bookkeeper;
	}

	// Frais, agios ou intérêts reçus : l'écriture est créée depuis la ligne du relevé, puis pointée avec elle.
	// Le compte doit aller avec le sens : une sortie d'argent est une charge, une entrée un produit.
	public StatementLineResponse book(Long statementLineId, String account) {
		BankStatementLine line = lock(statementLineId);
		if (line.getJournalLineId() != null) {
			throw new BusinessRuleException("Cette opération est déjà pointée : elle a déjà son écriture.");
		}
		if (!(line.getAmount().signum() < 0 ? CHARGES : INCOME).contains(account)) {
			throw new BusinessRuleException(line.getAmount().signum() < 0
					? "Une sortie d'argent se passe en 6147 (frais) ou 6311 (agios)."
					: "Une entrée d'argent se passe en 7381 (intérêts reçus).");
		}
		line.match(bookkeeper.bankOperation(line.getId(), line.getValueDate(), line.getLabel(), line.getAmount(), account));
		lines.flush();
		return StatementLineResponse.from(line);
	}

	// Import idempotent : réimporter le même relevé (ou un relevé qui chevauche le précédent) n'ajoute rien en double.
	// Deux opérations identiques le même jour (deux frais de 5,00) sont pourtant possibles : on compte les
	// occurrences, et on n'importe que celles qui dépassent ce qui est déjà en base.
	// Tout ou rien : une ligne illisible et rien n'est importé.
	public ImportResult importStatement(String csv) {
		List<Line> parsed;
		try {
			parsed = StatementCsv.parse(csv);
		} catch (InvalidStatement e) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
		}
		Map<Line, Integer> seen = new HashMap<>();
		int imported = 0;
		for (Line l : parsed) {
			int occurrence = seen.merge(l, 1, Integer::sum);
			if (occurrence > lines.countByValueDateAndLabelAndAmount(l.date(), l.label(), l.amount())) {
				lines.save(new BankStatementLine(l.date(), l.label(), l.amount()));
				imported++;
			}
		}
		return new ImportResult(imported, parsed.size() - imported);
	}

	@Transactional(readOnly = true)
	public List<StatementLineResponse> statement(LocalDate from, LocalDate to) {
		return lines.findByValueDateBetweenOrderByValueDateAscIdAsc(from, to).stream()
			.map(StatementLineResponse::from)
			.toList();
	}

	// Pointer à la main : la ligne du relevé et l'écriture 5141 doivent avoir le même montant, dans le même sens.
	// Une écriture ne se pointe qu'une fois (la base le garantit aussi : UNIQUE sur journal_line_id).
	public StatementLineResponse match(Long statementLineId, Long journalLineId) {
		BankStatementLine line = lock(statementLineId);
		if (line.getJournalLineId() != null) {
			throw new BusinessRuleException("Cette opération de la banque est déjà pointée : dépointe-la d'abord.");
		}
		BookLine book = bookLine(journalLineId);
		if (new BigDecimal(book.amount()).compareTo(line.getAmount()) != 0) {
			throw new BusinessRuleException("Montants différents : %s à la banque, %s en comptabilité."
				.formatted(line.getAmount().toPlainString(), book.amount()));
		}
		if (lines.existsByJournalLineId(journalLineId)) {
			throw new BusinessRuleException("Cette écriture est déjà pointée avec une autre opération de la banque.");
		}
		line.match(journalLineId);
		lines.flush(); // l'état de rapprochement relit en SQL : le pointage doit déjà être en base
		return StatementLineResponse.from(line);
	}

	public StatementLineResponse unmatch(Long statementLineId) {
		BankStatementLine line = lock(statementLineId);
		line.unmatch();
		lines.flush();
		return StatementLineResponse.from(line);
	}

	// Pointage automatique, prudent : une opération de la banque n'est pointée que si UNE SEULE écriture libre
	// a le même montant à 7 jours au plus. S'il y en a plusieurs (deux virements de 500), c'est à l'humain de choisir.
	public AutoMatchResult autoMatch(LocalDate at) {
		List<BookLine> free = unmatchedBook(at.plusDays(AUTO_MATCH_DAYS), FOREVER);
		Set<Long> taken = new HashSet<>();
		int matched = 0;
		for (BankStatementLine line : lines.findByValueDateLessThanEqualOrderByValueDateAscIdAsc(at)) {
			if (line.getJournalLineId() != null) {
				continue;
			}
			List<BookLine> candidates = free.stream()
				.filter(b -> !taken.contains(b.id()))
				.filter(b -> new BigDecimal(b.amount()).compareTo(line.getAmount()) == 0)
				.filter(b -> Math.abs(ChronoUnit.DAYS.between(b.date(), line.getValueDate())) <= AUTO_MATCH_DAYS)
				.toList();
			if (candidates.size() == 1) {
				line.match(candidates.get(0).id());
				taken.add(candidates.get(0).id());
				matched++;
			}
		}
		lines.flush();
		return new AutoMatchResult(matched);
	}

	// L'état de rapprochement à une date. Une paire ne compte comme pointée que si ses DEUX côtés sont à cette date
	// ou avant (un chèque remis le 30/10 et crédité le 02/11 est encore « en attente » au 31/10).
	// Les paires pointées ont le même montant des deux côtés : elles s'annulent. Donc si tout va bien,
	// solde du relevé − son non-pointé = solde 5141 − son non-pointé.
	@Transactional(readOnly = true)
	public Reconciliation reconciliation(LocalDate at) {
		BigDecimal statementBalance = jdbc.queryForObject(
				"SELECT coalesce(sum(amount), 0) FROM bank_statement_line WHERE value_date <= ?", BigDecimal.class, Date.valueOf(at))
			.setScale(2);
		BigDecimal bookBalance = jdbc.queryForObject("""
				SELECT coalesce(sum(l.debit - l.credit), 0) FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code = ? AND e.entry_date <= ?""", BigDecimal.class, BANK_ACCOUNT, Date.valueOf(at))
			.setScale(2);
		List<StatementLineResponse> unmatchedStatement = jdbc.query("""
				SELECT b.id, b.value_date, b.label, b.amount, b.journal_line_id IS NOT NULL AS matched
				FROM bank_statement_line b
				LEFT JOIN journal_line l ON l.id = b.journal_line_id LEFT JOIN journal_entry e ON e.id = l.entry_id
				WHERE b.value_date <= ? AND (b.journal_line_id IS NULL OR e.entry_date > ?)
				ORDER BY b.value_date, b.id""", (rs, i) -> new StatementLineResponse(rs.getLong("id"),
				rs.getDate("value_date").toLocalDate(), rs.getString("label"), rs.getBigDecimal("amount").toPlainString(),
				rs.getBoolean("matched")), Date.valueOf(at), Date.valueOf(at));
		List<BookLine> unmatchedBook = unmatchedBook(at, at);
		BigDecimal statementSide = statementBalance.subtract(sum(unmatchedStatement.stream().map(l -> new BigDecimal(l.amount())).toList()));
		BigDecimal bookSide = bookBalance.subtract(sum(unmatchedBook.stream().map(l -> new BigDecimal(l.amount())).toList()));
		return new Reconciliation(at, statementBalance.toPlainString(), bookBalance.toPlainString(),
				statementBalance.subtract(bookBalance).toPlainString(), unmatchedStatement, unmatchedBook,
				statementSide.compareTo(bookSide) == 0);
	}

	// Les écritures 5141 jusqu'à « at », sans opération de la banque pointée datée au plus tard « matchedBy ».
	// matchedBy = FOREVER : pas pointées du tout (candidates pour le pointage).
	private List<BookLine> unmatchedBook(LocalDate at, LocalDate matchedBy) {
		return jdbc.query("""
				SELECT l.id, e.entry_date, e.label, l.debit - l.credit AS amount
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code = ? AND e.entry_date <= ?
				  AND NOT EXISTS (SELECT 1 FROM bank_statement_line b WHERE b.journal_line_id = l.id AND b.value_date <= ?)
				ORDER BY e.entry_date, l.id""", (rs, i) -> new BookLine(rs.getLong("id"),
				rs.getDate("entry_date").toLocalDate(), rs.getString("label"), rs.getBigDecimal("amount").setScale(2).toPlainString()),
				BANK_ACCOUNT, Date.valueOf(at), Date.valueOf(matchedBy));
	}

	// Les écritures 5141 libres jusqu'à une date (pour choisir à la main avec quoi pointer).
	@Transactional(readOnly = true)
	public List<BookLine> freeBookLines(LocalDate at) {
		return unmatchedBook(at, FOREVER);
	}

	private BookLine bookLine(Long journalLineId) {
		return jdbc.query("""
				SELECT l.id, e.entry_date, e.label, l.debit - l.credit AS amount
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.id = ? AND l.account_code = ?""", (rs, i) -> new BookLine(rs.getLong("id"),
				rs.getDate("entry_date").toLocalDate(), rs.getString("label"), rs.getBigDecimal("amount").setScale(2).toPlainString()),
				journalLineId, BANK_ACCOUNT).stream().findFirst()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Écriture du compte 5141 introuvable."));
	}

	private BankStatementLine lock(Long id) {
		return lines.findByIdForUpdate(id)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Opération de la banque introuvable."));
	}

	private static BigDecimal sum(List<BigDecimal> amounts) {
		return amounts.stream().reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
	}

}
