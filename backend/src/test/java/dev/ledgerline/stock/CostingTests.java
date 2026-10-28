package dev.ledgerline.stock;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import dev.ledgerline.manufacturing.ManufacturingDtos.BomLineRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.BomRequest;
import dev.ledgerline.manufacturing.ManufacturingDtos.OrderRequest;
import dev.ledgerline.manufacturing.ManufacturingService;
import dev.ledgerline.partner.Partner;
import dev.ledgerline.partner.PartnerRepository;
import dev.ledgerline.product.Product;
import dev.ledgerline.product.ProductRepository;
import dev.ledgerline.purchasing.PurchaseDtos;
import dev.ledgerline.purchasing.PurchaseService;
import dev.ledgerline.sales.DeliveryService;
import dev.ledgerline.sales.SalesDtos.DeliveryLineRequest;
import dev.ledgerline.sales.SalesDtos.DeliveryRequest;
import dev.ledgerline.sales.SalesDtos.LineRequest;
import dev.ledgerline.sales.SalesDtos.OrderResponse;
import dev.ledgerline.sales.SalesDtos.QuoteRequest;
import dev.ledgerline.sales.SalesService;
import dev.ledgerline.stock.StockDtos.MoveRequest;
import dev.ledgerline.stock.StockDtos.StockLevel;

// Le parcours complet du coût : achat → coût moyen → vente (marge) → fabrication.
// Utilise la vraie base locale ; @Transactional annule tout à la fin.
@SpringBootTest
@Transactional
class CostingTests {

	@Autowired
	private PurchaseService purchases;

	@Autowired
	private DeliveryService deliveries;

	@Autowired
	private SalesService sales;

	@Autowired
	private ManufacturingService manufacturing;

	@Autowired
	private StockService stock;

	@Autowired
	private ProductRepository products;

	@Autowired
	private PartnerRepository partners;

	@Autowired
	private JdbcTemplate jdbc;

	private Product sheet;

	private Partner supplier;

	private Partner client;

	@BeforeEach
	void data() {
		sheet = products.save(product("CST-TOLE", "85.00"));
		supplier = partners.save(new Partner(Partner.Type.SUPPLIER, "Fournisseur Coût Test", null, null, null));
		client = partners.save(new Partner(Partner.Type.CLIENT, "Client Coût Test", null, null, null));
	}

	private static Product product(String reference, String price) {
		Product p = new Product();
		p.setReference(reference);
		p.setName("Produit " + reference);
		p.setUnit(Product.Unit.M2);
		p.setUnitPrice(new BigDecimal(price));
		p.setVatRate(new BigDecimal("20"));
		return p;
	}

	private void buy(Product product, String quantity, String unitCost) {
		Long id = purchases.create(new PurchaseDtos.PurchaseRequest(supplier.getId(),
				List.of(new PurchaseDtos.LineRequest(product.getId(), new BigDecimal(quantity), new BigDecimal(unitCost))))).id();
		purchases.send(id);
		purchases.receive(id);
	}

	// Vendre ET livrer : depuis l'étape 13, le stock (et donc le coût des ventes) sort à la livraison.
	private OrderResponse sell(Product product, String quantity) {
		Long quoteId = ordered(product, quantity);
		Long orderId = jdbc.queryForObject("select id from sales_order where quote_id = ?", Long.class, quoteId);
		Long line = jdbc.queryForObject("select id from quote_line where quote_id = ?", Long.class, quoteId);
		deliveries.deliver(orderId, new DeliveryRequest(List.of(new DeliveryLineRequest(line, new BigDecimal(quantity)))));
		return sales.listOrders().stream().filter(o -> o.quoteId().equals(quoteId)).findFirst().orElseThrow();
	}

	// Commander sans livrer ; renvoie l'id du devis.
	private Long ordered(Product product, String quantity) {
		Long quoteId = sales.createQuote(new QuoteRequest(client.getId(),
				List.of(new LineRequest(product.getId(), new BigDecimal(quantity))))).id();
		sales.send(quoteId);
		sales.accept(quoteId);
		sales.convertToOrder(quoteId);
		return quoteId;
	}

	private StockLevel level(Product product) {
		return stock.levels().stream().filter(l -> l.productId().equals(product.getId())).findFirst().orElseThrow();
	}

	@Test
	void twoPurchasesAtDifferentCostsGiveTheWeightedAverage() {
		buy(sheet, "10", "20.00");
		buy(sheet, "30", "16.00");
		// (10 × 20 + 30 × 16) / 40 = 680 / 40 = 17
		assertThat(level(sheet).avgCost()).isEqualTo("17.0000");
		assertThat(level(sheet).value()).isEqualTo("680.00");
	}

	@Test
	void aSaleCostsTheAverageAndShowsItsMargin() {
		buy(sheet, "10", "20.00");
		buy(sheet, "30", "16.00");

		OrderResponse order = sell(sheet, "5");
		// Ventes HT 5 × 85 = 425.00 ; coût 5 × 17 = 85.00 ; marge 340.00, soit 80.0 %.
		assertThat(order.totalExclVat()).isEqualTo("425.00");
		assertThat(order.costOfGoods()).isEqualTo("85.00");
		assertThat(order.margin()).isEqualTo("340.00");
		assertThat(order.marginRate()).isEqualTo("80.0");
		// Une sortie ne change pas le coût moyen.
		assertThat(level(sheet).avgCost()).isEqualTo("17.0000");
		assertThat(level(sheet).value()).isEqualTo("595.00");
	}

	@Test
	void theMarginIsKnownOnlyOnceEverythingIsDelivered() {
		buy(sheet, "10", "20.00");
		Long quoteId = ordered(sheet, "4");
		OrderResponse order = sales.listOrders().stream().filter(o -> o.quoteId().equals(quoteId)).findFirst().orElseThrow();
		// Rien n'est encore sorti du stock : le coût des ventes, donc la marge, n'est pas encore connu.
		assertThat(order.costOfGoods()).isNull();
		assertThat(order.margin()).isNull();
		assertThat(order.stockAtDelivery()).isTrue(); // l'écran affiche « à la livraison »
		assertThat(level(sheet).value()).isEqualTo("200.00"); // le stock physique est intact
	}

	@Test
	void aManualEntryUsesTheCurrentAverageWithoutChangingIt() {
		buy(sheet, "10", "20.00");
		stock.move(new MoveRequest(sheet.getId(), StockMove.Type.IN, new BigDecimal("5"), "Inventaire"));
		assertThat(level(sheet).avgCost()).isEqualTo("20.0000");
		assertThat(stock.history(sheet.getId()).get(0).unitCost()).isEqualTo("20.0000");
	}

	@Test
	void aManufacturedProductCostsItsComponents() {
		Product panel = products.save(product("CST-PANNEAU", "60.00"));
		buy(sheet, "10", "17.00");
		manufacturing.setBom(panel.getId(), new BomRequest(List.of(new BomLineRequest(sheet.getId(), new BigDecimal("0.5")))));
		Long id = manufacturing.plan(new OrderRequest(panel.getId(), new BigDecimal("4"))).id();
		manufacturing.complete(id);
		// 4 panneaux consomment 2 m² à 17 = 34.00 → 8.50 par panneau.
		assertThat(level(panel).avgCost()).isEqualTo("8.5000");
		assertThat(level(panel).value()).isEqualTo("34.00");
	}

	@Test
	void anOrderMadeBeforeCostsHasAnUnknownMargin() {
		buy(sheet, "10", "20.00");
		OrderResponse order = sell(sheet, "1");
		// Simule une commande d'avant l'étape 10a : ses sorties n'ont pas de coût.
		jdbc.update("update stock_move set unit_cost = null where sales_order_id = ?", order.id());

		OrderResponse again = sales.listOrders().stream().filter(o -> o.id().equals(order.id())).findFirst().orElseThrow();
		assertThat(again.costOfGoods()).isNull();
		assertThat(again.margin()).isNull();
	}

}
