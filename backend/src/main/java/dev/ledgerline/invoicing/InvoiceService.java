package dev.ledgerline.invoicing;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceResponse;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceSummary;
import dev.ledgerline.invoicing.InvoiceDtos.PaymentRequest;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.sales.SalesOrderRepository;

@Service
@Transactional
public class InvoiceService {

	private final InvoiceRepository invoices;

	private final SalesOrderRepository orders;

	// L'horloge est injectée : en test on peut « se placer » à n'importe quelle date.
	private final Clock clock;

	public InvoiceService(InvoiceRepository invoices, SalesOrderRepository orders, Clock clock) {
		this.invoices = invoices;
		this.orders = orders;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public List<InvoiceSummary> list() {
		LocalDate today = LocalDate.now(clock);
		return invoices.findAllByOrderByIdDesc().stream().map(i -> InvoiceSummary.from(i, today)).toList();
	}

	@Transactional(readOnly = true)
	public InvoiceResponse get(Long id) {
		return InvoiceResponse.from(find(id), LocalDate.now(clock));
	}

	// Une commande = une facture. La contrainte UNIQUE de la base protège aussi contre le double clic.
	public InvoiceResponse invoiceOrder(Long orderId) {
		SalesOrder order = orders.findById(orderId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Commande introuvable."));
		invoices.findBySalesOrder(order).ifPresent(existing -> {
			throw new BusinessRuleException("La commande %s est déjà facturée (%s).".formatted(order.number(), existing.number()));
		});
		Invoice invoice = invoices.save(new Invoice(order, LocalDate.now(clock)));
		return InvoiceResponse.from(invoice, LocalDate.now(clock));
	}

	public InvoiceResponse pay(Long invoiceId, PaymentRequest r) {
		Invoice invoice = invoices.findByIdForUpdate(invoiceId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
		LocalDate paidOn = r.paidOn() != null ? r.paidOn() : LocalDate.now(clock);
		if (paidOn.isBefore(invoice.getIssuedOn())) {
			throw new BusinessRuleException("Un paiement ne peut pas être daté d'avant la facture.");
		}
		String reference = r.reference() == null || r.reference().isBlank() ? null : r.reference().trim();
		// "200" → 200.00 : toujours 2 décimales (sans arrondi, @Digits en garantit au plus 2).
		invoice.pay(r.amount().setScale(2), paidOn, r.method(), reference);
		invoices.flush();
		return InvoiceResponse.from(invoice, LocalDate.now(clock));
	}

	private Invoice find(Long id) {
		return invoices.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
	}

}
