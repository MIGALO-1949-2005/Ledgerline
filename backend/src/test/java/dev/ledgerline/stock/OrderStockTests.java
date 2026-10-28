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
import dev.ledgerline.sales.DeliveryService;
import dev.ledgerline.sales.SalesDtos.DeliveryLineRequest;
import dev.ledgerline.sales.SalesDtos.DeliveryRequest;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesService;

// Depuis l'étape 13 : la commande réserve le stock, le bon de livraison le fait sortir.
// SANS @Transactional : chaque appel au service a sa vraie transaction, comme en production.
// C'est le seul moyen de voir l'annulation (rollback) et les accès simultanés. On nettoie à la main après.
@SpringBootTest
class OrderStockTests {

	@Autowired
	private SalesService sales;

	@Autowired
	private StockService stock;

	@Autowired
	private DeliveryService deliveries;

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
		jdbc.update("delete from delivery_line where quote_line_id in (select l.id from quote_line l join quote q on q.id = l.quote_id where q.partner_id = ?)", client.getId());
		jdbc.update("delete from delivery_note where sales_order_id in (select o.id from sales_order o join quote q on q.id = o.quote_id where q.partner_id = ?)", client.getId());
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

	// Commande passée à partir d'un devis accepté ; renvoie l'id de la commande.
	private Long order(String quantity) {
		Long quoteId = acceptedQuote(quantity);
		sales.convertToOrder(quoteId);
		return jdbc.queryForObject("select id from sales_order where quote_id = ?", Long.class, quoteId);
	}

	// Livrer toute la commande en un BL.
	private void deliverAll(Long orderId, String quantity) {
		Long line = jdbc.queryForObject(
				"select l.id from quote_line l join sales_order o on o.quote_id = l.quote_id where o.id = ?", Long.class, orderId);
		deliveries.deliver(orderId, new DeliveryRequest(List.of(new DeliveryLineRequest(line, new BigDecimal(quantity)))));
	}

	private StockDtos.StockLevel level() {
		return stock.levels().stream().filter(l -> l.productId().equals(product.getId())).findFirst().orElseThrow();
	}

	private String status(Long quoteId) {
		return jdbc.queryForObject("select status from quote where id = ?", String.class, quoteId);
	}

	@Test
	void anOrderReservesTheStockAndTheDeliveryTakesItOut() {
		Long orderId = order("4");
		// Commandé : rien ne sort encore, mais 4 sont promis → le prévu descend à 6.
		assertThat(stockLeft()).isEqualByComparingTo("10");
		assertThat(level().toDeliver()).isEqualTo("4");
		assertThat(level().forecast()).isEqualTo("6");

		deliverAll(orderId, "4");
		// Livré : le stock physique sort, plus rien n'est « à livrer ».
		assertThat(stockLeft()).isEqualByComparingTo("6");
		assertThat(level().toDeliver()).isEqualTo("0");
		assertThat(level().forecast()).isEqualTo("6");
	}

	@Test
	void missingStockCancelsTheWholeDelivery() {
		Long orderId = order("11"); // on peut commander plus que le stock : le prévu devient négatif
		assertThat(level().forecast()).isEqualTo("-1");
		assertThat(level().alert()).isEqualTo(StockDtos.Alert.RUPTURE);

		assertThatThrownBy(() -> deliverAll(orderId, "11"))
			.isInstanceOf(BusinessRuleException.class)
			.hasMessageContaining("Stock insuffisant");

		// Tout est annulé : aucun bon de livraison, le stock n'a pas bougé.
		assertThat(jdbc.queryForObject("select count(*) from delivery_note where sales_order_id = ?", Integer.class, orderId)).isZero();
		assertThat(stockLeft()).isEqualByComparingTo("10");
	}

	@Test
	void twoDeliveriesAtTheSameTimeCannotBothTakeTheLastItems() throws Exception {
		// 10 en stock, deux commandes de 6 livrées EN MÊME TEMPS : une seule livraison doit passer.
		Long first = order("6");
		Long second = order("6");
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		List<Future<Boolean>> results = new ArrayList<>();
		for (Long id : List.of(first, second)) {
			Callable<Boolean> delivery = () -> {
				start.await();
				try {
					deliverAll(id, "6");
					return true;
				}
				catch (BusinessRuleException e) {
					return false;
				}
			};
			results.add(pool.submit(delivery));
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
