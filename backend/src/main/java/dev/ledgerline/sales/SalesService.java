package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesOrderRepository.OrderInvoice;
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

	private final DeliveryNoteRepository deliveries;

	public SalesService(QuoteRepository quotes, SalesOrderRepository orders, PartnerRepository partners,
			ProductRepository products, StockService stock, DeliveryNoteRepository deliveries) {
		this.deliveries = deliveries;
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
		Quote quote = new Quote(client(request.partnerId()));
		addLines(quote, request);
		return toResponse(quotes.save(quote));
	}

	// Remplace le client et toutes les lignes d'un brouillon (les prix sont recopiés des produits du moment).
	public QuoteResponse updateQuote(Long id, QuoteRequest request) {
		Quote quote = find(id);
		quote.startEditing(client(request.partnerId()));
		// Supprime d'abord les anciennes lignes en base : sinon Hibernate insérerait les nouvelles AVANT
		// d'effacer les anciennes, et la contrainte UNIQUE (devis, position) refuserait.
		quotes.flush();
		addLines(quote, request);
		quotes.flush();
		return toResponse(quote);
	}

	private Partner client(Long partnerId) {
		Partner client = partners.findById(partnerId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Client introuvable."));
		if (client.getType() != Partner.Type.CLIENT) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un devis se fait pour un client, pas un fournisseur.");
		}
		return client;
	}

	private void addLines(Quote quote, QuoteRequest request) {
		for (LineRequest line : request.lines()) {
			Product product = products.findById(line.productId())
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Produit introuvable."));
			quote.addLine(new QuoteLine(product, line.quantity()));
		}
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
	// Le stock ne bouge pas ici : il sortira à chaque bon de livraison (étape 13).
	public QuoteResponse convertToOrder(Long id) {
		Quote quote = find(id);
		quote.moveTo(Quote.Status.COMMANDE);
		SalesOrder order = orders.save(new SalesOrder(quote));
		return toResponse(quote);
	}

	@Transactional(readOnly = true)
	public List<OrderResponse> listOrders() {
		Map<Long, List<Long>> invoicesOf = orders.invoiceIds().stream()
			.collect(Collectors.groupingBy(OrderInvoice::getOrderId,
					Collectors.mapping(OrderInvoice::getInvoiceId, Collectors.toList())));
		Map<Long, BigDecimal> delivered = new HashMap<>();
		for (Object[] row : deliveries.deliveredByQuoteLine()) {
			delivered.put((Long) row[0], (BigDecimal) row[1]);
		}
		return orders.findAllByOrderByIdDesc().stream()
			.map(o -> OrderResponse.from(o, stock.costOfOrder(o.getId()), invoicesOf.getOrDefault(o.getId(), List.of()), delivered))
			.toList();
	}

	// L'e-mail du client du devis (fiche Contacts), ou null s'il n'en a pas.
	@Transactional(readOnly = true)
	public String clientEmail(Long quoteId) {
		return find(quoteId).getPartner().getEmail();
	}

	private Quote find(Long id) {
		return quotes.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Devis introuvable."));
	}

	private QuoteResponse toResponse(Quote quote) {
		return QuoteResponse.from(quote, orders.findByQuote(quote).orElse(null));
	}

}
