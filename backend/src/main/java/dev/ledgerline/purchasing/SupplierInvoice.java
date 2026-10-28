package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.partner.Partner;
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

// La facture reçue du fournisseur pour un achat réceptionné. Ses montants sont ceux de l'achat, figés.
@Entity
public class SupplierInvoice {

	// Loi 69-21 : sans accord écrit, on paie au plus tard 60 jours après la facture ; avec accord, 120 jours au plus.
	static final int DEFAULT_PAYMENT_DAYS = 60;

	static final int MAX_PAYMENT_DAYS = 120;

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@OneToOne(fetch = FetchType.LAZY, optional = false)
	private PurchaseOrder purchaseOrder;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Partner partner;

	private String supplierRef;

	private LocalDate issuedOn;

	private LocalDate dueOn;

	private BigDecimal totalExclVat;

	private BigDecimal totalVat;

	private BigDecimal totalInclVat;

	@OneToMany(mappedBy = "supplierInvoice", cascade = CascadeType.ALL)
	@OrderBy("paidOn, id")
	private List<SupplierPayment> payments = new ArrayList<>();

	public enum Status { NON_PAYEE, PARTIELLE, PAYEE }

	protected SupplierInvoice() {
	}

	// dueOn null : échéance légale par défaut (60 jours).
	SupplierInvoice(PurchaseOrder purchase, String supplierRef, LocalDate issuedOn, LocalDate dueOn) {
		if (purchase.getStatus() != PurchaseOrder.Status.RECUE) {
			throw new BusinessRuleException("On saisit la facture du fournisseur une fois l'achat %s réceptionné.".formatted(purchase.number()));
		}
		LocalDate due = dueOn != null ? dueOn : issuedOn.plusDays(DEFAULT_PAYMENT_DAYS);
		if (due.isBefore(issuedOn) || due.isAfter(issuedOn.plusDays(MAX_PAYMENT_DAYS))) {
			throw new BusinessRuleException("Échéance invalide : entre la date de la facture et 120 jours après (loi 69-21).");
		}
		this.purchaseOrder = purchase;
		this.partner = purchase.getPartner();
		this.supplierRef = supplierRef;
		this.issuedOn = issuedOn;
		this.dueOn = due;
		Totals t = Totals.of(purchase.getLines());
		this.totalExclVat = t.exclVat();
		this.totalVat = t.vat();
		this.totalInclVat = t.inclVat();
	}

	public BigDecimal paid() {
		return payments.stream().map(SupplierPayment::getAmount).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
	}

	public BigDecimal remaining() {
		return totalInclVat.subtract(paid());
	}

	public Status status() {
		if (remaining().signum() == 0) {
			return Status.PAYEE;
		}
		return paid().signum() > 0 ? Status.PARTIELLE : Status.NON_PAYEE;
	}

	// En retard = échéance dépassée et pas encore tout payé.
	public boolean isOverdue(LocalDate today) {
		return today.isAfter(dueOn) && status() != Status.PAYEE;
	}

	// On ne paie jamais plus que ce qui reste dû, ni avant la date de la facture.
	public SupplierPayment pay(BigDecimal amount, LocalDate paidOn, SupplierPayment.Method method, String reference) {
		if (amount.compareTo(remaining()) > 0) {
			throw new BusinessRuleException("Paiement trop élevé : il reste %s à payer sur la facture %s.".formatted(remaining(), supplierRef));
		}
		if (paidOn.isBefore(issuedOn)) {
			throw new BusinessRuleException("Un paiement ne peut pas être daté d'avant la facture du fournisseur.");
		}
		SupplierPayment payment = new SupplierPayment(this, amount, paidOn, method, reference);
		payments.add(payment);
		return payment;
	}

	public List<SupplierPayment> getPayments() {
		return payments;
	}

	public String number() {
		return "FF-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public PurchaseOrder getPurchaseOrder() {
		return purchaseOrder;
	}

	public Partner getPartner() {
		return partner;
	}

	public String getSupplierRef() {
		return supplierRef;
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

}
