package dev.ledgerline.sales;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.Company;
import dev.ledgerline.sales.SalesDtos.DeliveryRequest;
import dev.ledgerline.sales.SalesDtos.Deliveries;
import dev.ledgerline.sales.SalesDtos.DeliveryLineRequest;
import dev.ledgerline.stock.StockService;

// Les livraisons d'une commande : on livre en une ou plusieurs fois, jamais plus que ce qui a été commandé.
// Depuis l'étape 13, le stock sort au BL (comme Odoo) ; avant, il sortait à la commande.
@Service
@Transactional
public class DeliveryService {

	private final SalesOrderRepository orders;

	private final DeliveryNoteRepository notes;

	private final Company company;

	private final Clock clock;

	private final StockService stock;

	public DeliveryService(SalesOrderRepository orders, DeliveryNoteRepository notes, Company company, Clock clock,
			StockService stock) {
		this.stock = stock;
		this.orders = orders;
		this.notes = notes;
		this.company = company;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public Deliveries deliveries(Long orderId) {
		SalesOrder order = orders.findById(orderId).orElseThrow(DeliveryService::orderNotFound);
		return Deliveries.from(order, notes.findBySalesOrderOrderById(order));
	}

	public Deliveries deliver(Long orderId, DeliveryRequest request) {
		// Verrou sur la commande : deux BL saisis en même temps ne peuvent pas livrer deux fois le reste.
		SalesOrder order = orders.findByIdForUpdate(orderId).orElseThrow(DeliveryService::orderNotFound);
		List<DeliveryNote> existing = new ArrayList<>(notes.findBySalesOrderOrderById(order));
		Map<Long, BigDecimal> delivered = Deliveries.deliveredByLine(existing);
		Map<Long, QuoteLine> lineById = new HashMap<>();
		order.getQuote().getLines().forEach(l -> lineById.put(l.getId(), l));

		DeliveryNote note = new DeliveryNote(order, LocalDate.now(clock));
		Set<Long> seen = new HashSet<>();
		for (DeliveryLineRequest r : request.lines()) {
			QuoteLine line = lineById.get(r.quoteLineId());
			if (line == null || !seen.add(r.quoteLineId())) {
				throw new BusinessRuleException("Ligne de commande inconnue ou en double dans le bon de livraison.");
			}
			BigDecimal remaining = line.getQuantity().subtract(delivered.getOrDefault(line.getId(), BigDecimal.ZERO));
			if (r.quantity().compareTo(remaining) > 0) {
				throw new BusinessRuleException("Trop livré pour %s : il reste %s à livrer.".formatted(
						line.getProduct().getReference(), remaining.stripTrailingZeros().toPlainString()));
			}
			note.add(line, r.quantity());
		}
		DeliveryNote saved = notes.save(note);
		// Le stock sort maintenant, à la livraison (s'il en manque, rien n'est enregistré, BL compris).
		// Les commandes d'avant l'étape 13 ont déjà fait sortir leur stock à la commande.
		if (order.isStockAtDelivery()) {
			stock.takeOutForDelivery(saved);
		}
		// Commande déjà facturée en entier, sans BL : ce BL est couvert par cette facture.
		notes.directInvoiceIds(order).stream().findFirst().ifPresent(saved::markInvoiced);
		existing.add(saved);
		return Deliveries.from(order, existing);
	}

	@Transactional(readOnly = true)
	public DeliveryNote note(Long id) {
		return notes.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Bon de livraison introuvable."));
	}

	@Transactional(readOnly = true)
	public byte[] pdf(Long id) {
		return DeliveryPdf.render(company, note(id));
	}

	private static ResponseStatusException orderNotFound() {
		return new ResponseStatusException(HttpStatus.NOT_FOUND, "Commande introuvable.");
	}

}
