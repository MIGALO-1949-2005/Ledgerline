package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.sales.Totals;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;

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

	// En retard = échéance dépassée. shortcut: le « reste à payer » arrive avec les paiements fournisseurs (12b).
	public boolean isOverdue(LocalDate today) {
		return today.isAfter(dueOn);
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
