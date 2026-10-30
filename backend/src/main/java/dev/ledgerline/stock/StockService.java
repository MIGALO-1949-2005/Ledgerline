package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.manufacturing.ManufacturingLine;
import dev.ledgerline.manufacturing.ManufacturingOrder;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseLine;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.sales.DeliveryLine;
import dev.ledgerline.sales.DeliveryNote;
import dev.ledgerline.stock.StockDtos.CountRequest;
import dev.ledgerline.stock.StockDtos.InventoryRequest;
import dev.ledgerline.stock.StockDtos.InventoryResponse;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockDtos.MoveResponse;
import dev.ledgerline.stock.StockDtos.StockLevel;

@Service
@Transactional
public class StockService {

	private final StockMoveRepository moves;

	private final ProductRepository products;

	private final InventoryRepository inventories;

	private final Clock clock;

	private final Bookkeeper bookkeeper;

	public StockService(StockMoveRepository moves, ProductRepository products, InventoryRepository inventories, Clock clock,
			Bookkeeper bookkeeper) {
		this.moves = moves;
		this.products = products;
		this.inventories = inventories;
		this.clock = clock;
		this.bookkeeper = bookkeeper;
	}

	// Inventaire : pour chaque produit compté, l'écart (compté − théorique) devient un mouvement au coût moyen,
	// qu'il ne change donc pas. Tout ou rien : un produit inconnu annule tout l'inventaire.
	// Verrous dans l'ordre des id (TreeMap) : pas d'interblocage avec une livraison ou un achat en même temps.
	public InventoryResponse inventory(InventoryRequest request) {
		Map<Long, BigDecimal> counts = new TreeMap<>();
		for (CountRequest c : request.lines()) {
			if (counts.put(c.productId(), c.counted()) != null) {
				throw new BusinessRuleException("Un produit ne se compte qu'une fois par inventaire.");
			}
		}
		Inventory inventory = inventories.save(new Inventory(LocalDate.now(clock)));
		for (Map.Entry<Long, BigDecimal> e : counts.entrySet()) {
			Product product = lock(e.getKey());
			BigDecimal expected = moves.available(product.getId());
			inventory.addLine(product, expected, e.getValue(), product.getAvgCost());
			BigDecimal difference = e.getValue().subtract(expected);
			if (difference.signum() != 0) {
				moves.save(StockMove.counted(product, difference, inventory).costing(product.getAvgCost()));
			}
		}
		moves.flush(); // la valeur du stock se calcule en SQL : les écarts doivent y être
		bookkeeper.stockCounted(inventory, stockValue());
		return InventoryResponse.from(inventory);
	}

	// Valeur de tout le stock physique au coût moyen (même calcul que la colonne « valeur » de la page Stock).
	private BigDecimal stockValue() {
		return moves.levels().stream()
			.map(row -> StockLevel.of((Product) row[0], (BigDecimal) row[1], BigDecimal.ZERO).value())
			.map(BigDecimal::new)
			.reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
	}

	@Transactional(readOnly = true)
	public List<InventoryResponse> inventories() {
		return inventories.findAllByOrderByIdDesc().stream().map(InventoryResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public List<StockLevel> levels() {
		Map<Long, BigDecimal> toDeliver = toDeliver();
		return moves.levels().stream()
			.map(row -> {
				Product p = (Product) row[0];
				return StockLevel.of(p, (BigDecimal) row[1], toDeliver.getOrDefault(p.getId(), BigDecimal.ZERO));
			})
			.toList();
	}

	// Commandé mais pas encore livré, par produit (seulement les commandes dont le stock sort à la livraison).
	private Map<Long, BigDecimal> toDeliver() {
		Map<Long, BigDecimal> result = new TreeMap<>();
		for (Object[] row : moves.toDeliver()) {
			result.put((Long) row[0], (BigDecimal) row[1]);
		}
		return result;
	}

	@Transactional(readOnly = true)
	public List<MoveResponse> history(Long productId) {
		Product product = products.findById(productId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable."));
		return moves.findTop50ByProductOrderByIdDesc(product).stream().map(MoveResponse::from).toList();
	}

	// Mouvement manuel (réception sans achat, casse, inventaire...) : valorisé au coût moyen actuel,
	// qu'il ne change donc pas. Seuls les achats et la fabrication apportent un nouveau coût.
	public MoveResponse move(MoveRequest r) {
		Product product = lock(r.productId());
		if (r.type() == StockMove.Type.OUT) {
			checkEnough(product, r.quantity());
		}
		StockMove move = new StockMove(product, r.type(), r.quantity(), r.reason().trim(), null).costing(product.getAvgCost());
		return MoveResponse.from(moves.save(move));
	}

	// Coût des marchandises vendues d'une commande = ses sorties de stock, chacune à son coût figé.
	// null si on ne le connaît pas (commande sans sortie, ou sorties faites avant le calcul des coûts).
	@Transactional(readOnly = true)
	public BigDecimal costOfOrder(Long orderId) {
		Object[] row = moves.costOfOrder(orderId).get(0);
		long outs = ((Number) row[0]).longValue();
		long costed = ((Number) row[1]).longValue();
		return outs > 0 && costed == outs ? ((BigDecimal) row[2]).setScale(2) : null;
	}

	public StockLevel setMinStock(Long productId, BigDecimal minStock) {
		Product product = lock(productId);
		product.setMinStock(minStock);
		return StockLevel.of(product, moves.available(productId), toDeliver().getOrDefault(productId, BigDecimal.ZERO));
	}

	// Appelé par DeliveryService DANS sa transaction : si un produit manque, le bon de livraison entier est annulé.
	public void takeOutForDelivery(DeliveryNote note) {
		Map<Long, BigDecimal> needed = new TreeMap<>();
		Map<Long, Product> byId = new TreeMap<>();
		for (DeliveryLine line : note.getLines()) {
			Product product = line.getQuoteLine().getProduct();
			needed.merge(product.getId(), line.getQuantity(), BigDecimal::add);
			byId.putIfAbsent(product.getId(), product);
		}
		takeOut(needed, byId, (product, quantity) -> StockMove.delivered(product, quantity, note));
	}

	// Appelé par ManufacturingService DANS sa transaction : consomme les composants, PUIS fait entrer le produit fini.
	// S'il manque un seul composant, rien ne bouge (ni sortie, ni entrée).
	public void manufacture(ManufacturingOrder order) {
		Map<Long, BigDecimal> needed = new TreeMap<>();
		Map<Long, Product> byId = new TreeMap<>();
		for (ManufacturingLine line : order.getLines()) {
			needed.put(line.getComponent().getId(), line.getQuantity());
			byId.put(line.getComponent().getId(), line.getComponent());
		}
		BigDecimal componentsCost = takeOut(needed, byId,
				(component, quantity) -> StockMove.manufactured(component, StockMove.Type.OUT, quantity, order));
		// Une unité fabriquée coûte ce qu'ont coûté ses composants : leur coût total / nombre d'unités.
		BigDecimal unitCost = Valuation.unitCostOf(componentsCost, order.getQuantity());
		Product finished = lock(order.getProduct().getId());
		enter(finished, order.getQuantity(), unitCost);
		moves.save(StockMove.manufactured(finished, StockMove.Type.IN, order.getQuantity(), order).costing(unitCost));
	}

	// Vérifie TOUT d'abord, puis sort tout : pas de sortie à moitié faite.
	// Produits triés par id (TreeMap) : on verrouille toujours dans le même ordre, ainsi deux opérations
	// simultanées ne s'attendent jamais l'une l'autre en boucle (interblocage).
	// Chaque sortie est valorisée au coût moyen du produit. Renvoie le coût total sorti.
	private BigDecimal takeOut(Map<Long, BigDecimal> needed, Map<Long, Product> byId,
			BiFunction<Product, BigDecimal, StockMove> moveFor) {
		for (Map.Entry<Long, BigDecimal> e : needed.entrySet()) {
			checkEnough(lock(e.getKey()), e.getValue());
		}
		BigDecimal total = BigDecimal.ZERO;
		for (Map.Entry<Long, BigDecimal> e : needed.entrySet()) {
			Product product = byId.get(e.getKey());
			moves.save(moveFor.apply(product, e.getValue()).costing(product.getAvgCost()));
			total = total.add(Valuation.value(e.getValue(), product.getAvgCost()));
		}
		return total;
	}

	// Appelé par PurchaseService DANS sa transaction : des articles rendus au fournisseur sortent du stock, au coût moyen.
	// S'il en manque un seul, rien ne sort (et l'avoir est annulé avec).
	public void returnToSupplier(Map<Product, BigDecimal> quantities, String reason) {
		Map<Long, BigDecimal> needed = new TreeMap<>();
		Map<Long, Product> byId = new TreeMap<>();
		quantities.forEach((product, quantity) -> {
			needed.merge(product.getId(), quantity, BigDecimal::add);
			byId.putIfAbsent(product.getId(), product);
		});
		takeOut(needed, byId, (product, quantity) -> new StockMove(product, StockMove.Type.OUT, quantity, reason, null));
	}

	// Appelé par PurchaseService DANS sa transaction : une entrée par ligne d'achat, au coût d'achat de la ligne.
	// Pas de contrôle de stock ici : une entrée ne peut jamais rendre le stock négatif.
	// Verrou par produit (trié par id) : deux réceptions simultanées ne calculent pas le coût moyen en même temps.
	public void receive(PurchaseOrder purchase) {
		List<PurchaseLine> lines = purchase.getLines().stream()
			.sorted((a, b) -> a.getProduct().getId().compareTo(b.getProduct().getId()))
			.toList();
		for (PurchaseLine line : lines) {
			Product product = lock(line.getProduct().getId());
			enter(product, line.getQuantity(), line.getUnitPrice());
			moves.save(StockMove.received(product, line.getQuantity(), purchase).costing(line.getUnitPrice()));
		}
	}

	// Met à jour le coût moyen AVANT d'enregistrer l'entrée (le stock lu est donc celui d'avant l'entrée).
	private void enter(Product locked, BigDecimal quantity, BigDecimal unitCost) {
		BigDecimal stock = moves.available(locked.getId());
		locked.setAvgCost(Valuation.averageAfterEntry(stock, locked.getAvgCost(), quantity, unitCost));
	}

	private Product lock(Long productId) {
		return products.findByIdForUpdate(productId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Produit introuvable."));
	}

	private void checkEnough(Product product, BigDecimal quantity) {
		BigDecimal available = moves.available(product.getId());
		if (quantity.compareTo(available) > 0) {
			throw new BusinessRuleException("Stock insuffisant pour %s : %s disponible(s), %s demandé(s)."
				.formatted(product.getReference(), StockDtos.qty(available), StockDtos.qty(quantity)));
		}
	}

}
