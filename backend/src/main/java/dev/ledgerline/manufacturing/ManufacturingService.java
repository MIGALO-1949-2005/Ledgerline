package dev.ledgerline.manufacturing;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.manufacturing.ManufacturingDtos.BomLineRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.BomRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.BomResponse;
import dev.ledgerline.manufacturing.ManufacturingDtos.ComponentLine;
import dev.ledgerline.manufacturing.ManufacturingDtos.OrderRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.OrderResponse;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.stock.StockService;

@Service
@Transactional
public class ManufacturingService {

	private final BomLineRepository bom;

	private final ManufacturingOrderRepository orders;

	private final ProductRepository products;

	private final StockService stock;

	public ManufacturingService(BomLineRepository bom, ManufacturingOrderRepository orders, ProductRepository products,
			StockService stock) {
		this.bom = bom;
		this.orders = orders;
		this.products = products;
		this.stock = stock;
	}

	@Transactional(readOnly = true)
	public BomResponse getBom(Long productId) {
		return toResponse(product(productId));
	}

	// Remplace toute la nomenclature d'un produit.
	public BomResponse setBom(Long productId, BomRequest r) {
		Product product = product(productId);
		Set<Long> seen = new HashSet<>();
		for (BomLineRequest line : r.lines()) {
			if (!seen.add(line.componentId())) {
				throw new BusinessRuleException("Un composant apparaît deux fois : regroupe les quantités sur une seule ligne.");
			}
			if (line.componentId().equals(productId) || uses(line.componentId(), productId)) {
				throw new BusinessRuleException("Boucle impossible : %s ne peut pas entrer dans sa propre fabrication."
					.formatted(product.getReference()));
			}
		}
		bom.deleteByProductId(productId);
		for (BomLineRequest line : r.lines()) {
			bom.save(new BomLine(product, product(line.componentId()), line.quantity()));
		}
		return toResponse(product);
	}

	@Transactional(readOnly = true)
	public List<OrderResponse> list() {
		return orders.findAllByOrderByIdDesc().stream().map(OrderResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public OrderResponse get(Long id) {
		return OrderResponse.from(orders.findById(id).orElseThrow(ManufacturingService::notFound));
	}

	public OrderResponse plan(OrderRequest r) {
		Product product = product(r.productId());
		return OrderResponse.from(orders.save(new ManufacturingOrder(product, r.quantity(), bom.findByProductId(product.getId()))));
	}

	// Tout ou rien : l'ordre passe à TERMINE, les composants sortent ET le produit fini entre.
	public OrderResponse complete(Long id) {
		ManufacturingOrder order = orders.findByIdForUpdate(id).orElseThrow(ManufacturingService::notFound);
		order.complete();
		stock.manufacture(order);
		return OrderResponse.from(order);
	}

	// Le composant `componentId` utilise-t-il `productId`, directement ou à travers d'autres composants ?
	// (Parcours en profondeur de la nomenclature.) Si oui, l'ajouter créerait une boucle sans fin.
	private boolean uses(Long componentId, Long productId) {
		Deque<Long> toVisit = new ArrayDeque<>(List.of(componentId));
		Set<Long> visited = new HashSet<>();
		while (!toVisit.isEmpty()) {
			Long current = toVisit.pop();
			if (!visited.add(current)) {
				continue;
			}
			for (BomLine line : bom.findByProductId(current)) {
				Long sub = line.getComponent().getId();
				if (sub.equals(productId)) {
					return true;
				}
				toVisit.push(sub);
			}
		}
		return false;
	}

	private BomResponse toResponse(Product product) {
		List<ComponentLine> lines = bom.findByProductId(product.getId()).stream()
			.map(b -> new ComponentLine(b.getComponent().getId(), b.getComponent().getReference(),
					b.getComponent().getName(), b.getComponent().getUnit().name(), ManufacturingDtos.qty(b.getQuantity())))
			.toList();
		return new BomResponse(product.getId(), product.getReference(), product.getName(), lines);
	}

	private Product product(Long id) {
		return products.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Produit introuvable."));
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Ordre de fabrication introuvable.");
	}

}
