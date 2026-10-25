package dev.ledgerline.invoicing;

import java.time.LocalDate;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "invoice_reminder")
public class Reminder {

	// Trois niveaux, de plus en plus fermes. Après une mise en demeure, on passe à d'autres moyens (hors appli).
	public enum Level {
		RAPPEL(1, "Rappel"), RELANCE(2, "Relance"), MISE_EN_DEMEURE(3, "Mise en demeure");

		final int rank;

		final String title;

		Level(int rank, String title) {
			this.rank = rank;
			this.title = title;
		}

		public String title() {
			return title;
		}

		static Level of(int rank) {
			return values()[rank - 1];
		}
	}

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Invoice invoice;

	// En base : 1, 2 ou 3 (plus simple à trier et à contrôler qu'un texte).
	private short level;

	private LocalDate sentOn;

	protected Reminder() {
	}

	Reminder(Invoice invoice, Level level, LocalDate sentOn) {
		this.invoice = invoice;
		this.level = (short) level.rank;
		this.sentOn = sentOn;
	}

	public Level getLevel() {
		return Level.of(level);
	}

	public LocalDate getSentOn() {
		return sentOn;
	}

}
