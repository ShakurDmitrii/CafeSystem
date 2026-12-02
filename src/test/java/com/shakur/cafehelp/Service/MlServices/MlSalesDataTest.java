package com.shakur.cafehelp.Service.MlServices;

import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.jooq.tools.jdbc.MockConnection;
import org.jooq.tools.jdbc.MockResult;
import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import static jooqdata.tables.Dish.DISH;
import static jooqdata.tables.Order.ORDER;
import static jooqdata.tables.Orderdish.ORDERDISH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MlSalesDataTest {
    private static final org.jooq.Field<Double> UNIT_PRICE = DSL.field(DSL.name("unit_price"), Double.class);
    private static final org.jooq.Field<Double> UNIT_COST = DSL.field(DSL.name("unit_cost"), Double.class);

    @Test
    void salesUseExpandedRecipeAndDoNotMultiplyQuantityByIngredientCount() {
        var menu = mock(MenuService.class);
        when(menu.getDishIngredients(7)).thenReturn(List.of("rice", "fish", "nested sauce"));
        var fields = new org.jooq.Field<?>[]{ORDER.DATE, ORDER.ORDERID, DISH.DISHID,
                DISH.DISHNAME, DISH.PRICE, DISH.FIRSTCOST, UNIT_PRICE, UNIT_COST, ORDERDISH.QTY};
        var data = DSL.using(SQLDialect.POSTGRES).newResult(fields);
        for (int orderId = 1; orderId <= 2; orderId++) {
            var record = DSL.using(SQLDialect.POSTGRES).newRecord(fields);
            record.set(ORDER.DATE, LocalDate.of(2026, 8, 1));
            record.set(ORDER.ORDERID, orderId);
            record.set(DISH.DISHID, 7);
            record.set(DISH.DISHNAME, "Roll");
            record.set(DISH.PRICE, 300.0);
            record.set(DISH.FIRSTCOST, 120.0);
            if (orderId == 1) {
                record.set(UNIT_PRICE, 200.0);
                record.set(UNIT_COST, 80.0);
            }
            record.set(ORDERDISH.QTY, 3 - orderId);
            data.add(record);
        }
        var dsl = DSL.using(new MockConnection(context -> {
            assertThat(context.sql()).contains("firstcost", "unit_price", "unit_cost", "cancelled_at", "is_paid")
                    .doesNotContain("\"status\"");
            return new MockResult[]{new MockResult(2, data)};
        }), SQLDialect.POSTGRES);
        var sales = new SalesService(dsl, menu).getSalesForMLOptimized(LocalDate.of(2026, 8, 1), LocalDate.of(2026, 8, 2));
        assertThat(sales).hasSize(2);
        assertThat(sales.getFirst().getIngredients()).contains("nested sauce");
        assertThat(sales.getFirst().getQuantity()).isEqualTo(2);
        assertThat(sales.getFirst().getTotalAmount()).isEqualTo(400.0);
        assertThat(sales.getFirst().getTotalCost()).isEqualTo(160.0);
        assertThat(sales.getLast().getTotalAmount()).isEqualTo(300.0);
        assertThat(sales.getLast().getTotalCost()).isEqualTo(120.0);
        verify(menu, times(1)).getDishIngredients(7);
    }

    @Test
    void withoutStartDateAllHistoryIsRequested() {
        var fields = new org.jooq.Field<?>[]{ORDER.DATE, ORDER.ORDERID, DISH.DISHID,
                DISH.DISHNAME, DISH.PRICE, DISH.FIRSTCOST, UNIT_PRICE, UNIT_COST, ORDERDISH.QTY};
        var sqls = new java.util.ArrayList<String>();
        var dsl = DSL.using(new MockConnection(context -> {
            sqls.add(context.sql().toLowerCase());
            return new MockResult[]{new MockResult(0, DSL.using(SQLDialect.POSTGRES).newResult(fields))};
        }), SQLDialect.POSTGRES);

        new SalesService(dsl, mock(MenuService.class)).getSalesForML(null, LocalDate.of(2026, 10, 4));

        assertThat(sqls).singleElement().satisfies(sql -> {
            assertThat(sql).contains("\"date\" <= cast(? as date)");
            assertThat(sql).doesNotContain("between");
        });
    }
}
