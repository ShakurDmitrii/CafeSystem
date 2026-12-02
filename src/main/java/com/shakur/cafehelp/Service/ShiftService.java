package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.DishDTO;
import com.shakur.cafehelp.DTO.ShiftDTO;
import com.shakur.cafehelp.exception.InvalidShiftRequestException;
import com.shakur.cafehelp.exception.ShiftNotFoundException;
import com.shakur.cafehelp.exception.ShiftStateConflictException;
import com.shakur.cafehelp.config.BusinessTimeProvider;
import jooqdata.tables.Client;
import jooqdata.tables.Dish;
import jooqdata.tables.Order;
import jooqdata.tables.Orderdish;
import jooqdata.tables.Person;
import jooqdata.tables.Shift;
import jooqdata.tables.Shiftperson;
import jooqdata.tables.records.OrderRecord;
import jooqdata.tables.records.ShiftRecord;
import org.jooq.Field;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static jooqdata.tables.Dish.DISH;

@Service
public class ShiftService {
    private static final Field<LocalDateTime> ORDER_CANCELLED_AT =
            DSL.field(DSL.name("cancelled_at"), LocalDateTime.class);
    private static final Field<String> PAYMENT_TYPE_FIELD = DSL.field(DSL.name("payment_type"), String.class);
    private static final Field<Boolean> IS_PAID_FIELD = DSL.field(DSL.name("is_paid"), Boolean.class);
    private static final Field<LocalDateTime> PAID_AT_FIELD = DSL.field(DSL.name("paid_at"), LocalDateTime.class);
    private static final Field<BigDecimal> DISCOUNT_AMOUNT_FIELD = DSL.field(DSL.name("discount_amount"), BigDecimal.class);
    private static final Field<LocalDateTime> SHIFT_CLOSED_AT_FIELD = DSL.field(DSL.name("closed_at"), LocalDateTime.class);
    private static final Field<BigDecimal> DEBT_ORIGINAL_AMOUNT_FIELD = DSL.field(DSL.name("debt_original_amount"), BigDecimal.class);
    private static final Field<BigDecimal> DEBT_REMAINING_AMOUNT_FIELD = DSL.field(DSL.name("debt_remaining_amount"), BigDecimal.class);
    private static final Field<Integer> ORDERDISH_SET_ID = DSL.field(DSL.name("set_id"), Integer.class);
    private static final Field<Double> ORDERDISH_UNIT_PRICE = DSL.field(DSL.name("unit_price"), Double.class);
    private static final Field<Double> ORDERDISH_UNIT_COST = DSL.field(DSL.name("unit_cost"), Double.class);
    private static final org.jooq.Table<?> DISH_SET = DSL.table(DSL.name("sales", "dish_set"));
    private static final org.jooq.Field<Integer> DISH_SET_ID = DSL.field(DSL.name("sales", "dish_set", "setid"), Integer.class);
    private static final org.jooq.Field<String> DISH_SET_NAME = DSL.field(DSL.name("sales", "dish_set", "setname"), String.class);
    private static final org.jooq.Field<Double> DISH_SET_PRICE = DSL.field(DSL.name("sales", "dish_set", "price"), Double.class);
    private static final org.jooq.Field<Double> DISH_SET_FIRST_COST = DSL.field(DSL.name("sales", "dish_set", "first_cost"), Double.class);

    private final DSLContext dsl;
    private final ShiftInventorySnapshotService shiftInventorySnapshotService;
    private final BusinessTimeProvider businessTime;
    private final PayrollService payrollService;

    public ShiftService(
            DSLContext dsl,
            ShiftInventorySnapshotService shiftInventorySnapshotService,
            BusinessTimeProvider businessTime,
            PayrollService payrollService
    ) {
        this.dsl = dsl;
        this.shiftInventorySnapshotService = shiftInventorySnapshotService;
        this.businessTime = businessTime;
        this.payrollService = payrollService;
    }

    // Получить все смены
    public List<ShiftDTO> findAllShifts() {
        return dsl.selectFrom(Shift.SHIFT)
                .fetch()
                .stream()
                .map(this::toShiftDTO)
                .toList();
    }

    // Создание новой смены
    @Transactional
    public ShiftDTO createShift(ShiftDTO dto) {
        LinkedHashSet<Integer> workerIds = normalizeWorkerIds(dto);
        if (workerIds.isEmpty()) {
            throw new InvalidShiftRequestException("Выберите хотя бы одного сотрудника");
        }
        lockWorkers(workerIds);
        validateWorkersAvailable(workerIds, null);

        ShiftRecord record = dsl.newRecord(Shift.SHIFT);
        record.setData(dto.data != null ? dto.data : businessTime.today());
        record.setExpenses(BigDecimal.ZERO);
        record.setProfit(BigDecimal.ZERO);
        record.setIncome(0.0);
        record.setStarttime(dto.startTime != null ? dto.startTime : businessTime.now().toLocalTime());
        record.setEndtime(null);
        record.setPersoncode(workerIds.iterator().next());
        record.store();

        syncShiftPersons(record.getId(), workerIds, record.getPersoncode());
        shiftInventorySnapshotService.captureSnapshotForShift(record.getId());
        return getShiftById(record.getId());
    }

    // Обновление смены
    @Transactional
    public ShiftDTO updateShift(int shiftId, ShiftDTO dto) {
        ShiftRecord current = lockShift(shiftId);
        if (current.getEndtime() != null) {
            throw new ShiftStateConflictException("Закрытую смену нельзя изменять");
        }

        LinkedHashSet<Integer> workerIds = normalizeWorkerIds(dto);
        if (workerIds.isEmpty()) {
            throw new InvalidShiftRequestException("У смены должен быть хотя бы один сотрудник");
        }

        LinkedHashSet<Integer> affectedWorkerIds = new LinkedHashSet<>(
                loadWorkerIds(shiftId, current.getPersoncode())
        );
        affectedWorkerIds.addAll(workerIds);
        lockWorkers(affectedWorkerIds);
        validateWorkersAvailable(workerIds, shiftId);

        int rows = dsl.update(Shift.SHIFT)
                .set(Shift.SHIFT.PERSONCODE, workerIds.iterator().next())
                .where(Shift.SHIFT.ID.eq(shiftId))
                .execute();

        if (rows != 1) {
            throw new RuntimeException("Update affected " + rows + " rows");
        }

        syncShiftPersons(shiftId, workerIds, workerIds.iterator().next());
        return getShiftById(shiftId);
    }


    // Получение смены по ID
    public ShiftDTO getShiftById(int id) {
        return dsl.selectFrom(Shift.SHIFT)
                .where(Shift.SHIFT.ID.eq(id))
                .fetchOptional()
                .map(this::toShiftDTO)
                .orElseThrow(() -> new RuntimeException("Shift not found with id: " + id));
    }

    // Открытие смены
    @Transactional
    public ShiftRecord openShift(int personCode) {
        LinkedHashSet<Integer> workerIds = new LinkedHashSet<>();
        workerIds.add(personCode);
        lockWorkers(workerIds);
        validateWorkersAvailable(workerIds, null);

        ShiftRecord shift = dsl.newRecord(Shift.SHIFT);
        shift.setData(businessTime.today());
        shift.setPersoncode(personCode);
        shift.setStarttime(businessTime.now().toLocalTime());
        shift.setIncome(0.0);
        shift.setExpenses(BigDecimal.ZERO);
        shift.setProfit(BigDecimal.ZERO);
        shift.store();
        shiftInventorySnapshotService.captureSnapshotForShift(shift.getId());
        return shift;
    }

    private List<OrderLineItem> loadOrderLineItems(int orderId) {
        return loadOrderLineItems(List.of(orderId)).getOrDefault(orderId, List.of());
    }

    /** Платежи по долгам заказов смены в порядке поступления. */
    private Map<Integer, List<Map<String, Object>>> loadDebtPayments(List<Integer> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Field<Integer> orderId = DSL.field(DSL.name("order_id"), Integer.class);
        Field<BigDecimal> amount = DSL.field(DSL.name("amount"), BigDecimal.class);
        Field<String> paymentType = DSL.field(DSL.name("payment_type"), String.class);
        Field<LocalDateTime> createdAt = DSL.field(DSL.name("created_at"), LocalDateTime.class);
        Map<Integer, List<Map<String, Object>>> result = new HashMap<>();
        dsl.select(orderId, amount, paymentType, createdAt)
                .from(DSL.table(DSL.name("sales", "debt_payment")))
                .where(orderId.in(orderIds))
                .orderBy(createdAt.asc(), DSL.field(DSL.name("id")).asc())
                .fetch()
                .forEach(row -> {
                    Map<String, Object> payment = new HashMap<>();
                    payment.put("amount", row.get(amount));
                    payment.put("paymentType", row.get(paymentType));
                    payment.put("paidAt", row.get(createdAt) != null ? row.get(createdAt).toString() : null);
                    result.computeIfAbsent(row.get(orderId), ignored -> new ArrayList<>()).add(payment);
                });
        return result;
    }

    /** Доплаты клиента и себестоимость списанной упаковки по заказам. */
    private Map<Integer, ConsumableTotals> loadConsumableTotals(List<Integer> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }
        Field<Integer> orderId = DSL.field(DSL.name("order_id"), Integer.class);
        Field<BigDecimal> surcharge = DSL.coalesce(
                DSL.sum(DSL.field(DSL.name("surcharge_amount"), BigDecimal.class)), BigDecimal.ZERO
        ).as("surcharge");
        Field<BigDecimal> cost = DSL.coalesce(
                DSL.sum(DSL.field(DSL.name("inventory_cost"), BigDecimal.class)), BigDecimal.ZERO
        ).as("cost");
        Map<Integer, ConsumableTotals> result = new HashMap<>();
        dsl.select(orderId, surcharge, cost)
                .from(DSL.table(DSL.name("sales", "order_consumable")))
                .where(orderId.in(orderIds))
                .groupBy(orderId)
                .fetch()
                .forEach(row -> result.put(
                        row.get(orderId),
                        new ConsumableTotals(row.get(surcharge).doubleValue(), row.get(cost).doubleValue())
                ));
        return result;
    }

    // Сумма заказа = позиции + доплаты за упаковку + доставка − скидка.
    private static double deliveryExpense(
            boolean isDelivery, double orderAmount, double discountAmount, double itemsTotal, double surcharge
    ) {
        return isDelivery ? Math.max(0.0, orderAmount + discountAmount - itemsTotal - surcharge) : 0.0;
    }

    private Map<Integer, Double> loadDiscounts(List<Integer> orderIds) {
        Map<Integer, Double> result = new HashMap<>();
        if (orderIds == null || orderIds.isEmpty()) {
            return result;
        }
        dsl.select(Order.ORDER.ORDERID, DISCOUNT_AMOUNT_FIELD)
                .from(Order.ORDER)
                .where(Order.ORDER.ORDERID.in(orderIds))
                .fetch()
                .forEach(row -> {
                    BigDecimal discount = row.field(DISCOUNT_AMOUNT_FIELD) != null ? row.get(DISCOUNT_AMOUNT_FIELD) : null;
                    if (discount != null) {
                        result.put(row.get(Order.ORDER.ORDERID), discount.doubleValue());
                    }
                });
        return result;
    }

    private record ConsumableTotals(double surcharge, double cost) {
        static final ConsumableTotals NONE = new ConsumableTotals(0.0, 0.0);
    }

    private Map<Integer, List<OrderLineItem>> loadOrderLineItems(List<Integer> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return Map.of();
        }

        Field<Double> dishPriceField = Dish.DISH.PRICE.as("dish_price");
        Field<Double> dishFirstCostField = Dish.DISH.FIRSTCOST.as("dish_first_cost");
        Field<String> setNameField = DISH_SET_NAME.as("set_name");
        Field<Double> setPriceField = DISH_SET_PRICE.as("set_price");
        Field<Double> setFirstCostField = DISH_SET_FIRST_COST.as("set_first_cost");

        Map<Integer, List<OrderLineItem>> itemsByOrderId = new HashMap<>();
        dsl.select(
                        Orderdish.ORDERDISH.ORDERID,
                        Orderdish.ORDERDISH.DISHID,
                        ORDERDISH_SET_ID,
                        Orderdish.ORDERDISH.QTY,
                        ORDERDISH_UNIT_PRICE,
                        ORDERDISH_UNIT_COST,
                        Dish.DISH.DISHNAME,
                        dishPriceField,
                        dishFirstCostField,
                        setNameField,
                        setPriceField,
                        setFirstCostField
                )
                .from(Orderdish.ORDERDISH)
                .leftJoin(Dish.DISH).on(Dish.DISH.DISHID.eq(Orderdish.ORDERDISH.DISHID))
                .leftJoin(DISH_SET).on(DISH_SET_ID.eq(ORDERDISH_SET_ID))
                .where(Orderdish.ORDERDISH.ORDERID.in(orderIds))
                .orderBy(Orderdish.ORDERDISH.ORDERID.asc())
                .fetch()
                .forEach(record -> {
                    Integer orderId = record.get(Orderdish.ORDERDISH.ORDERID);
                    Integer dishId = record.get(Orderdish.ORDERDISH.DISHID);
                    Integer setId = record.get(ORDERDISH_SET_ID);
                    int qty = record.get(Orderdish.ORDERDISH.QTY) != null ? record.get(Orderdish.ORDERDISH.QTY) : 0;
                    boolean isDish = dishId != null && dishId > 0;
                    Double storedPrice = record.get(ORDERDISH_UNIT_PRICE);
                    Double storedFirstCost = record.get(ORDERDISH_UNIT_COST);
                    OrderLineItem item = new OrderLineItem(
                            dishId,
                            setId,
                            isDish ? record.get(Dish.DISH.DISHNAME) : record.get(setNameField),
                            storedPrice != null
                                    ? storedPrice
                                    : isDish ? record.get(dishPriceField) : record.get(setPriceField),
                            storedFirstCost != null
                                    ? storedFirstCost
                                    : isDish ? record.get(dishFirstCostField) : record.get(setFirstCostField),
                            qty
                    );
                    itemsByOrderId.computeIfAbsent(orderId, ignored -> new ArrayList<>()).add(item);
                });
        return itemsByOrderId;
    }

    private record OrderLineItem(
            Integer dishId,
            Integer setId,
            String name,
            Double price,
            Double firstCost,
            int qty
    ) {}

    // Закрытие смены
    @Transactional
    public ShiftRecord closeShift(int shiftId, BigDecimal expenses) {
        if (expenses == null) {
            throw new InvalidShiftRequestException("Расходы смены должны быть указаны");
        }
        if (expenses.signum() < 0) {
            throw new InvalidShiftRequestException("Расходы смены не могут быть отрицательными");
        }

        ShiftRecord shift = lockShift(shiftId);
        if (shift.getEndtime() != null) {
            return shift;
        }

        // После закрытия неоплаченный заказ уже нельзя ни оплатить, ни отменить,
        // поэтому каждый заказ смены должен быть оплачен, отменён или оформлен в долг при создании.
        List<Integer> unpaidOrderIds = dsl.select(Order.ORDER.ORDERID)
                .from(Order.ORDER)
                .where(Order.ORDER.SHIFTID.eq(shiftId))
                .and(ORDER_CANCELLED_AT.isNull())
                .and(IS_PAID_FIELD.isNull().or(IS_PAID_FIELD.isFalse()))
                .and(Order.ORDER.DUTY.isNull().or(Order.ORDER.DUTY.isFalse()))
                .orderBy(Order.ORDER.ORDERID)
                .fetch(Order.ORDER.ORDERID);
        if (!unpaidOrderIds.isEmpty()) {
            throw new ShiftStateConflictException(
                    "Нельзя закрыть смену: есть неоплаченные заказы № "
                            + unpaidOrderIds.stream().map(String::valueOf).collect(java.util.stream.Collectors.joining(", "))
                            + ". Примите по ним оплату или отмените их"
            );
        }

        var orders = dsl.selectFrom(Order.ORDER)
                .where(Order.ORDER.SHIFTID.eq(shiftId))
                .and(ORDER_CANCELLED_AT.isNull())
                .and(IS_PAID_FIELD.eq(true))
                .fetch();
        Map<Integer, List<OrderLineItem>> itemsByOrderId = loadOrderLineItems(
                orders.getValues(Order.ORDER.ORDERID)
        );
        Map<Integer, ConsumableTotals> consumablesByOrderId = loadConsumableTotals(
                orders.getValues(Order.ORDER.ORDERID)
        );

        Double income = paidIncome(orders, itemsByOrderId, consumablesByOrderId);

        Double totalCost = orders.stream()
                .mapToDouble(order -> itemsByOrderId.getOrDefault(order.getOrderid(), List.of()).stream()
                        .mapToDouble(item -> {
                            double firstCost = item.firstCost() != null ? item.firstCost() : 0.0;
                            return firstCost * item.qty();
                        })
                        .sum()
                        + consumablesByOrderId.getOrDefault(order.getOrderid(), ConsumableTotals.NONE).cost())
                .sum();

        BigDecimal profit = BigDecimal.valueOf(income)
                .subtract(BigDecimal.valueOf(totalCost))
                .subtract(expenses);

        LocalDateTime closedAt = businessTime.now();
        shift.setEndtime(closedAt.toLocalTime());
        shift.setIncome(income);
        shift.setExpenses(expenses);
        shift.setProfit(profit);
        shift.store();
        dsl.update(Shift.SHIFT)
                .set(SHIFT_CLOSED_AT_FIELD, closedAt)
                .where(Shift.SHIFT.ID.eq(shiftId))
                .execute();
        payrollService.accrueClosedShift(shiftId);
        shift.refresh();
        return shift;
    }

    public List<DishDTO> getDishesByOrderId(int orderId) {
        return loadOrderLineItems(orderId).stream()
                .map(item -> {
                    DishDTO dto = new DishDTO();
                    dto.dishId = item.dishId() != null ? item.dishId() : 0;
                    dto.dishName = item.name();
                    dto.price = item.price();
                    dto.firstCost = item.firstCost();
                    dto.qty = item.qty();
                    return dto;
                })
                .toList();
    }

    public Map<String, Object> buildZReport(int shiftId) {
        ShiftRecord shift = dsl.selectFrom(Shift.SHIFT)
                .where(Shift.SHIFT.ID.eq(shiftId))
                .fetchOne();
        if (shift == null) {
            throw new RuntimeException("Смена с id " + shiftId + " не найдена");
        }

        Set<String> workers = new LinkedHashSet<>();
        if (shift.getPersoncode() != null) {
            String mainWorker = dsl.select(Person.PERSON.NAME)
                    .from(Person.PERSON)
                    .where(Person.PERSON.PERSONID.eq(shift.getPersoncode()))
                    .fetchOne(Person.PERSON.NAME);
            if (mainWorker != null && !mainWorker.isBlank()) {
                workers.add(mainWorker);
            } else {
                workers.add("ID " + shift.getPersoncode());
            }
        }

        List<String> shiftPersonWorkers = dsl.select(Person.PERSON.NAME)
                .from(Shiftperson.SHIFTPERSON)
                .join(Person.PERSON).on(Person.PERSON.PERSONID.eq(Shiftperson.SHIFTPERSON.PERSONID))
                .where(Shiftperson.SHIFTPERSON.SHIFTID.eq(shiftId))
                .fetch(Person.PERSON.NAME);
        for (String w : shiftPersonWorkers) {
            if (w != null && !w.isBlank()) {
                workers.add(w);
            }
        }

        var orderRows = dsl.select(
                        Order.ORDER.ORDERID,
                        Order.ORDER.CREATED_AT,
                        Order.ORDER.STATUS,
                        Order.ORDER.TYPE,
                        Order.ORDER.AMOUNT,
                        Order.ORDER.TIMEDELAY,
                        Order.ORDER.CLIENTID,
                        Client.CLIENT.FULLNAME,
                        Client.CLIENT.NUMBER,
                        PAYMENT_TYPE_FIELD,
                        IS_PAID_FIELD,
                        PAID_AT_FIELD,
                        Order.ORDER.DUTY,
                        DEBT_ORIGINAL_AMOUNT_FIELD,
                        DEBT_REMAINING_AMOUNT_FIELD,
                        DISCOUNT_AMOUNT_FIELD
                )
                .from(Order.ORDER)
                .leftJoin(Client.CLIENT).on(Client.CLIENT.CLIENTID.eq(Order.ORDER.CLIENTID))
                .where(Order.ORDER.SHIFTID.eq(shiftId))
                .and(ORDER_CANCELLED_AT.isNull())
                .orderBy(Order.ORDER.ORDERID.asc())
                .fetch();
        Map<Integer, List<OrderLineItem>> itemsByOrderId = loadOrderLineItems(
                orderRows.getValues(Order.ORDER.ORDERID)
        );
        Map<Integer, ConsumableTotals> consumablesByOrderId = loadConsumableTotals(
                orderRows.getValues(Order.ORDER.ORDERID)
        );
        Map<Integer, List<Map<String, Object>>> debtPaymentsByOrderId = loadDebtPayments(
                orderRows.getValues(Order.ORDER.ORDERID)
        );
        int debtOrdersCount = 0;
        BigDecimal totalDebtAmount = BigDecimal.ZERO;
        BigDecimal totalDebtRepaid = BigDecimal.ZERO;
        BigDecimal totalDebtOutstanding = BigDecimal.ZERO;

        List<Map<String, Object>> orders = new ArrayList<>();
        double totalRevenue = 0.0;
        double totalUnpaidAmount = 0.0;
        double totalCost = 0.0;
        double totalDeliveryExpense = 0.0;
        double totalItemsAmount = 0.0;
        double totalDiscountAmount = 0.0;
        int totalDishesCount = 0;
        int paidOrdersCount = 0;
        int unpaidOrdersCount = 0;
        Map<String, Map<String, Object>> positionStats = new HashMap<>();
        LocalDateTime financialCutoff = dsl.select(SHIFT_CLOSED_AT_FIELD)
                .from(Shift.SHIFT)
                .where(Shift.SHIFT.ID.eq(shiftId))
                .fetchOne(SHIFT_CLOSED_AT_FIELD);

        for (Record orderRow : orderRows) {
            Integer orderId = orderRow.get(Order.ORDER.ORDERID);
            List<Map<String, Object>> items = new ArrayList<>();
            double itemsTotal = 0.0;
            double orderCost = 0.0;
            for (OrderLineItem itemRow : itemsByOrderId.getOrDefault(orderId, List.of())) {
                String dishName = itemRow.name();
                Integer qty = itemRow.qty();
                Double price = itemRow.price() != null ? itemRow.price() : 0.0;
                double lineTotal = price * qty;
                itemsTotal += lineTotal;
                orderCost += (itemRow.firstCost() != null ? itemRow.firstCost() : 0.0) * qty;
                totalDishesCount += qty;
                Map<String, Object> stats = positionStats.computeIfAbsent(
                        dishName != null ? dishName : "Без названия",
                        k -> {
                            Map<String, Object> m = new HashMap<>();
                            m.put("dishName", k);
                            m.put("qty", 0);
                            m.put("amount", 0.0);
                            return m;
                        }
                );
                stats.put("qty", ((Integer) stats.get("qty")) + qty);
                stats.put("amount", ((Double) stats.get("amount")) + lineTotal);

                Map<String, Object> item = new HashMap<>();
                item.put("dishName", dishName);
                item.put("qty", qty);
                item.put("price", price);
                item.put("sum", lineTotal);
                items.add(item);
            }

            ConsumableTotals consumables = consumablesByOrderId.getOrDefault(orderId, ConsumableTotals.NONE);
            orderCost += consumables.cost();
            Double orderAmount = orderRow.get(Order.ORDER.AMOUNT) != null ? orderRow.get(Order.ORDER.AMOUNT) : itemsTotal;
            boolean isDelivery = Boolean.TRUE.equals(orderRow.get(Order.ORDER.TYPE));
            double discountAmount = orderRow.get(DISCOUNT_AMOUNT_FIELD) != null
                    ? orderRow.get(DISCOUNT_AMOUNT_FIELD).doubleValue()
                    : 0.0;
            double deliveryExpense = deliveryExpense(
                    isDelivery, orderAmount, discountAmount, itemsTotal, consumables.surcharge()
            );
            boolean currentlyPaid = Boolean.TRUE.equals(orderRow.get(IS_PAID_FIELD));
            LocalDateTime paidAt = orderRow.get(PAID_AT_FIELD);
            boolean isPaid = currentlyPaid && (
                    financialCutoff == null
                            || paidAt == null
                            || !paidAt.isAfter(financialCutoff)
            );

            if (isPaid) {
                paidOrdersCount++;
                // Деньги за доставку уходят курьеру, поэтому в выручку не входят.
                totalRevenue += orderAmount - deliveryExpense;
                totalCost += orderCost;
            } else {
                unpaidOrdersCount++;
                totalUnpaidAmount += orderAmount;
            }
            totalItemsAmount += itemsTotal;
            totalDeliveryExpense += deliveryExpense;
            totalDiscountAmount += discountAmount;

            Map<String, Object> orderData = new HashMap<>();
            orderData.put("orderId", orderId);
            orderData.put("createdAt", orderRow.get(Order.ORDER.CREATED_AT) != null ? orderRow.get(Order.ORDER.CREATED_AT).toString() : null);
            orderData.put("status", orderRow.get(Order.ORDER.STATUS));
            orderData.put("isDelivery", isDelivery);
            orderData.put("paymentType", orderRow.get(PAYMENT_TYPE_FIELD));
            orderData.put("isPaid", isPaid);
            orderData.put("currentlyPaid", currentlyPaid);
            orderData.put("paidAt", paidAt != null ? paidAt.toString() : null);
            orderData.put("itemsTotal", itemsTotal);
            orderData.put("deliveryExpense", deliveryExpense);
            orderData.put("discountAmount", discountAmount);
            orderData.put("orderAmount", orderAmount);
            orderData.put("delayMinutes", orderRow.get(Order.ORDER.TIMEDELAY) != null ? orderRow.get(Order.ORDER.TIMEDELAY) : 0.0);
            orderData.put("clientName", orderRow.get(Client.CLIENT.FULLNAME));
            orderData.put("clientPhone", orderRow.get(Client.CLIENT.NUMBER));
            orderData.put("items", items);

            // Долг остаётся в отчёте смены, где оформлен заказ; погашения, принятые
            // позже, показываются пометкой и не переписывают выручку закрытой смены.
            BigDecimal debtOriginal = orderRow.get(DEBT_ORIGINAL_AMOUNT_FIELD);
            boolean isDebt = Boolean.TRUE.equals(orderRow.get(Order.ORDER.DUTY)) || debtOriginal != null;
            orderData.put("isDebt", isDebt);
            if (isDebt) {
                BigDecimal original = debtOriginal != null ? debtOriginal : BigDecimal.valueOf(orderAmount);
                List<Map<String, Object>> payments = debtPaymentsByOrderId.getOrDefault(orderId, List.of());
                BigDecimal repaid = payments.stream()
                        .map(payment -> (BigDecimal) payment.get("amount"))
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                BigDecimal remaining = orderRow.get(DEBT_REMAINING_AMOUNT_FIELD) != null
                        ? orderRow.get(DEBT_REMAINING_AMOUNT_FIELD)
                        : original.subtract(repaid).max(BigDecimal.ZERO);
                String debtStatus = remaining.signum() == 0
                        ? "repaid"
                        : repaid.signum() > 0 ? "partial" : "open";
                orderData.put("debtOriginalAmount", original);
                orderData.put("debtRepaidAmount", repaid);
                orderData.put("debtRemainingAmount", remaining);
                orderData.put("debtStatus", debtStatus);
                orderData.put("debtPayments", payments);
                debtOrdersCount++;
                totalDebtAmount = totalDebtAmount.add(original);
                totalDebtRepaid = totalDebtRepaid.add(repaid);
                totalDebtOutstanding = totalDebtOutstanding.add(remaining);
            }
            orders.add(orderData);
        }

        List<Map<String, Object>> topPositions = positionStats.values().stream()
                .sorted(Comparator.comparing((Map<String, Object> m) -> (Integer) m.get("qty")).reversed())
                .toList();

        Map<String, Object> totals = new HashMap<>();
        totals.put("ordersCount", orders.size());
        totals.put("paidOrdersCount", paidOrdersCount);
        totals.put("unpaidOrdersCount", unpaidOrdersCount);
        totals.put("dishesCount", totalDishesCount);
        totals.put("itemsAmount", totalItemsAmount);
        totals.put("deliveryExpense", totalDeliveryExpense);
        totals.put("discountAmount", totalDiscountAmount);
        totals.put("revenue", totalRevenue);
        totals.put("unpaidAmount", totalUnpaidAmount);
        totals.put("cost", totalCost);
        totals.put("debtOrdersCount", debtOrdersCount);
        totals.put("debtAmount", totalDebtAmount);
        totals.put("debtRepaidAmount", totalDebtRepaid);
        totals.put("debtOutstandingAmount", totalDebtOutstanding);
        totals.put("expenses", shift.getExpenses() != null ? shift.getExpenses() : BigDecimal.ZERO);
        totals.put(
                "profit",
                shift.getEndtime() != null && shift.getProfit() != null
                        ? shift.getProfit()
                        : BigDecimal.valueOf(totalRevenue)
                                .subtract(BigDecimal.valueOf(totalCost))
                                .subtract(shift.getExpenses() != null ? shift.getExpenses() : BigDecimal.ZERO)
        );
        totals.put("delayedOrdersCount", orders.stream().filter(o -> ((Double) o.get("delayMinutes")) > 0).count());

        Map<String, Object> report = new HashMap<>();
        report.put("reportType", "Z_REPORT");
        report.put("shiftId", shiftId);
        report.put("date", shift.getData() != null ? shift.getData().toString() : null);
        report.put("startTime", shift.getStarttime() != null ? shift.getStarttime().toString() : null);
        report.put("endTime", shift.getEndtime() != null ? shift.getEndtime().toString() : null);
        report.put("workers", new ArrayList<>(workers));
        report.put("orders", orders);
        report.put("topPositions", topPositions);
        report.put("totals", totals);
        return report;
    }

    private ShiftDTO toShiftDTO(ShiftRecord record) {
        ShiftDTO dto = new ShiftDTO();
        dto.shiftId = record.getId();
        dto.data = record.getData();
        dto.expenses = record.getExpenses();
        dto.profit = record.getProfit();
        // Выручка записывается в смену при закрытии; у открытой показываем текущую
        dto.income = record.getEndtime() == null ? currentPaidIncome(record.getId()) : record.getIncome();
        dto.startTime = record.getStarttime();
        dto.endTime = record.getEndtime();
        dto.personCode = record.getPersoncode() != null ? record.getPersoncode() : 0;

        List<Integer> personIds = loadWorkerIds(record.getId(), record.getPersoncode());
        List<String> personNames = loadWorkerNames(personIds);
        dto.personIds = personIds;
        dto.personNames = personNames;
        dto.personName = !personNames.isEmpty() ? personNames.get(0) : null;
        return dto;
    }

    private Double currentPaidIncome(int shiftId) {
        var orders = dsl.selectFrom(Order.ORDER)
                .where(Order.ORDER.SHIFTID.eq(shiftId))
                .and(ORDER_CANCELLED_AT.isNull())
                .and(IS_PAID_FIELD.eq(true))
                .fetch();
        List<Integer> orderIds = orders.getValues(Order.ORDER.ORDERID);
        return paidIncome(orders, loadOrderLineItems(orderIds), loadConsumableTotals(orderIds));
    }

    private double paidIncome(
            org.jooq.Result<OrderRecord> orders,
            Map<Integer, List<OrderLineItem>> itemsByOrderId,
            Map<Integer, ConsumableTotals> consumablesByOrderId
    ) {
        Map<Integer, Double> discountsByOrderId = loadDiscounts(orders.getValues(Order.ORDER.ORDERID));

        // Деньги за доставку уходят курьеру, поэтому в доход смены не входят.
        return orders.stream()
                .mapToDouble(order -> {
                    double itemsTotal = itemsByOrderId.getOrDefault(order.getOrderid(), List.of()).stream()
                            .mapToDouble(item -> (item.price() != null ? item.price() : 0.0) * item.qty())
                            .sum();
                    Double amount = order.getAmount();
                    if (amount == null) {
                        return itemsTotal;
                    }
                    return amount - deliveryExpense(
                            Boolean.TRUE.equals(order.getType()),
                            amount,
                            discountsByOrderId.getOrDefault(order.getOrderid(), 0.0),
                            itemsTotal,
                            consumablesByOrderId.getOrDefault(order.getOrderid(), ConsumableTotals.NONE).surcharge()
                    );
                })
                .sum();
    }

    private LinkedHashSet<Integer> normalizeWorkerIds(ShiftDTO dto) {
        LinkedHashSet<Integer> workerIds = new LinkedHashSet<>();
        if (dto == null) {
            return workerIds;
        }
        // id сотрудников начинаются с 1: 0 — это непереданный personCode
        if (dto.personCode > 0) {
            workerIds.add(dto.personCode);
        }
        if (dto.personIds != null) {
            dto.personIds.stream()
                    .filter(id -> id != null && id > 0)
                    .forEach(workerIds::add);
        }
        return workerIds;
    }

    private void syncShiftPersons(int shiftId, Set<Integer> workerIds, Integer mainWorkerId) {
        dsl.deleteFrom(Shiftperson.SHIFTPERSON)
                .where(Shiftperson.SHIFTPERSON.SHIFTID.eq(shiftId))
                .execute();

        workerIds.stream()
                .filter(id -> mainWorkerId == null || !mainWorkerId.equals(id))
                .forEach(id -> dsl.insertInto(Shiftperson.SHIFTPERSON)
                        .set(Shiftperson.SHIFTPERSON.SHIFTID, shiftId)
                        .set(Shiftperson.SHIFTPERSON.PERSONID, id)
                        .execute());
    }

    private List<Integer> loadWorkerIds(int shiftId, Integer mainWorkerId) {
        LinkedHashSet<Integer> ids = new LinkedHashSet<>();
        if (mainWorkerId != null && mainWorkerId >= 0) {
            ids.add(mainWorkerId);
        }
        ids.addAll(
                dsl.select(Shiftperson.SHIFTPERSON.PERSONID)
                        .from(Shiftperson.SHIFTPERSON)
                        .where(Shiftperson.SHIFTPERSON.SHIFTID.eq(shiftId))
                        .fetch(Shiftperson.SHIFTPERSON.PERSONID)
        );
        return new ArrayList<>(ids);
    }

    private List<String> loadWorkerNames(List<Integer> personIds) {
        if (personIds == null || personIds.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, String> namesById = dsl.select(Person.PERSON.PERSONID, Person.PERSON.NAME)
                .from(Person.PERSON)
                .where(Person.PERSON.PERSONID.in(personIds))
                .fetchMap(Person.PERSON.PERSONID, Person.PERSON.NAME);

        List<String> names = new ArrayList<>();
        for (Integer personId : personIds) {
            if (personId == null) {
                continue;
            }
            String name = namesById.get(personId);
            names.add(name != null && !name.isBlank() ? name : "ID " + personId);
        }
        return names;
    }

    private void validateWorkersAvailable(Set<Integer> workerIds, Integer currentShiftId) {
        if (workerIds == null || workerIds.isEmpty()) {
            return;
        }

        LinkedHashSet<String> conflicts = new LinkedHashSet<>();
        List<ShiftRecord> openShifts = dsl.selectFrom(Shift.SHIFT)
                .where(Shift.SHIFT.ENDTIME.isNull())
                .fetch();

        for (ShiftRecord openShift : openShifts) {
            if (currentShiftId != null && currentShiftId.equals(openShift.getId())) {
                continue;
            }

            List<Integer> existingWorkerIds = loadWorkerIds(openShift.getId(), openShift.getPersoncode());
            for (Integer workerId : existingWorkerIds) {
                if (workerId != null && workerIds.contains(workerId)) {
                    conflicts.add(resolveWorkerName(workerId));
                }
            }
        }

        if (!conflicts.isEmpty()) {
            throw new RuntimeException("Уже есть открытая смена у: " + String.join(", ", conflicts));
        }
    }

    private String resolveWorkerName(Integer workerId) {
        if (workerId == null) {
            return "Неизвестный сотрудник";
        }
        String name = dsl.select(Person.PERSON.NAME)
                .from(Person.PERSON)
                .where(Person.PERSON.PERSONID.eq(workerId))
                .fetchOne(Person.PERSON.NAME);
        return name != null && !name.isBlank() ? name : "ID " + workerId;
    }

    private ShiftRecord lockShift(int shiftId) {
        ShiftRecord shift = dsl.selectFrom(Shift.SHIFT)
                .where(Shift.SHIFT.ID.eq(shiftId))
                .forUpdate()
                .fetchOne();
        if (shift == null) {
            throw new ShiftNotFoundException(shiftId);
        }
        return shift;
    }

    private void lockWorkers(Set<Integer> workerIds) {
        if (workerIds == null || workerIds.isEmpty()) {
            return;
        }
        List<Integer> sortedWorkerIds = workerIds.stream().sorted().toList();
        List<Integer> foundWorkerIds = dsl.select(Person.PERSON.PERSONID)
                .from(Person.PERSON)
                .where(Person.PERSON.PERSONID.in(sortedWorkerIds))
                .orderBy(Person.PERSON.PERSONID)
                .forUpdate()
                .fetch(Person.PERSON.PERSONID);
        if (foundWorkerIds.size() != sortedWorkerIds.size()) {
            throw new InvalidShiftRequestException("Один или несколько сотрудников не найдены");
        }
    }


}
