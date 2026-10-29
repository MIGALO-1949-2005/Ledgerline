package dev.ledgerline.bank;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.bank.BankDtos.ImportResult;
import dev.ledgerline.bank.BankDtos.StatementLineResponse;
import dev.ledgerline.bank.StatementCsv.InvalidStatement;
import dev.ledgerline.bank.StatementCsv.Line;

@Service
@Transactional
public class BankService {

	private final BankStatementLineRepository lines;

	public BankService(BankStatementLineRepository lines) {
		this.lines = lines;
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

}
