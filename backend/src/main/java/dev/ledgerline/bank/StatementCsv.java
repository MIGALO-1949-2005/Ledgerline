package dev.ledgerline.bank;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

// Lit le relevé CSV exporté par la banque : « date ; libellé ; montant », une opération par ligne.
// Le fichier vient de l'extérieur : chaque ligne est contrôlée, et une erreur dit laquelle (« ligne 4 : … »).
// Formats acceptés : date 31/10/2026 ou 2026-10-31 ; montant « -1 234,56 », « 1.234,56 » ou « 1234.56 ».
final class StatementCsv {

	record Line(LocalDate date, String label, BigDecimal amount) {
	}

	static final class InvalidStatement extends RuntimeException {

		InvalidStatement(String message) {
			super(message);
		}

	}

	static final int MAX_LINES = 5000;

	private static final DateTimeFormatter FRENCH = DateTimeFormatter.ofPattern("dd/MM/uuuu");

	private StatementCsv() {
	}

	static List<Line> parse(String text) {
		List<Line> lines = new ArrayList<>();
		String[] rows = text.replace("﻿", "").split("\r?\n");
		for (int i = 0; i < rows.length; i++) {
			String row = rows[i].strip();
			// Ligne vide, ou en-tête (« Date;Libellé;Montant ») : rien à lire.
			if (row.isEmpty() || (i == 0 && !Character.isDigit(row.charAt(0)))) {
				continue;
			}
			if (lines.size() == MAX_LINES) {
				throw new InvalidStatement("Relevé trop long : %d opérations au plus par import.".formatted(MAX_LINES));
			}
			lines.add(line(i + 1, cells(row)));
		}
		if (lines.isEmpty()) {
			throw new InvalidStatement("Le relevé ne contient aucune opération.");
		}
		return lines;
	}

	private static Line line(int number, List<String> cells) {
		if (cells.size() != 3) {
			throw invalid(number, "3 colonnes attendues (date ; libellé ; montant), %d trouvée(s)".formatted(cells.size()));
		}
		String label = cells.get(1).strip();
		if (label.isEmpty() || label.length() > 250) {
			throw invalid(number, "libellé vide ou trop long (250 caractères au plus)");
		}
		BigDecimal amount = amount(number, cells.get(2));
		return new Line(date(number, cells.get(0).strip()), label, amount);
	}

	private static LocalDate date(int number, String text) {
		try {
			return text.contains("/") ? LocalDate.parse(text, FRENCH) : LocalDate.parse(text);
		} catch (DateTimeParseException e) {
			throw invalid(number, "date « %s » illisible (31/10/2026 ou 2026-10-31)".formatted(text));
		}
	}

	private static BigDecimal amount(int number, String text) {
		// Espaces (y compris insécables) = séparateurs de milliers. Avec une virgule, le point l'est aussi.
		String clean = text.replaceAll("[\\s  ]", "");
		if (clean.contains(",")) {
			clean = clean.replace(".", "").replace(',', '.');
		}
		BigDecimal amount;
		try {
			amount = new BigDecimal(clean);
		} catch (NumberFormatException e) {
			throw invalid(number, "montant « %s » illisible".formatted(text.strip()));
		}
		if (amount.signum() == 0 || amount.scale() > 2 || amount.abs().compareTo(new BigDecimal("9999999999.99")) > 0) {
			throw invalid(number, "montant « %s » invalide (non nul, 2 décimales au plus)".formatted(text.strip()));
		}
		return amount.setScale(2);
	}

	// Découpe sur « ; » en respectant les guillemets : "Virement ; loyer" reste un seul libellé.
	private static List<String> cells(String row) {
		List<String> cells = new ArrayList<>();
		StringBuilder cell = new StringBuilder();
		boolean quoted = false;
		for (int i = 0; i < row.length(); i++) {
			char c = row.charAt(i);
			if (c == '"') {
				if (quoted && i + 1 < row.length() && row.charAt(i + 1) == '"') {
					cell.append('"'); // "" = un guillemet dans le texte
					i++;
				} else {
					quoted = !quoted;
				}
			} else if (c == ';' && !quoted) {
				cells.add(cell.toString());
				cell.setLength(0);
			} else {
				cell.append(c);
			}
		}
		cells.add(cell.toString());
		return cells;
	}

	private static InvalidStatement invalid(int number, String message) {
		return new InvalidStatement("Ligne %d : %s.".formatted(number, message));
	}

}
