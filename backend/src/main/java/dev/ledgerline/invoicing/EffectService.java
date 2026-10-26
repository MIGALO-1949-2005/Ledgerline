package dev.ledgerline.invoicing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.accounting.Bookkeeper;
import dev.ledgerline.invoicing.Payment.EffectStatus;
import dev.ledgerline.invoicing.Payment.Method;

// Le portefeuille de chèques et de LCN : ce qui est reçu mais pas encore encaissé, et ce qui en devient.
@Service
@Transactional
public class EffectService {

	// due = l'échéance est arrivée et l'effet n'est pas encore réglé : il faut s'en occuper.
	public record EffectResponse(Long paymentId, Long invoiceId, String invoiceNumber, String partnerName, Method method,
			String reference, String amount, LocalDate receivedOn, LocalDate dueOn, EffectStatus status,
			LocalDate settledOn, boolean due) {
	}

	// Totaux du portefeuille : ce qui attend, par état.
	public record Portfolio(List<EffectResponse> effects, String inHand, String deposited, String bounced) {
	}

	private final PaymentRepository payments;

	private final Bookkeeper bookkeeper;

	private final Clock clock;

	public EffectService(PaymentRepository payments, Bookkeeper bookkeeper, Clock clock) {
		this.payments = payments;
		this.bookkeeper = bookkeeper;
		this.clock = clock;
	}

	// shortcut: tout le portefeuille d'un coup, sans pagination ; suffisant pour quelques centaines d'effets.
	@Transactional(readOnly = true)
	public Portfolio portfolio(EffectStatus status) {
		LocalDate today = LocalDate.now(clock);
		List<Payment> all = payments.effects();
		List<EffectResponse> shown = all.stream()
			.filter(p -> status == null || p.getEffectStatus() == status)
			.map(p -> response(p, today))
			.toList();
		return new Portfolio(shown, total(all, EffectStatus.EN_PORTEFEUILLE), total(all, EffectStatus.REMIS),
				total(all, EffectStatus.IMPAYE));
	}

	public EffectResponse deposit(Long id) {
		Payment p = lock(id);
		p.deposit();
		return response(p, LocalDate.now(clock));
	}

	public EffectResponse clear(Long id, LocalDate on) {
		Payment p = lock(id);
		p.clear(settleDay(p, on));
		bookkeeper.effectCleared(p);
		return response(p, LocalDate.now(clock));
	}

	public EffectResponse bounce(Long id, LocalDate on) {
		Payment p = lock(id);
		p.bounce(settleDay(p, on));
		bookkeeper.effectBounced(p);
		return response(p, LocalDate.now(clock));
	}

	// Date du relevé bancaire : aujourd'hui par défaut, jamais dans le futur ni avant la réception de l'effet.
	private LocalDate settleDay(Payment p, LocalDate on) {
		LocalDate today = LocalDate.now(clock);
		LocalDate day = on != null ? on : today;
		if (day.isAfter(today) || day.isBefore(p.getPaidOn())) {
			throw new BusinessRuleException("Date invalide : entre la réception (%s) et aujourd'hui.".formatted(p.getPaidOn()));
		}
		return day;
	}

	private Payment lock(Long id) {
		return payments.findByIdForUpdate(id)
			.filter(Payment::isEffect)
			.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Chèque ou LCN introuvable."));
	}

	private static EffectResponse response(Payment p, LocalDate today) {
		Invoice i = p.getInvoice();
		boolean open = p.getEffectStatus() == EffectStatus.EN_PORTEFEUILLE || p.getEffectStatus() == EffectStatus.REMIS;
		return new EffectResponse(p.getId(), i.getId(), i.number(), i.getPartnerName(), p.getMethod(), p.getReference(),
				p.getAmount().toPlainString(), p.getPaidOn(), p.getDueOn(), p.getEffectStatus(), p.getSettledOn(),
				open && !p.getDueOn().isAfter(today));
	}

	private static String total(List<Payment> all, EffectStatus status) {
		return all.stream()
			.filter(p -> p.getEffectStatus() == status)
			.map(Payment::getAmount)
			.reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add)
			.toPlainString();
	}

}
