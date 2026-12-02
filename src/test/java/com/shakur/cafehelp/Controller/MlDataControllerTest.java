package com.shakur.cafehelp.Controller;

import com.shakur.cafehelp.Controller.PyController.MlDataController;
import com.shakur.cafehelp.DTO.MlDTO.SalesRecordDTO;
import com.shakur.cafehelp.Service.MlServices.InventoryService;
import com.shakur.cafehelp.Service.MlServices.MenuService;
import com.shakur.cafehelp.Service.MlServices.SalesService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class MlDataControllerTest {
    @Test
    void keepsMostRecentSalesInChronologicalOrder() {
        SalesService salesService = mock(SalesService.class);
        MlDataController controller = new MlDataController(
                salesService, mock(MenuService.class), mock(InventoryService.class)
        );
        LocalDate start = LocalDate.of(2026, 8, 1);
        LocalDate end = start.plusDays(2);
        var sales = List.of(
                SalesRecordDTO.builder().saleDate(start).build(),
                SalesRecordDTO.builder().saleDate(start.plusDays(1)).build(),
                SalesRecordDTO.builder().saleDate(end).build()
        );
        when(salesService.getSalesForML(start, end)).thenReturn(sales);

        assertThat(controller.getSalesData(start, end, 2))
                .extracting(SalesRecordDTO::getSaleDate)
                .containsExactly(start.plusDays(1), end);
    }
}
