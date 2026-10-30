package dev.ledgerline.accounting;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.Csv;
import dev.ledgerline.accounting.JournalEntry.Journal;
import dev.ledgerline.invoicing.Invoice;
import dev.ledgerline.invoicing.InvoiceRepository;
import dev.ledgerline.invoicing.Payment;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.purchasing.PurchaseOrderRepository;
import dev.ledgerline.purchasing.SupplierInvoice;
import dev.ledgerline.purchasing.SupplierInvoiceRepository;

// Les états comptables (journal, grand livre, balance) et le rattrapage des documents d'avant la comptabilité.
@Service
public class AccountingService {

	public record LineResponse(String accountCode, String accountName, String debit, String credit) {
	}

	public record EntryResponse(Long id, Journal journal, String journalTitle, LocalDate date, String label,
			List<LineResponse> lines) {
	}

	// balance = cumul (débit − crédit) depuis le début : positif = solde débiteur, négatif = créditeur.
	public record LedgerLine(LocalDate date, Journal journal, String label, String debit, String credit, String balance) {
	}

	public record Ledger(String accountCode, String accountName, LocalDate from, LocalDate to, String opening,
			List<LedgerLine> lines, String totalDebit, String totalCredit, String closing) {
	}

	public record TrialRow(String accountCode, String accountName, String debit, String credit, String debitBalance,
			String creditBalance) {
	}

	// Dans une balance juste, total débit = total crédit, et total soldes débiteurs = total soldes créditeurs.
	public record TrialBalance(LocalDate from, LocalDate to, List<TrialRow> rows, String totalDebit, String totalCredit,
			String totalDebitBalance, String totalCreditBalance) {
	}

	public record CatchUp(int documents) {
	}

	public record Account(String code, String name) {
	}

	private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

	private final JournalEntryRepository entries;

	private final InvoiceRepository invoices;

	private final PurchaseOrderRepository purchases;

	private final SupplierInvoiceRepository supplierInvoices;

	private final Bookkeeper bookkeeper;

	private final JdbcTemplate jdbc;

	public AccountingService(JournalEntryRepository entries, InvoiceRepository invoices, PurchaseOrderRepository purchases,
			Bookkeeper bookkeeper, JdbcTemplate jdbc, SupplierInvoiceRepository supplierInvoices) {
		this.supplierInvoices = supplierInvoices;
		this.entries = entries;
		this.invoices = invoices;
		this.purchases = purchases;
		this.bookkeeper = bookkeeper;
		this.jdbc = jdbc;
	}

	// Passe l'écriture de chaque document qui n'en a pas encore (ceux d'avant l'étape 11c). On peut le relancer
	// sans risque : un document déjà écrit est ignoré. shortcut: tout est chargé en mémoire, suffisant ici.
	@Transactional
	public CatchUp catchUp() {
		long before = entries.count();
		for (Invoice i : invoices.findAll(Sort.by("issuedOn", "id"))) {
			bookkeeper.invoiceIssued(i);
			for (Payment p : i.getPayments()) {
				bookkeeper.paymentReceived(i, p);
				if (p.getEffectStatus() == Payment.EffectStatus.ENCAISSE) {
					bookkeeper.effectCleared(p);
				} else if (p.getEffectStatus() == Payment.EffectStatus.IMPAYE) {
					bookkeeper.effectBounced(p);
				}
			}
			if (i.getCreditNote() != null) {
				bookkeeper.creditNoteIssued(i);
			}
		}
		for (PurchaseOrder p : purchases.findAll(Sort.by("receivedAt", "id"))) {
			if (p.getStatus() == PurchaseOrder.Status.RECUE) {
				bookkeeper.purchaseReceived(p);
			}
		}
		for (SupplierInvoice f : supplierInvoices.allByDueDate()) {
			f.getPayments().forEach(bookkeeper::supplierPaid);
		}
		entries.flush();
		return new CatchUp((int) (entries.count() - before));
	}

	@Transactional(readOnly = true)
	public List<EntryResponse> journal(Journal journal, LocalDate from, LocalDate to) {
		Map<String, String> names = accountNames();
		List<JournalEntry> found = journal == null
				? entries.findByEntryDateBetweenOrderByEntryDateAscIdAsc(from, to)
				: entries.findByJournalAndEntryDateBetweenOrderByEntryDateAscIdAsc(journal, from, to);
		return found.stream()
			.map(e -> new EntryResponse(e.getId(), e.getJournal(), e.getJournal().title(), e.getEntryDate(), e.getLabel(),
					e.getLines().stream()
						.map(l -> new LineResponse(l.getAccountCode(), names.get(l.getAccountCode()),
								text(l.getDebit()), text(l.getCredit())))
						.toList()))
			.toList();
	}

	// Grand livre d'un compte : solde d'ouverture (tout ce qui précède « from »), puis chaque mouvement avec le solde cumulé.
	@Transactional(readOnly = true)
	public Ledger ledger(String account, LocalDate from, LocalDate to) {
		String name = accountNames().get(account);
		if (name == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte inconnu : " + account + ".");
		}
		BigDecimal opening = jdbc.queryForObject("""
				SELECT coalesce(sum(l.debit - l.credit), 0) FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code = ? AND e.entry_date < ?""", BigDecimal.class, account, Date.valueOf(from));
		List<LedgerLine> lines = new ArrayList<>();
		BigDecimal[] running = { opening.setScale(2), ZERO, ZERO }; // solde, total débit, total crédit
		jdbc.query("""
				SELECT e.entry_date, e.journal, e.label, l.debit, l.credit
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id
				WHERE l.account_code = ? AND e.entry_date BETWEEN ? AND ?
				ORDER BY e.entry_date, e.id, l.position""", rs -> {
			BigDecimal debit = rs.getBigDecimal("debit");
			BigDecimal credit = rs.getBigDecimal("credit");
			running[0] = running[0].add(debit).subtract(credit);
			running[1] = running[1].add(debit);
			running[2] = running[2].add(credit);
			lines.add(new LedgerLine(rs.getDate("entry_date").toLocalDate(), Journal.valueOf(rs.getString("journal")),
					rs.getString("label"), text(debit), text(credit), text(running[0])));
		}, account, Date.valueOf(from), Date.valueOf(to));
		return new Ledger(account, name, from, to, text(opening), lines, text(running[1]), text(running[2]), text(running[0]));
	}

	// Balance : pour chaque compte mouvementé sur la période, total débit, total crédit et solde.
	@Transactional(readOnly = true)
	public TrialBalance trialBalance(LocalDate from, LocalDate to) {
		List<TrialRow> rows = jdbc.query("""
				SELECT a.code, a.name, sum(l.debit) AS debit, sum(l.credit) AS credit
				FROM journal_line l JOIN journal_entry e ON e.id = l.entry_id JOIN account a ON a.code = l.account_code
				WHERE e.entry_date BETWEEN ? AND ?
				GROUP BY a.code, a.name ORDER BY a.code""", (rs, i) -> {
			BigDecimal debit = rs.getBigDecimal("debit");
			BigDecimal credit = rs.getBigDecimal("credit");
			BigDecimal balance = debit.subtract(credit);
			return new TrialRow(rs.getString("code"), rs.getString("name"), text(debit), text(credit),
					text(balance.max(ZERO)), text(balance.negate().max(ZERO)));
		}, Date.valueOf(from), Date.valueOf(to));
		return new TrialBalance(from, to, rows, sum(rows, TrialRow::debit), sum(rows, TrialRow::credit),
				sum(rows, TrialRow::debitBalance), sum(rows, TrialRow::creditBalance));
	}

	// Pour l'expert-comptable : une ligne par mouvement, triées comme le journal (date, écriture, position).
	@Transactional(readOnly = true)
	public byte[] journalCsv(LocalDate from, LocalDate to) {
		List<List<String>> rows = new ArrayList<>();
		for (EntryResponse e : journal(null, from, to)) {
			for (LineResponse l : e.lines()) {
				rows.add(List.of(Csv.date(e.date()), e.journal().name(), String.valueOf(e.id()), e.label(), l.accountCode(),
						l.accountName(), Csv.decimal(l.debit()), Csv.decimal(l.credit())));
			}
		}
		return Csv.of(List.of("Date", "Journal", "Pièce", "Libellé", "Compte", "Intitulé", "Débit", "Crédit"), rows);
	}

	// La balance de la période, avec la ligne des totaux (débit = crédit : le contrôle de l'expert-comptable).
	@Transactional(readOnly = true)
	public byte[] trialBalanceCsv(LocalDate from, LocalDate to) {
		TrialBalance b = trialBalance(from, to);
		List<List<String>> rows = new ArrayList<>(b.rows().stream()
			.map(r -> List.of(r.accountCode(), r.accountName(), Csv.decimal(r.debit()), Csv.decimal(r.credit()),
					Csv.decimal(r.debitBalance()), Csv.decimal(r.creditBalance())))
			.toList());
		rows.add(List.of("", "Totaux", Csv.decimal(b.totalDebit()), Csv.decimal(b.totalCredit()),
				Csv.decimal(b.totalDebitBalance()), Csv.decimal(b.totalCreditBalance())));
		return Csv.of(List.of("Compte", "Intitulé", "Débit", "Crédit", "Solde débiteur", "Solde créditeur"), rows);
	}

	public List<Account> accounts() {
		return jdbc.query("SELECT code, name FROM account ORDER BY code", (rs, i) -> new Account(rs.getString(1), rs.getString(2)));
	}

	private Map<String, String> accountNames() {
		return jdbc.query("SELECT code, name FROM account", (rs, i) -> Map.entry(rs.getString(1), rs.getString(2)))
			.stream()
			.collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
	}

	private static String sum(List<TrialRow> rows, Function<TrialRow, String> amount) {
		return text(rows.stream().map(r -> new BigDecimal(amount.apply(r))).reduce(ZERO, BigDecimal::add));
	}

	private static String text(BigDecimal amount) {
		return amount.setScale(2).toPlainString();
	}

}
