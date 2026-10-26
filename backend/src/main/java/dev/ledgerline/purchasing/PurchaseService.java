package dev.ledgerline.purchasing;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseDtos.LineRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseRequest;
import dev.ledgerline.purchasing.PurchaseDtos.PurchaseResponse;
import dev.ledgerline.stock.StockService;

@Service
@Transactional
public class PurchaseService {

	private final PurchaseOrderRepository purchases;

	private final PartnerRepository partners;

	private final ProductRepository products;

	private final Bookkeeper bookkeeper;

	private final StockService stock;

	public PurchaseService(PurchaseOrderRepository purchases, PartnerRepository partners, ProductRepository products,
			StockService stock, Bookkeeper bookkeeper) {
		this.purchases = purchases;
		this.partners = partners;
		this.products = products;
		this.stock = stock;
		this.bookkeeper = bookkeeper;
	}

	// shortcut: une requête par achat pour ses lignes (N+1), comme pour les devis ; JOIN FETCH si la liste grossit.
	@Transactional(readOnly = true)
	public List<PurchaseResponse> list() {
		return purchases.findAllByOrderByIdDesc().stream().map(PurchaseResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public PurchaseResponse get(Long id) {
		return PurchaseResponse.from(purchases.findById(id).orElseThrow(PurchaseService::notFound));
	}

	public PurchaseResponse create(PurchaseRequest r) {
		Partner supplier = partners.findById(r.supplierId())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Fournisseur introuvable."));
		if (supplier.getType() != Partner.Type.SUPPLIER) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un achat se fait auprès d'un fournisseur, pas d'un client.");
		}
		PurchaseOrder purchase = new PurchaseOrder(supplier);
		for (LineRequest line : r.lines()) {
			Product product = products.findById(line.productId())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Produit introuvable."));
			purchase.addLine(product, line.quantity(), line.unitCost().setScale(2));
		}
		return PurchaseResponse.from(purchases.save(purchase));
	}

	public PurchaseResponse send(Long id) {
		PurchaseOrder purchase = lock(id);
		purchase.moveTo(PurchaseOrder.Status.ENVOYEE);
		return PurchaseResponse.from(purchase);
	}

	// Tout ou rien : l'achat passe à RECUE ET le stock entre, ou rien ne change.
	public PurchaseResponse receive(Long id) {
		PurchaseOrder purchase = lock(id);
		purchase.moveTo(PurchaseOrder.Status.RECUE);
		stock.receive(purchase);
		bookkeeper.purchaseReceived(purchase);
		return PurchaseResponse.from(purchase);
	}

	private PurchaseOrder lock(Long id) {
		return purchases.findByIdForUpdate(id).orElseThrow(PurchaseService::notFound);
	}

	private static ResponseStatusException notFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Achat introuvable.");
	}

}
