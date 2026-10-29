package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

import dev.ledgerline.manufacturing.ManufacturingOrder;
import dev.ledgerline.product.Product;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.sales.DeliveryNote;
import dev.ledgerline.sales.SalesOrder;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;

// Un mouvement ne se modifie jamais : pour corriger une erreur, on fait un mouvement inverse.
@Entity
public class StockMove {

	public enum Type { IN, OUT }

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	private Product product;

	@Enumerated(EnumType.STRING)
	private Type type;

	private BigDecimal quantity;

	private String reason;

	@ManyToOne(fetch = FetchType.LAZY)
	private SalesOrder salesOrder;

	@ManyToOne(fetch = FetchType.LAZY)
	private DeliveryNote deliveryNote;

	@ManyToOne(fetch = FetchType.LAZY)
	private PurchaseOrder purchaseOrder;

	@ManyToOne(fetch = FetchType.LAZY)
	private ManufacturingOrder manufacturingOrder;

	@ManyToOne(fetch = FetchType.LAZY)
	private Inventory inventory;

	// Coût unitaire figé au moment du mouvement (null = mouvement d'avant le calcul des coûts : coût inconnu).
	private BigDecimal unitCost;

	private OffsetDateTime createdAt = OffsetDateTime.now();

	protected StockMove() {
	}

	public StockMove(Product product, Type type, BigDecimal quantity, String reason, SalesOrder salesOrder) {
		this.product = product;
		this.type = type;
		this.quantity = quantity;
		this.reason = reason;
		this.salesOrder = salesOrder;
	}

	// Sortie de stock d'un bon de livraison : rattachée aussi à sa commande (pour le coût des ventes).
	static StockMove delivered(Product product, BigDecimal quantity, DeliveryNote note) {
		StockMove move = new StockMove(product, Type.OUT, quantity,
				"Livraison %s (%s)".formatted(note.number(), note.getSalesOrder().number()), note.getSalesOrder());
		move.deliveryNote = note;
		return move;
	}

	// Entrée de stock venant d'une réception d'achat.
	static StockMove received(Product product, BigDecimal quantity, PurchaseOrder purchase) {
		StockMove move = new StockMove(product, Type.IN, quantity, "Réception " + purchase.number(), null);
		move.purchaseOrder = purchase;
		return move;
	}

	// Mouvement d'un ordre de fabrication : sortie d'un composant, ou entrée du produit fini.
	static StockMove manufactured(Product product, Type type, BigDecimal quantity, ManufacturingOrder order) {
		StockMove move = new StockMove(product, type, quantity, "Fabrication " + order.number(), null);
		move.manufacturingOrder = order;
		return move;
	}

	// Écart d'inventaire : une entrée si on a trouvé plus que prévu, une sortie s'il en manque.
	static StockMove counted(Product product, BigDecimal difference, Inventory inventory) {
		StockMove move = new StockMove(product, difference.signum() > 0 ? Type.IN : Type.OUT, difference.abs(),
				"Inventaire " + inventory.number(), null);
		move.inventory = inventory;
		return move;
	}

	StockMove costing(BigDecimal unitCost) {
		this.unitCost = unitCost;
		return this;
	}

	public BigDecimal getUnitCost() {
		return unitCost;
	}

	public Long getId() {
		return id;
	}

	public Product getProduct() {
		return product;
	}

	public Type getType() {
		return type;
	}

	public BigDecimal getQuantity() {
		return quantity;
	}

	public String getReason() {
		return reason;
	}

	public OffsetDateTime getCreatedAt() {
		return createdAt;
	}

}
