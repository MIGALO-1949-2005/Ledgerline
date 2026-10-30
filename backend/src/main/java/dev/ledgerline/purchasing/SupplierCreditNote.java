package dev.ledgerline.purchasing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import dev.ledgerline.sales.Totals;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;

// Un avoir du fournisseur : des articles retournés sur sa facture. Les montants sont figés à la saisie.
@Entity
public class SupplierCreditNote {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private SupplierInvoice supplierInvoice;

	private String supplierRef;

	private LocalDate issuedOn;

	private String reason;

	private BigDecimal totalExclVat;

	private BigDecimal totalVat;

	private BigDecimal totalInclVat;

	@OneToMany(mappedBy = "creditNote", cascade = CascadeType.ALL)
	private List<SupplierCreditLine> lines = new ArrayList<>();

	protected SupplierCreditNote() {
	}

	SupplierCreditNote(SupplierInvoice invoice, String supplierRef, LocalDate issuedOn, String reason) {
		this.supplierInvoice = invoice;
		this.supplierRef = supplierRef;
		this.issuedOn = issuedOn;
		this.reason = reason;
	}

	void addLine(PurchaseLine purchaseLine, BigDecimal quantity) {
		lines.add(new SupplierCreditLine(this, purchaseLine, quantity));
	}

	// Les montants se calculent comme ceux de la facture (même arrondi ligne par ligne), une fois les lignes ajoutées.
	void computeTotals() {
		Totals t = Totals.of(lines);
		this.totalExclVat = t.exclVat();
		this.totalVat = t.vat();
		this.totalInclVat = t.inclVat();
	}

	public String number() {
		return "AVF-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public SupplierInvoice getSupplierInvoice() {
		return supplierInvoice;
	}

	public String getSupplierRef() {
		return supplierRef;
	}

	public LocalDate getIssuedOn() {
		return issuedOn;
	}

	public String getReason() {
		return reason;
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

	public List<SupplierCreditLine> getLines() {
		return lines;
	}

}
