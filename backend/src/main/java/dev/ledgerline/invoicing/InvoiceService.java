package dev.ledgerline.invoicing;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.Company;
import dev.ledgerline.Csv;
import dev.ledgerline.PageResponse;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.invoicing.InvoiceDtos.CancelRequest;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceResponse;
import dev.ledgerline.invoicing.InvoiceDtos.InvoiceSummary;
import dev.ledgerline.invoicing.InvoiceDtos.OverdueInvoice;
import dev.ledgerline.invoicing.InvoiceDtos.PaymentRequest;
import dev.ledgerline.sales.DeliveryNote;
import dev.ledgerline.sales.DeliveryNoteRepository;
import dev.ledgerline.sales.SalesOrder;
import dev.ledgerline.sales.SalesOrderRepository;

@Service
@Transactional
public class InvoiceService {

	private final InvoiceRepository invoices;

	private final SalesOrderRepository orders;

	// L'horloge est injectée : en test on peut « se placer » à n'importe quelle date.
	private final Clock clock;

	private final Company company;

	private final Bookkeeper bookkeeper;

	private final DeliveryNoteRepository deliveries;

	public InvoiceService(InvoiceRepository invoices, SalesOrderRepository orders, Clock clock, Company company,
			Bookkeeper bookkeeper, DeliveryNoteRepository deliveries) {
		this.deliveries = deliveries;
		this.company = company;
		this.bookkeeper = bookkeeper;
		this.invoices = invoices;
		this.orders = orders;
		this.clock = clock;
	}

	@Transactional(readOnly = true)
	public PageResponse<InvoiceSummary> list(InvoiceFilter filter, PageRequest page) {
		LocalDate today = LocalDate.now(clock);
		return PageResponse.of(invoices.findAll(filter.toSpecification(), page), i -> InvoiceSummary.from(i, today));
	}

	// Mêmes filtres et même tri que l'écran, mais toutes les lignes d'un coup.
	// shortcut: 10 000 lignes au plus, tout en mémoire ; au-delà, écrire le fichier en flux (streaming).
	@Transactional(readOnly = true)
	public byte[] exportCsv(InvoiceFilter filter, Sort sort) {
		LocalDate today = LocalDate.now(clock);
		List<List<String>> rows = invoices.findAll(filter.toSpecification(), PageRequest.of(0, 10_000, sort)).stream()
			.map(i -> InvoiceSummary.from(i, today))
			.map(s -> List.of(s.number(), s.partnerName(), s.orderNumber(), CSV_DATE.format(s.issuedOn()),
					CSV_DATE.format(s.dueOn()), decimal(s.totalInclVat()), decimal(s.paid()), decimal(s.remaining()),
					s.status().name(), s.overdue() ? "oui" : "non"))
			.toList();
		return Csv.of(List.of("Numéro", "Client", "Commande", "Émise le", "Échéance", "Total TTC", "Payé", "Reste dû",
				"Statut", "En retard"), rows);
	}

	private static final DateTimeFormatter CSV_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	// Excel en français attend une virgule décimale : 1020.50 → 1020,50.
	private static String decimal(String amount) {
		return amount.replace('.', ',');
	}

	@Transactional(readOnly = true)
	public InvoiceResponse get(Long id) {
		return InvoiceResponse.from(find(id), LocalDate.now(clock));
	}

	// Facturer une commande :
	// - si elle a des bons de livraison, on facture ceux qui ne le sont pas encore (seulement ce qui est livré) ;
	// - sinon, une seule facture pour toute la commande, comme avant les BL.
	// Verrou sur la commande : deux clics « Facturer » ne facturent pas deux fois les mêmes livraisons.
	public InvoiceResponse invoiceOrder(Long orderId) {
		SalesOrder order = orders.findByIdForUpdate(orderId)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Commande introuvable."));
		LocalDate today = LocalDate.now(clock);
		List<DeliveryNote> pending = deliveries.findBySalesOrderAndInvoiceIdIsNullOrderById(order);
		Invoice invoice;
		if (!pending.isEmpty()) {
			Invoice ofDeliveries = invoices.save(new Invoice(order, today, pending));
			pending.forEach(n -> n.markInvoiced(ofDeliveries.getId()));
			invoice = ofDeliveries;
		} else if (!deliveries.findBySalesOrderOrderById(order).isEmpty()) {
			throw new BusinessRuleException("Rien à facturer : toutes les livraisons de %s sont déjà facturées.".formatted(order.number()));
		} else {
			invoices.findBySalesOrderOrderById(order).stream().findFirst().ifPresent(existing -> {
				throw new BusinessRuleException("La commande %s est déjà facturée (%s).".formatted(order.number(), existing.number()));
			});
			invoice = invoices.save(new Invoice(order, today));
		}
		bookkeeper.invoiceIssued(invoice);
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
		Payment payment = invoice.pay(r.amount().setScale(2), paidOn, r.method(), reference, r.dueOn());
		invoices.flush(); // le paiement reçoit son id, dont l'écriture a besoin
		bookkeeper.paymentReceived(invoice, payment);
		return InvoiceResponse.from(invoice, LocalDate.now(clock));
	}

	// Annuler une facture = émettre un avoir (la facture, elle, reste telle quelle).
	public InvoiceResponse cancel(Long invoiceId, CancelRequest r) {
		Invoice invoice = lock(invoiceId);
		invoice.cancel(LocalDate.now(clock), r.reason().trim());
		invoices.flush(); // l'avoir reçoit son numéro (AV-…) en base
		bookkeeper.creditNoteIssued(invoice);
		return InvoiceResponse.from(invoice, LocalDate.now(clock));
	}

	// Les factures en retard, la plus ancienne échéance d'abord : la liste de travail du recouvrement.
	@Transactional(readOnly = true)
	public List<OverdueInvoice> overdue() {
		LocalDate today = LocalDate.now(clock);
		InvoiceFilter toCollect = new InvoiceFilter(null, List.of(Invoice.Status.NON_PAYEE, Invoice.Status.PARTIELLE), null, null);
		return invoices.findAll(toCollect.toSpecification(), Sort.by("dueOn", "id")).stream()
			.filter(i -> i.isOverdue(today))
			.map(i -> OverdueInvoice.from(i, today))
			.toList();
	}

	public InvoiceResponse remind(Long invoiceId) {
		Invoice invoice = lock(invoiceId);
		invoice.remind(LocalDate.now(clock));
		invoices.flush();
		return InvoiceResponse.from(invoice, LocalDate.now(clock));
	}

	@Transactional(readOnly = true)
	public byte[] creditNotePdf(Long invoiceId) {
		Invoice invoice = find(invoiceId);
		if (invoice.getCreditNote() == null) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Cette facture n'a pas d'avoir.");
		}
		return LettersPdf.creditNote(company, invoice);
	}

	// L'e-mail du client de la facture (fiche Contacts), ou null s'il n'en a pas.
	@Transactional(readOnly = true)
	public String clientEmail(Long invoiceId) {
		return find(invoiceId).getSalesOrder().getQuote().getPartner().getEmail();
	}

	@Transactional(readOnly = true)
	public byte[] reminderPdf(Long invoiceId, int level) {
		Invoice invoice = find(invoiceId);
		Reminder reminder = invoice.getReminders().stream()
			.filter(r -> r.getLevel().ordinal() + 1 == level)
			.findFirst()
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Cette relance n'a pas été envoyée."));
		return LettersPdf.reminder(company, invoice, reminder);
	}

	private Invoice lock(Long id) {
		return invoices.findByIdForUpdate(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
	}

	private Invoice find(Long id) {
		return invoices.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Facture introuvable."));
	}

}
