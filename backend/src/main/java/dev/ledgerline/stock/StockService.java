package dev.ledgerline.stock;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.manufacturing.ManufacturingLine;
import dev.ledgerline.manufacturing.ManufacturingOrder;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseLine;
import dev.ledgerline.purchasing.PurchaseOrder;
import dev.ledgerline.sales.QuoteLine;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockDtos.MoveResponse;
import dev.ledgerline.stock.StockDtos.StockLevel;

@Service
@Transactional
public class StockService {

	private final StockMoveRepository moves;

	private final ProductRepository products;

	public StockService(StockMoveRepository moves, ProductRepository products) {
		this.moves = moves;
		this.products = products;
	}

	@Transactional(readOnly = true)
	public List<StockLevel> levels() {
		return moves.levels().stream().map(row -> StockLevel.of((Product) row[0], (BigDecimal) row[1])).toList();
	}

	@Transactional(readOnly = true)
	public List<MoveResponse> history(Long productId) {
		Product product = products.findById(productId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable."));
		return moves.findTop50ByProductOrderByIdDesc(product).stream().map(MoveResponse::from).toList();
	}

	public MoveResponse move(MoveRequest r) {
		Product product = lock(r.productId());
		if (r.type() == StockMove.Type.OUT) {
			checkEnough(product, r.quantity());
		}
		return MoveResponse.from(moves.save(new StockMove(product, r.type(), r.quantity(), r.reason().trim(), null)));
	}

	public StockLevel setMinStock(Long productId, BigDecimal minStock) {
		Product product = lock(productId);
		product.setMinStock(minStock);
		return StockLevel.of(product, moves.available(productId));
	}

	// Appelé par SalesService DANS sa transaction : si un produit manque, la commande entière est annulée.
	public void takeOutForOrder(SalesOrder order) {
		Map<Long, BigDecimal> needed = new TreeMap<>();
		Map<Long, Product> byId = new TreeMap<>();
		for (QuoteLine line : order.getQuote().getLines()) {
			needed.merge(line.getProduct().getId(), line.getQuantity(), BigDecimal::add);
			byId.putIfAbsent(line.getProduct().getId(), line.getProduct());
		}
		takeOut(needed, byId, (product, quantity) -> new StockMove(product, StockMove.Type.OUT, quantity,
				"Commande " + order.number(), order));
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
		takeOut(needed, byId,
				(component, quantity) -> StockMove.manufactured(component, StockMove.Type.OUT, quantity, order));
		moves.save(StockMove.manufactured(order.getProduct(), StockMove.Type.IN, order.getQuantity(), order));
	}

	// Vérifie TOUT d'abord, puis sort tout : pas de sortie à moitié faite.
	// Produits triés par id (TreeMap) : on verrouille toujours dans le même ordre, ainsi deux opérations
	// simultanées ne s'attendent jamais l'une l'autre en boucle (interblocage).
	private void takeOut(Map<Long, BigDecimal> needed, Map<Long, Product> byId,
			BiFunction<Product, BigDecimal, StockMove> moveFor) {
		for (Map.Entry<Long, BigDecimal> e : needed.entrySet()) {
			checkEnough(lock(e.getKey()), e.getValue());
		}
		for (Map.Entry<Long, BigDecimal> e : needed.entrySet()) {
			moves.save(moveFor.apply(byId.get(e.getKey()), e.getValue()));
		}
	}

	// Appelé par PurchaseService DANS sa transaction : une entrée par ligne d'achat.
	// Pas de contrôle de stock ici : une entrée ne peut jamais rendre le stock négatif.
	public void receive(PurchaseOrder purchase) {
		for (PurchaseLine line : purchase.getLines()) {
			moves.save(StockMove.received(line.getProduct(), line.getQuantity(), purchase));
		}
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
