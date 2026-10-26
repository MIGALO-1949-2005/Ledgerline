package dev.ledgerline.sales;

import java.math.BigDecimal;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Une ligne de BL : une partie (ou la totalité) d'une ligne de la commande.
@Entity
public class DeliveryLine {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private DeliveryNote deliveryNote;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private QuoteLine quoteLine;

	private BigDecimal quantity;

	protected DeliveryLine() {
	}

	DeliveryLine(DeliveryNote deliveryNote, QuoteLine quoteLine, BigDecimal quantity) {
		this.deliveryNote = deliveryNote;
		this.quoteLine = quoteLine;
		this.quantity = quantity;
	}

	public QuoteLine getQuoteLine() {
		return quoteLine;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

}
