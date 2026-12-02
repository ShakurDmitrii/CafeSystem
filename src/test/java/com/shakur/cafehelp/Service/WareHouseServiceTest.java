package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.ProductWarehouseDTO;
import org.jooq.DSLContext;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WareHouseServiceTest {
    @Test
    void invalidLaterLinePreventsAddingEarlierProducts() {
        UnitConversionService conversion = mock(UnitConversionService.class);
        InventoryValuationService valuation = mock(InventoryValuationService.class);
        WareHouseService service = new WareHouseService(mock(DSLContext.class), conversion, valuation);
        ProductWarehouseDTO valid = new ProductWarehouseDTO();
        valid.setProductId(1);
        valid.setQuantity(2.0);
        when(conversion.toBaseQuantity(1, 2.0)).thenReturn(BigDecimal.valueOf(2));
        ProductWarehouseDTO invalid = new ProductWarehouseDTO();
        invalid.setProductId(2);
        invalid.setQuantity(-1.0);

        assertThatThrownBy(() -> service.addProductsToWarehouse(1, List.of(valid, invalid)))
                .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(valuation);
    }
}
