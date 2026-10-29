package dev.ledgerline.bank;

import java.time.LocalDate;

import jakarta.validation.constraints.NotBlank;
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

	// amount : positif = argent reçu, négatif = argent sorti. matched : déjà pointée avec une écriture 5141.
	public record StatementLineResponse(Long id, LocalDate date, String label, String amount, boolean matched) {

		static StatementLineResponse from(BankStatementLine l) {
			return new StatementLineResponse(l.getId(), l.getValueDate(), l.getLabel(), l.getAmount().toPlainString(),
					l.getJournalLineId() != null);
		}
	}

}
