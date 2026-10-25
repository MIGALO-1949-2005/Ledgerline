package dev.ledgerline.sales;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.OrderResponse;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesDtos.QuoteResponse;
import dev.ledgerline.stock.StockService;

// @Transactional : chaque méthode est un tout-ou-rien. Si une étape échoue, rien n'est enregistré.
@Service
@Transactional
public class SalesService {

	private final QuoteRepository quotes;

	private final SalesOrderRepository orders;

	private final PartnerRepository partners;

	private final ProductRepository products;

	private final StockService stock;

	public SalesService(QuoteRepository quotes, SalesOrderRepository orders, PartnerRepository partners,
			ProductRepository products, StockService stock) {
		this.quotes = quotes;
		this.orders = orders;
		this.partners = partners;
		this.products = products;
		this.stock = stock;
	}

	// shortcut: une requête par devis pour ses lignes (problème « N+1 ») ; à optimiser avec un JOIN FETCH s'il y a des milliers de devis.
	@Transactional(readOnly = true)
	public List<QuoteResponse> listQuotes() {
		return quotes.findAllByOrderByIdDesc().stream().map(this::toResponse).toList();
	}

	@Transactional(readOnly = true)
	public QuoteResponse getQuote(Long id) {
		return toResponse(find(id));
	}

	public QuoteResponse createQuote(QuoteRequest request) {
		Partner client = partners.findById(request.partnerId())
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Client introuvable."));
		if (client.getType() != Partner.Type.CLIENT) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un devis se fait pour un client, pas un fournisseur.");
		}
		Quote quote = new Quote(client);
		for (LineRequest line : request.lines()) {
			Product product = products.findById(line.productId())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Produit introuvable."));
			quote.addLine(new QuoteLine(product, line.quantity()));
		}
		return toResponse(quotes.save(quote));
	}

	public QuoteResponse send(Long id) {
		Quote quote = find(id);
		quote.moveTo(Quote.Status.ENVOYE);
		return toResponse(quote);
	}

	public QuoteResponse accept(Long id) {
		Quote quote = find(id);
		quote.moveTo(Quote.Status.ACCEPTE);
		return toResponse(quote);
	}

	// Trois changements enregistrés ensemble, ou pas du tout : état du devis, nouvelle commande, sorties de stock.
	// S'il manque du stock, takeOutForOrder lève une erreur et la transaction annule tout.
	public QuoteResponse convertToOrder(Long id) {
		Quote quote = find(id);
		quote.moveTo(Quote.Status.COMMANDE);
		SalesOrder order = orders.save(new SalesOrder(quote));
		stock.takeOutForOrder(order);
		return toResponse(quote);
	}

	@Transactional(readOnly = true)
	public List<OrderResponse> listOrders() {
		return orders.findAllByOrderByIdDesc().stream().map(OrderResponse::from).toList();
	}

	private Quote find(Long id) {
		return quotes.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Devis introuvable."));
	}

	private QuoteResponse toResponse(Quote quote) {
		return QuoteResponse.from(quote, orders.findByQuote(quote).orElse(null));
	}

}
