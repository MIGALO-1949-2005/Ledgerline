package dev.ledgerline.stock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import dev.ledgerline.BusinessRuleException;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesService;

// SANS @Transactional : chaque appel au service a sa vraie transaction, comme en production.
// C'est le seul moyen de voir l'annulation (rollback) et les accès simultanés. On nettoie à la main après.
@SpringBootTest
class OrderStockTests {

	@Autowired
	private SalesService sales;

	@Autowired
	private StockService stock;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private JdbcTemplate jdbc;

	private Product product;

	private Partner client;

	@BeforeEach
	void data() {
		Product p = new Product();
		p.setReference("ORD-STK-TEST");
		p.setName("Produit commande test");
		p.setUnit(Product.Unit.PIECE);
		p.setUnitPrice(new BigDecimal("1.00"));
		p.setVatRate(new BigDecimal("20"));
		product = products.save(p);
		client = partners.save(new Partner(Partner.Type.CLIENT, "Client Commande Test", null, null, null));
		stock.move(new StockDtos.MoveRequest(product.getId(), StockMove.Type.IN, new BigDecimal("10"), "Stock de test"));
	}

	@AfterEach
	void cleanUp() {
		jdbc.update("delete from stock_move where product_id = ?", product.getId());
		jdbc.update("delete from sales_order where quote_id in (select id from quote where partner_id = ?)", client.getId());
		jdbc.update("delete from quote where partner_id = ?", client.getId());
		jdbc.update("delete from product where id = ?", product.getId());
		jdbc.update("delete from partner where id = ?", client.getId());
	}

	private Long acceptedQuote(String quantity) {
		Long id = sales.createQuote(new QuoteRequest(client.getId(),
				List.of(new LineRequest(product.getId(), new BigDecimal(quantity))))).id();
		sales.send(id);
		sales.accept(id);
		return id;
	}

	private String status(Long quoteId) {
		return jdbc.queryForObject("select status from quote where id = ?", String.class, quoteId);
	}

	@Test
	void orderTakesStockOut() {
		Long id = acceptedQuote("4");
		sales.convertToOrder(id);
		assertThat(status(id)).isEqualTo("COMMANDE");
		assertThat(stockLeft()).isEqualByComparingTo("6");
	}

	@Test
	void missingStockCancelsTheWholeOrder() {
		Long id = acceptedQuote("11");

		assertThatThrownBy(() -> sales.convertToOrder(id))
			.isInstanceOf(BusinessRuleException.class)
			.hasMessageContaining("Stock insuffisant");

		// Tout est annulé : le devis reste ACCEPTE, aucune commande, le stock n'a pas bougé.
		assertThat(status(id)).isEqualTo("ACCEPTE");
		assertThat(jdbc.queryForObject("select count(*) from sales_order where quote_id = ?", Integer.class, id)).isZero();
		assertThat(stockLeft()).isEqualByComparingTo("10");
	}

	@Test
	void twoOrdersAtTheSameTimeCannotBothTakeTheLastItems() throws Exception {
		// 10 en stock, deux commandes de 6 lancées EN MÊME TEMPS : une seule doit passer.
		Long first = acceptedQuote("6");
		Long second = acceptedQuote("6");
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		List<Future<Boolean>> results = new ArrayList<>();
		for (Long id : List.of(first, second)) {
			Callable<Boolean> order = () -> {
				start.await();
				try {
					sales.convertToOrder(id);
					return true;
				}
				catch (BusinessRuleException e) {
					return false;
				}
			};
			results.add(pool.submit(order));
		}
		start.countDown();
		int succeeded = 0;
		for (Future<Boolean> r : results) {
			succeeded += r.get() ? 1 : 0;
		}
		pool.shutdown();

		assertThat(succeeded).isEqualTo(1);
		assertThat(stockLeft()).isEqualByComparingTo("4");
	}

	private BigDecimal stockLeft() {
		return jdbc.queryForObject("""
				select coalesce(sum(case when type = 'IN' then quantity else -quantity end), 0)
				from stock_move where product_id = ?""", BigDecimal.class, product.getId());
	}

}
