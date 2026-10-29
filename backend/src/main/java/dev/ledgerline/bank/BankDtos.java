package dev.ledgerline.bank;

import java.time.LocalDate;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class BankDtos {

	private BankDtos() {
	}

	// Le contenu du fichier CSV, lu par le navigateur. 1 Mo au plus : un relevé de plusieurs mois tient largement.
	public record ImportRequest(
			@NotBlank(message = "Le fichier est vide.")
			@Size(max = 1_000_000, message = "Fichier trop gros (1 Mo au plus).")
			String csv) {
	}

	// skipped : lignes déjà importées lors d'un import précédent.
	public record ImportResult(int imported, int skipped) {
	}

	public record MatchRequest(@NotNull(message = "Choisis l'écriture à pointer.") Long journalLineId) {
	}

	// Passer en comptabilité une opération que seule la banque connaît : le compte CGNC choisi.
	public record BookRequest(@NotBlank(message = "Choisis le compte.") String account) {
	}

	public record AutoMatchResult(int matched) {
	}

	// Une ligne du compte 5141 Banques : amount = débit − crédit (positif = argent entré en banque, comme au relevé).
	public record BookLine(Long id, LocalDate date, String label, String amount) {
	}

	// À une date : les deux soldes, et ce qui n'est pas pointé de chaque côté.
	// reconciled : solde du relevé − son non-pointé = solde 5141 − son non-pointé (l'écart est entièrement expliqué).
	public record Reconciliation(LocalDate at, String statementBalance, String bookBalance, String difference,
			List<StatementLineResponse> unmatchedStatement, List<BookLine> unmatchedBook, boolean reconciled) {
	}

	// amount : positif = argent reçu, négatif = argent sorti. matched : déjà pointée avec une écriture 5141.
	public record StatementLineResponse(Long id, LocalDate date, String label, String amount, boolean matched) {

		static StatementLineResponse from(BankStatementLine l) {
			return new StatementLineResponse(l.getId(), l.getValueDate(), l.getLabel(), l.getAmount().toPlainString(),
					l.getJournalLineId() != null);
		}
	}

}
