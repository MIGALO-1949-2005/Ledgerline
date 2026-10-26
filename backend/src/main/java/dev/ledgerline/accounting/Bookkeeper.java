package dev.ledgerline.accounting;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;

import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;
import dev.ledgerline.invoicing.CreditNote;
import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.sales.Totals;

// Le « comptable » de l'appli : pour chaque document, il sait quels comptes du CGNC débiter et créditer.
// Il est appelé dans la même transaction que le document : la facture et son écriture existent ensemble ou pas du tout.
@Service
public class Bookkeeper {

	// Comptes du plan comptable marocain (CGNC) utilisés par l'appli (créés par V15__accounting.sql).
	static final String CLIENTS = "3421";
	static final String VAT_DEDUCTIBLE = "3455";
	static final String SUPPLIERS = "4411";
	static final String VAT_COLLECTED = "4455";
	static final String BANK = "5141";
	static final String CASH = "5161";
	static final String PURCHASES = "6111";
	static final String SALES = "7111";

	private final JournalEntryRepository entries;

	private final Clock clock;

	public Bookkeeper(JournalEntryRepository entries, Clock clock) {
		this.entries = entries;
		this.clock = clock;
	}

	// Facture : le client nous doit le TTC ; c'est une vente (HT) et de la TVA due à l'État.
	public void invoiceIssued(Invoice i) {
		post(new JournalEntry(Journal.VT, i.getIssuedOn(), "Facture %s – %s".formatted(i.number(), i.getPartnerName()),
				SourceType.FACTURE, i.getId())
			.debit(CLIENTS, i.getTotalInclVat())
			.credit(SALES, i.getTotalExclVat())
			.credit(VAT_COLLECTED, i.getTotalVat()));
	}

	// Paiement : l'argent arrive en banque (ou en caisse pour les espèces) ; le client nous doit d'autant moins.
	// shortcut: chèques et cartes vont directement en banque ; les effets à encaisser arrivent à l'étape 11d.
	public void paymentReceived(Invoice i, Payment p) {
		boolean cash = p.getMethod() == Payment.Method.ESPECES;
		post(new JournalEntry(cash ? Journal.CA : Journal.BQ, p.getPaidOn(),
				"Règlement %s – %s (%s)".formatted(i.number(), i.getPartnerName(), p.getMethod()), SourceType.PAIEMENT, p.getId())
			.debit(cash ? CASH : BANK, p.getAmount())
			.credit(CLIENTS, p.getAmount()));
	}

	// Avoir : l'écriture de la facture, à l'envers. La vente et la TVA sont annulées, le client ne doit plus rien.
	public void creditNoteIssued(Invoice i) {
		CreditNote c = i.getCreditNote();
		post(new JournalEntry(Journal.VT, c.getIssuedOn(), "Avoir %s sur %s – %s".formatted(c.number(), i.number(), i.getPartnerName()),
				SourceType.AVOIR, c.getId())
			.debit(SALES, c.getTotalExclVat())
			.debit(VAT_COLLECTED, c.getTotalVat())
			.credit(CLIENTS, c.getTotalInclVat()));
	}

	// Achat réceptionné : une charge (HT), de la TVA à récupérer, et une dette envers le fournisseur (TTC).
	// shortcut: l'écriture suit la réception ; la facture du fournisseur n'est pas encore saisie à part.
	public void purchaseReceived(PurchaseOrder p) {
		Totals t = Totals.of(p.getLines());
		LocalDate day = p.getReceivedAt().atZoneSameInstant(clock.getZone()).toLocalDate();
		post(new JournalEntry(Journal.AC, day, "Achat %s – %s".formatted(p.number(), p.getPartner().getName()),
				SourceType.ACHAT, p.getId())
			.debit(PURCHASES, t.exclVat())
			.debit(VAT_DEDUCTIBLE, t.vat())
			.credit(SUPPLIERS, t.inclVat()));
	}

	// Un document = une écriture, jamais deux (la contrainte UNIQUE de la base le garantit aussi).
	// Un document à 0 DH n'a rien à écrire.
	private void post(JournalEntry entry) {
		if (entry.getLines().isEmpty() || entries.existsBySourceTypeAndSourceId(entry.getSourceType(), entry.getSourceId())) {
			return;
		}
		entries.save(entry.checked());
	}

}
