package com.shakur.cafehelp.Controller;

import com.shakur.cafehelp.DTO.OrderDTO;
import com.shakur.cafehelp.Service.OrderService;
import com.shakur.cafehelp.exception.InvalidOrderRequestException;
import com.shakur.cafehelp.exception.OrderStateConflictException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OrderControllerErrorTest {

    private final OrderService orderService = mock(OrderService.class);
    private final OrderController controller = new OrderController(orderService);

    @Test
    void createOrderHandlesUnexpectedExceptionWithoutMessage() {
        OrderDTO order = new OrderDTO();
        when(orderService.createOrder(order)).thenThrow(new RuntimeException());

        var response = controller.createOrder(order, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isEqualTo(Map.of("error", "Ошибка создания заказа"));
    }

    @Test
    void updatePaymentHidesUnexpectedExceptionMessage() {
        when(orderService.updateOrderPayment(1, null, null, null))
                .thenThrow(new IllegalStateException("Детали ошибки базы данных"));

        var response = controller.updatePayment(1, new OrderController.PaymentUpdateRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).isEqualTo(Map.of("message", "Ошибка обновления оплаты"));
    }

    @Test
    void updatePaymentPreservesOrderConflictMessage() {
        when(orderService.updateOrderPayment(1, null, null, null))
                .thenThrow(new OrderStateConflictException("Заказ уже оплачен"));

        var response = controller.updatePayment(1, new OrderController.PaymentUpdateRequest());

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isEqualTo(
                Map.of("code", "ORDER_STATE_CONFLICT", "message", "Заказ уже оплачен"));
    }

    @Test
    void domainExceptionWithoutMessageUsesFallback() {
        OrderDTO order = new OrderDTO();
        when(orderService.createOrder(order)).thenThrow(new InvalidOrderRequestException(null));

        var response = controller.createOrder(order, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(
                Map.of("code", "INVALID_ORDER", "message", HttpStatus.BAD_REQUEST.getReasonPhrase()));
    }
}
