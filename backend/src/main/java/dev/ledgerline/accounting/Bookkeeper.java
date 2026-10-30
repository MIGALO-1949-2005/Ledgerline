package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.accounting.JournalEntry.SourceType;
import dev.ledgerline.assets.Depreciation;
import dev.ledgerline.assets.FixedAsset;
import dev.ledgerline.invoicing.CreditNote;
import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.payroll.Payslip;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.purchasing.SupplierCreditNote;
import dev.ledgerline.purchasing.SupplierInvoice;
import dev.ledgerline.purchasing.SupplierPayment;
import dev.ledgerline.sales.Totals;
import dev.ledgerline.stock.Inventory;

// Le « comptable » de l'appli : pour chaque document, il sait quels comptes du CGNC débiter et créditer.
// Il est appelé dans la même transaction que le document : la facture et son écriture existent ensemble ou pas du tout.
@Service
public class Bookkeeper {

	// Comptes du plan comptable marocain (CGNC) utilisés par l'appli (créés par V15__accounting.sql).
	static final String STOCK = "3111";
	static final String CLIENTS = "3421";
	static final String BILLS_RECEIVABLE = "3425";
	static final String VAT_DEDUCTIBLE = "3455";
	static final String VAT_CREDIT = "3456";
	static final String SUPPLIERS = "4411";
	static final String STAFF_DUE = "4432";
	static final String SOCIAL_SECURITY = "4441";
	static final String INCOME_TAX_DUE = "4452";
	static final String VAT_COLLECTED = "4455";
	static final String VAT_DUE = "4456";
	static final String CHEQUES_TO_CASH = "5111";
	static final String BANK = "5141";
	static final String CASH = "5161";
	static final String PURCHASES = "6111";
	static final String STOCK_CHANGE = "6114";
	static final String SALARIES = "6171";
	static final String SOCIAL_CHARGES = "6174";
	static final String DEPRECIATION_EXPENSE = "6193";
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

	// Paiement : le client nous doit d'autant moins. L'argent arrive en banque (virement, carte) ou en caisse (espèces) ;
	// un chèque attend en 5111 et une LCN en 3425 tant que la banque ne les a pas encaissés.
	public void paymentReceived(Invoice i, Payment p) {
		String label = "Règlement %s – %s (%s%s)".formatted(i.number(), i.getPartnerName(), p.getMethod(),
				p.getReference() == null ? "" : " " + p.getReference());
		Journal journal;
		String account;
		if (p.isEffect()) {
			journal = Journal.OD;
			account = effectAccount(p);
		} else if (p.getMethod() == Payment.Method.ESPECES) {
			journal = Journal.CA;
			account = CASH;
		} else {
			journal = Journal.BQ;
			account = BANK;
		}
		post(new JournalEntry(journal, p.getPaidOn(), label, SourceType.PAIEMENT, p.getId())
			.debit(account, p.getAmount())
			.credit(CLIENTS, p.getAmount()));
	}

	// Effet encaissé : la banque a crédité le compte, l'effet quitte 5111 ou 3425.
	public void effectCleared(Payment p) {
		post(new JournalEntry(Journal.BQ, p.getSettledOn(), "Encaissement %s %s – %s".formatted(p.getMethod(),
				p.getReference() == null ? "" : p.getReference(), p.getInvoice().number()), SourceType.ENCAISSEMENT, p.getId())
			.debit(BANK, p.getAmount())
			.credit(effectAccount(p), p.getAmount()));
	}

	// Effet impayé : le client nous doit de nouveau la somme. shortcut: les frais bancaires d'impayé ne sont pas comptés.
	public void effectBounced(Payment p) {
		post(new JournalEntry(Journal.OD, p.getSettledOn(), "Impayé %s %s – %s".formatted(p.getMethod(),
				p.getReference() == null ? "" : p.getReference(), p.getInvoice().number()), SourceType.IMPAYE, p.getId())
			.debit(CLIENTS, p.getAmount())
			.credit(effectAccount(p), p.getAmount()));
	}

	private static String effectAccount(Payment p) {
		return p.getMethod() == Payment.Method.LCN ? BILLS_RECEIVABLE : CHEQUES_TO_CASH;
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

	// Avoir fournisseur : l'achat à l'envers pour ce qui est retourné. On doit moins au fournisseur (4411 au débit),
	// la charge d'achat et la TVA à récupérer baissent d'autant.
	public void supplierCredited(SupplierCreditNote c) {
		SupplierInvoice f = c.getSupplierInvoice();
		post(new JournalEntry(Journal.AC, c.getIssuedOn(), "Avoir fournisseur %s sur %s – %s".formatted(c.getSupplierRef(),
				f.getSupplierRef(), f.getPartner().getName()), SourceType.AVOIR_FRS, c.getId())
			.debit(SUPPLIERS, c.getTotalInclVat())
			.credit(PURCHASES, c.getTotalExclVat())
			.credit(VAT_DEDUCTIBLE, c.getTotalVat()));
	}

	// Règlement d'un fournisseur : notre dette (4411) diminue, l'argent sort de la banque ou de la caisse.
	public void supplierPaid(SupplierPayment p) {
		boolean cash = p.getMethod() == SupplierPayment.Method.ESPECES;
		SupplierInvoice f = p.getSupplierInvoice();
		post(new JournalEntry(cash ? Journal.CA : Journal.BQ, p.getPaidOn(), "Règlement fournisseur %s – %s (%s%s)".formatted(
				f.getSupplierRef(), f.getPartner().getName(), p.getMethod(), p.getReference() == null ? "" : " " + p.getReference()),
				SourceType.REGLEMENT_FRS, p.getId())
			.debit(SUPPLIERS, p.getAmount())
			.credit(cash ? CASH : BANK, p.getAmount()));
	}

	// Inventaire : le compte de stock (3111) est recalé sur la valeur du stock compté. Les achats étant passés en
	// charges (6111), un stock qui monte réduit les charges (6114 au crédit) ; un stock qui baisse les augmente.
	// stockValue = valeur de TOUT le stock au coût moyen, juste après l'inventaire.
	public void stockCounted(Inventory inventory, BigDecimal stockValue) {
		BigDecimal change = stockValue.subtract(entries.balanceOf(STOCK));
		JournalEntry entry = new JournalEntry(Journal.OD, inventory.getCountedOn(),
				"Inventaire %s – stock de marchandises %s".formatted(inventory.number(), stockValue.toPlainString()),
				SourceType.INVENTAIRE, inventory.getId());
		post(change.signum() >= 0 ? entry.debit(STOCK, change).credit(STOCK_CHANGE, change)
				: entry.debit(STOCK_CHANGE, change.negate()).credit(STOCK, change.negate()));
	}

	// Opération que seule la banque connaît (frais, agios, intérêts reçus) : l'écriture part de la ligne du relevé.
	// amount comme au relevé : négatif = argent sorti (charge au débit, banque au crédit), positif = l'inverse.
	// Renvoie l'id de la ligne 5141 créée, pour la pointer aussitôt.
	public Long bankOperation(Long statementLineId, LocalDate day, String label, BigDecimal amount, String account) {
		if (entries.existsBySourceTypeAndSourceId(SourceType.RELEVE, statementLineId)) {
			throw new BusinessRuleException("Cette opération est déjà passée en comptabilité : pointe-la avec son écriture.");
		}
		checkOpen(day);
		JournalEntry entry = new JournalEntry(Journal.BQ, day, "Relevé – " + label, SourceType.RELEVE, statementLineId);
		entry = amount.signum() < 0 ? entry.debit(account, amount.negate()).credit(BANK, amount.negate())
				: entry.debit(BANK, amount).credit(account, amount);
		entries.save(entry.checked());
		entries.flush();
		return entry.getLines().stream().filter(l -> l.getAccountCode().equals(BANK)).findFirst().orElseThrow().getId();
	}

	// Bulletin de paie : la charge pour l'entreprise (brut + part patronale) et ce qu'elle doit en échange :
	// les cotisations à la CNSS (4441), l'IR retenu à l'État (4452), le net au salarié (4432).
	public void payslipBooked(Long payslipId, LocalDate day, String label, Payslip p) {
		post(new JournalEntry(Journal.OD, day, label, SourceType.PAIE, payslipId)
			.debit(SALARIES, p.gross())
			.debit(SOCIAL_CHARGES, p.employerContributions())
			.credit(SOCIAL_SECURITY, p.employeeContributions().add(p.employerContributions()))
			.credit(INCOME_TAX_DUE, p.ir())
			.credit(STAFF_DUE, p.net()));
	}

	// Salaire viré : la dette envers le salarié (4432) est soldée par la banque.
	public void salaryPaid(Long payslipId, LocalDate day, String label, BigDecimal net) {
		post(new JournalEntry(Journal.BQ, day, label, SourceType.SALAIRE, payslipId).debit(STAFF_DUE, net).credit(BANK, net));
	}

	// Versement du mois à la CNSS (4441) ou de l'IR retenu à l'État (4452), par la banque.
	public void payrollRemitted(Long remittanceId, boolean cnss, LocalDate day, String label, BigDecimal amount) {
		post(new JournalEntry(Journal.BQ, day, label, cnss ? SourceType.VERS_CNSS : SourceType.VERS_IR, remittanceId)
			.debit(cnss ? SOCIAL_SECURITY : INCOME_TAX_DUE, amount)
			.credit(BANK, amount));
	}

	// Déclaration de TVA : la TVA collectée (4455) et récupérable (3455) de la période sont soldées, le crédit des
	// déclarations précédentes (3456) est utilisé ; ce qui reste est dû à l'État (4456) ou devient un nouveau crédit (3456).
	public void vatDeclared(Long declarationId, LocalDate day, String label, BigDecimal collected, BigDecimal deductible,
			BigDecimal creditUsed, BigDecimal toPay, BigDecimal newCredit) {
		post(new JournalEntry(Journal.OD, day, label, SourceType.DECL_TVA, declarationId)
			.debit(VAT_COLLECTED, collected)
			.debit(VAT_CREDIT, newCredit)
			.credit(VAT_DEDUCTIBLE, deductible)
			.credit(VAT_CREDIT, creditUsed)
			.credit(VAT_DUE, toPay));
	}

	// Paiement de la TVA due, par la banque.
	public void vatPaid(Long declarationId, LocalDate day, String label, BigDecimal amount) {
		post(new JournalEntry(Journal.BQ, day, label, SourceType.PAIE_TVA, declarationId).debit(VAT_DUE, amount).credit(BANK, amount));
	}

	// Achat d'une immobilisation payé par la banque : le bien (HT) à l'actif (23xx), sa TVA récupérable (3455),
	// la banque créditée du TTC. Ce n'est pas une charge : la charge viendra de l'amortissement.
	public void assetAcquired(FixedAsset a) {
		post(new JournalEntry(Journal.BQ, a.getAcquiredOn(), "Immobilisation – " + a.getName(), SourceType.IMMO, a.getId())
			.debit(a.getCategory().assetAccount, a.getCost())
			.debit(VAT_DEDUCTIBLE, a.getVat())
			.credit(BANK, a.getCost().add(a.getVat())));
	}

	// Dotation de l'année au 31/12 : une charge (6193) et, en face, les amortissements cumulés (28xx), qui
	// viennent en moins du bien à l'actif. Ce qui reste est la valeur nette comptable.
	public void depreciationBooked(Depreciation d) {
		FixedAsset a = d.getFixedAsset();
		post(new JournalEntry(Journal.OD, LocalDate.of(d.getYear(), 12, 31), "Dotation %d – %s".formatted(d.getYear(), a.getName()),
				SourceType.AMORT, d.getId())
			.debit(DEPRECIATION_EXPENSE, d.getAmount())
			.credit(a.getCategory().depreciationAccount, d.getAmount()));
	}

	// Un document = une écriture, jamais deux (la contrainte UNIQUE de la base le garantit aussi).
	// Un document à 0 DH n'a rien à écrire.
	private void post(JournalEntry entry) {
		if (entry.getLines().isEmpty() || entries.existsBySourceTypeAndSourceId(entry.getSourceType(), entry.getSourceId())) {
			return;
		}
		checkOpen(entry.getEntryDate());
		entries.save(entry.checked());
	}

	// Une année close ne reçoit plus d'écriture : le document qui l'aurait créée est refusé (la base le refuse aussi).
	void checkOpen(LocalDate day) {
		Integer closed = entries.lastClosedYear();
		if (closed != null && day.getYear() <= closed) {
			throw new BusinessRuleException("Exercice %d clôturé : plus aucune écriture au 31/12/%d ou avant.".formatted(closed, closed));
		}
	}

}
