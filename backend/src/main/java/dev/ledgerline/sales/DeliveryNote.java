package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

// Un bon de livraison (BL) : ce qui part chez le client un jour donné, pour une commande.
@Entity
public class DeliveryNote {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private SalesOrder salesOrder;

	private LocalDate deliveredOn;

	// La facture qui a facturé ce BL (simple id : la facturation dépend des livraisons, pas l'inverse).
	private Long invoiceId;

	@OneToMany(mappedBy = "deliveryNote", cascade = CascadeType.ALL)
	@OrderBy("id")
	private List<DeliveryLine> lines = new ArrayList<>();

	protected DeliveryNote() {
	}

	DeliveryNote(SalesOrder salesOrder, LocalDate deliveredOn) {
		this.salesOrder = salesOrder;
		this.deliveredOn = deliveredOn;
	}

	void add(QuoteLine line, BigDecimal quantity) {
		lines.add(new DeliveryLine(this, line, quantity));
	}

	public void markInvoiced(Long invoiceId) {
		this.invoiceId = invoiceId;
	}

	public String number() {
		return "BL-%05d".formatted(id);
	}

	public Long getId() {
		return id;
	}

	public SalesOrder getSalesOrder() {
		return salesOrder;
	}

	public LocalDate getDeliveredOn() {
		return deliveredOn;
	}

	public Long getInvoiceId() {
		return invoiceId;
	}

	public List<DeliveryLine> getLines() {
		return lines;
	}

}
