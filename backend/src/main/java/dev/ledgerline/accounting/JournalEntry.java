package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

// Une écriture comptable : une date, un journal, un libellé, et des lignes dont le débit total égale le crédit.
@Entity
public class JournalEntry {

	public enum Journal {
		VT("Ventes"), AC("Achats"), BQ("Banque"), CA("Caisse"), OD("Opérations diverses");

		private final String title;

		Journal(String title) {
			this.title = title;
		}

		public String title() {
			return title;
		}
	}

	public enum SourceType { FACTURE, PAIEMENT, AVOIR, ACHAT, ENCAISSEMENT, IMPAYE, REGLEMENT_FRS, INVENTAIRE, RELEVE, CLOTURE, AFFECTATION, PAIE, SALAIRE, VERS_CNSS, VERS_IR, DECL_TVA, PAIE_TVA, AVOIR_FRS, IMMO, AMORT }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	private Journal journal;

	private LocalDate entryDate;

	private String label;

	@Enumerated(EnumType.STRING)
	private SourceType sourceType;

	private Long sourceId;

	@OneToMany(mappedBy = "entry", cascade = CascadeType.ALL)
	@OrderBy("position")
	private List<JournalLine> lines = new ArrayList<>();

	protected JournalEntry() {
	}

	JournalEntry(Journal journal, LocalDate entryDate, String label, SourceType sourceType, Long sourceId) {
		this.journal = journal;
		this.entryDate = entryDate;
		this.label = label.length() <= 250 ? label : label.substring(0, 250);
		this.sourceType = sourceType;
		this.sourceId = sourceId;
	}

	// Un montant nul n'écrit pas de ligne (ex. TVA d'un produit exonéré à 0 %).
	JournalEntry debit(String account, BigDecimal amount) {
		if (amount.signum() != 0) {
			lines.add(new JournalLine(this, lines.size() + 1, account, amount, BigDecimal.ZERO));
		}
		return this;
	}

	JournalEntry credit(String account, BigDecimal amount) {
		if (amount.signum() != 0) {
			lines.add(new JournalLine(this, lines.size() + 1, account, BigDecimal.ZERO, amount));
		}
		return this;
	}

	// L'invariant de la partie double, vérifié avant d'enregistrer (la base le revérifie au COMMIT).
	// Une écriture déséquilibrée est un bug du programme, pas une erreur de l'utilisateur : d'où IllegalStateException.
	JournalEntry checked() {
		BigDecimal debit = lines.stream().map(JournalLine::getDebit).reduce(BigDecimal.ZERO, BigDecimal::add);
		BigDecimal credit = lines.stream().map(JournalLine::getCredit).reduce(BigDecimal.ZERO, BigDecimal::add);
		if (lines.size() < 2 || debit.compareTo(credit) != 0) {
			throw new IllegalStateException("Écriture déséquilibrée (%s) : débit %s ≠ crédit %s."
				.formatted(label, debit, credit));
		}
		return this;
	}

	public Long getId() {
		return id;
	}

	public Journal getJournal() {
		return journal;
	}

	public LocalDate getEntryDate() {
		return entryDate;
	}

	public String getLabel() {
		return label;
	}

	public SourceType getSourceType() {
		return sourceType;
	}

	public Long getSourceId() {
		return sourceId;
	}

	public List<JournalLine> getLines() {
		return lines;
	}

}
