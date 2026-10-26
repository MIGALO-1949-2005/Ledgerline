package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.sales.DeliveryLine;
import dev.ledgerline.sales.DeliveryNote;
import dev.ledgerline.sales.QuoteLine;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.sales.Totals;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;

@Entity
public class Invoice {

	static final int PAYMENT_DAYS = 30;

	public enum Status { NON_PAYEE, PARTIELLE, PAYEE, ANNULEE }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	// Une commande livrée en plusieurs fois peut avoir plusieurs factures.
	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private SalesOrder salesOrder;

	// Numéros des bons de livraison facturés (« BL-00001, BL-00002 ») ; null pour une facture de toute la commande.
	private String deliveryRefs;

	private String partnerName;

	// Copie figée, comme le nom : si le client change d'ICE plus tard, la facture garde celui du jour.
	private String partnerIce;

	private LocalDate issuedOn;

	private LocalDate dueOn;

	// Totaux enregistrés une fois pour toutes : la facture garde les montants qu'elle avait à l'émission.
	private BigDecimal totalExclVat;

	private BigDecimal totalVat;

	private BigDecimal totalInclVat;

	@OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("position")
	private List<InvoiceLine> lines = new ArrayList<>();

	@OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
	@OrderBy("paidOn, id")
	private List<Payment> payments = new ArrayList<>();

	@OneToOne(mappedBy = "invoice", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
	private CreditNote creditNote;

	@OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
	@OrderBy("level")
	private List<Reminder> reminders = new ArrayList<>();

	protected Invoice() {
	}

	public Invoice(SalesOrder order, LocalDate issuedOn) {
		this.salesOrder = order;
		this.partnerName = order.getQuote().getPartner().getName();
		this.partnerIce = order.getQuote().getPartner().getIce();
		this.issuedOn = issuedOn;
		this.dueOn = issuedOn.plusDays(PAYMENT_DAYS);
		for (QuoteLine line : order.getQuote().getLines()) {
			lines.add(new InvoiceLine(this, line, line.getQuantity()));
		}
		computeTotals();
	}

	// Facture de livraisons : seulement les quantités livrées par ces BL, aux prix figés du devis.
	public Invoice(SalesOrder order, LocalDate issuedOn, List<DeliveryNote> notes) {
		this.salesOrder = order;
		this.partnerName = order.getQuote().getPartner().getName();
		this.partnerIce = order.getQuote().getPartner().getIce();
		this.issuedOn = issuedOn;
		this.dueOn = issuedOn.plusDays(PAYMENT_DAYS);
		Map<Long, BigDecimal> delivered = new HashMap<>();
		for (DeliveryNote note : notes) {
			for (DeliveryLine dl : note.getLines()) {
				delivered.merge(dl.getQuoteLine().getId(), dl.getQuantity(), BigDecimal::add);
			}
		}
		for (QuoteLine line : order.getQuote().getLines()) {
			BigDecimal quantity = delivered.get(line.getId());
			if (quantity != null) {
				lines.add(new InvoiceLine(this, line, quantity));
			}
		}
		this.deliveryRefs = notes.stream().map(DeliveryNote::number).collect(Collectors.joining(", "));
		computeTotals();
	}

	private void computeTotals() {
		Totals t = Totals.of(lines);
		this.totalExclVat = t.exclVat();
		this.totalVat = t.vat();
		this.totalInclVat = t.inclVat();
	}

	public BigDecimal paid() {
		// Un chèque ou une LCN impayé ne compte plus comme payé.
		return payments.stream().filter(Payment::counts).map(Payment::getAmount).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
	}

	// Une facture annulée par un avoir ne doit plus rien.
	public BigDecimal remaining() {
		return creditNote != null ? BigDecimal.ZERO.setScale(2) : totalInclVat.subtract(paid());
	}

	public Status status() {
		if (creditNote != null) {
			return Status.ANNULEE;
		}
		if (remaining().signum() == 0) {
			return Status.PAYEE;
		}
		return paid().signum() > 0 ? Status.PARTIELLE : Status.NON_PAYEE;
	}

	// En retard = échéance dépassée et pas encore tout payé. « today » en paramètre : facile à tester.
	public boolean isOverdue(LocalDate today) {
		return today.isAfter(dueOn) && (status() == Status.NON_PAYEE || status() == Status.PARTIELLE);
	}

	// Annuler = émettre un avoir du montant total. Seulement si rien n'a été payé : sinon il faudrait d'abord
	// rembourser le client, ce que l'appli ne gère pas.
	public CreditNote cancel(LocalDate today, String reason) {
		if (creditNote != null) {
			throw new BusinessRuleException("La facture %s est déjà annulée par l'avoir %s.".formatted(number(), creditNote.number()));
		}
		if (paid().signum() > 0) {
			throw new BusinessRuleException("La facture %s a déjà reçu %s : rembourse le client avant de l'annuler."
				.formatted(number(), paid()));
		}
		creditNote = new CreditNote(this, today, reason);
		return creditNote;
	}

	// Relancer = passer au niveau suivant (rappel → relance → mise en demeure), seulement pour une facture en retard.
	public Reminder remind(LocalDate today) {
		if (!isOverdue(today)) {
			throw new BusinessRuleException("La facture %s n'est pas en retard de paiement : pas de relance.".formatted(number()));
		}
		if (reminders.size() >= Reminder.Level.values().length) {
			throw new BusinessRuleException("La facture %s a déjà reçu une mise en demeure : plus de relance possible ici."
				.formatted(number()));
		}
		Reminder reminder = new Reminder(this, Reminder.Level.of(reminders.size() + 1), today);
		reminders.add(reminder);
		return reminder;
	}

	public Reminder lastReminder() {
		return reminders.isEmpty() ? null : reminders.get(reminders.size() - 1);
	}

	public CreditNote getCreditNote() {
		return creditNote;
	}

	public List<Reminder> getReminders() {
		return reminders;
	}

	// On ne peut jamais encaisser plus que ce qui reste dû.
	public Payment pay(BigDecimal amount, LocalDate paidOn, Payment.Method method, String reference) {
		return pay(amount, paidOn, method, reference, null);
	}

	// dueOn : échéance d'une LCN (obligatoire) ou d'un chèque (sinon payable à vue) ; ignorée pour les autres.
	public Payment pay(BigDecimal amount, LocalDate paidOn, Payment.Method method, String reference, LocalDate dueOn) {
		if (creditNote != null) {
			throw new BusinessRuleException("La facture %s est annulée par un avoir : plus de paiement possible.".formatted(number()));
		}
		if (amount.compareTo(remaining()) > 0) {
			throw new BusinessRuleException("Paiement trop élevé : il reste %s à payer sur %s.".formatted(remaining(), number()));
		}
		Payment payment = new Payment(this, amount, paidOn, method, reference, dueOn);
		payments.add(payment);
		return payment;
	}

	public String number() {
		return number(id);
	}

	public static String number(Long id) {
		return "FAC-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public SalesOrder getSalesOrder() {
		return salesOrder;
	}

	public String getPartnerName() {
		return partnerName;
	}

	public String getDeliveryRefs() {
		return deliveryRefs;
	}

	public String getPartnerIce() {
		return partnerIce;
	}

	public LocalDate getIssuedOn() {
		return issuedOn;
	}

	public LocalDate getDueOn() {
		return dueOn;
	}

	public BigDecimal getTotalExclVat() {
		return totalExclVat;
	}

	public BigDecimal getTotalVat() {
		return totalVat;
	}

	public BigDecimal getTotalInclVat() {
		return totalInclVat;
	}

	public List<InvoiceLine> getLines() {
		return lines;
	}

	public List<Payment> getPayments() {
		return payments;
	}

}
