package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.MovementDTO;
import com.shakur.cafehelp.DTO.MovementReportRowDTO;
import com.shakur.cafehelp.DTO.MovementRequestDTO;
import com.shakur.cafehelp.DTO.MovementTurnoverRowDTO;
import com.shakur.cafehelp.config.BusinessTimeProvider;
import org.jooq.DSLContext;
import org.jooq.Field;
import org.jooq.Record;
import org.jooq.Table;
import org.jooq.impl.DSL;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class MovementService {

    private final DSLContext dsl;
    private final WareHouseService wareHouseService;
    private final UnitConversionService unitConversionService;
    private final InventoryValuationService inventoryValuationService;
    private final BusinessTimeProvider businessTime;

    public MovementService(
            DSLContext dsl,
            WareHouseService wareHouseService,
            UnitConversionService unitConversionService,
            InventoryValuationService inventoryValuationService,
            BusinessTimeProvider businessTime
    ) {
        this.dsl = dsl;
        this.wareHouseService = wareHouseService;
        this.unitConversionService = unitConversionService;
        this.inventoryValuationService = inventoryValuationService;
        this.businessTime = businessTime;
    }

    private static final Table<?> INVENTORY_DOCUMENTS = DSL.table(DSL.name("sales", "inventory_documents"));
    private static final Table<?> INVENTORY_DOCUMENT_LINES = DSL.table(DSL.name("sales", "inventory_document_lines"));
    private static final Table<?> STOCK_MOVEMENTS = DSL.table(DSL.name("sales", "stock_movements"));
    private static final Table<?> PRODUCT = DSL.table(DSL.name("sales", "product"));

    private static final Field<Integer> DOC_ID = DSL.field(DSL.name("id"), Integer.class);
    private static final Field<String> DOC_TYPE = DSL.field(DSL.name("doc_type"), String.class);
    private static final Field<LocalDateTime> DOC_DATE = DSL.field(DSL.name("doc_date"), LocalDateTime.class);
    private static final Field<Integer> DOC_SUPPLIER_ID = DSL.field(DSL.name("supplier_id"), Integer.class);
    private static final Field<Integer> DOC_WH_FROM_ID = DSL.field(DSL.name("warehouse_from_id"), Integer.class);
    private static final Field<Integer> DOC_WH_TO_ID = DSL.field(DSL.name("warehouse_to_id"), Integer.class);
    private static final Field<String> DOC_STATUS = DSL.field(DSL.name("status"), String.class);
    private static final Field<String> DOC_COMMENT = DSL.field(DSL.name("comment"), String.class);
    private static final Field<String> DOC_CREATED_BY = DSL.field(DSL.name("created_by"), String.class);
    private static final Field<LocalDateTime> DOC_CREATED_AT = DSL.field(DSL.name("created_at"), LocalDateTime.class);

    private static final Field<Integer> LINE_DOCUMENT_ID = DSL.field(DSL.name("document_id"), Integer.class);
    private static final Field<Integer> LINE_PRODUCT_ID = DSL.field(DSL.name("product_id"), Integer.class);
    private static final Field<BigDecimal> LINE_QTY = DSL.field(DSL.name("qty"), BigDecimal.class);
    private static final Field<BigDecimal> LINE_UNIT_PRICE = DSL.field(DSL.name("unit_price"), BigDecimal.class);
    private static final Field<BigDecimal> LINE_TOTAL = DSL.field(DSL.name("line_total"), BigDecimal.class);

    private static final Field<LocalDateTime> MOVEMENT_DATE = DSL.field(DSL.name("movement_date"), LocalDateTime.class);
    private static final Field<Integer> MOVEMENT_DOCUMENT_ID = DSL.field(DSL.name("document_id"), Integer.class);
    private static final Field<Integer> MOVEMENT_WAREHOUSE_ID = DSL.field(DSL.name("warehouse_id"), Integer.class);
    private static final Field<Integer> MOVEMENT_PRODUCT_ID = DSL.field(DSL.name("product_id"), Integer.class);
    private static final Field<BigDecimal> MOVEMENT_QTY_IN = DSL.field(DSL.name("qty_in"), BigDecimal.class);
    private static final Field<BigDecimal> MOVEMENT_QTY_OUT = DSL.field(DSL.name("qty_out"), BigDecimal.class);
    private static final Field<BigDecimal> MOVEMENT_UNIT_COST = DSL.field(DSL.name("unit_cost"), BigDecimal.class);
    private static final Field<BigDecimal> MOVEMENT_AMOUNT = DSL.field(DSL.name("amount"), BigDecimal.class);
    private static final Field<LocalDateTime> MOVEMENT_CREATED_AT = DSL.field(DSL.name("created_at"), LocalDateTime.class);
    private static final Field<String> MOVEMENT_TYPE = DSL.field(DSL.name("movement_type"), String.class);
    private static final Field<String> MOVEMENT_SOURCE_TYPE = DSL.field(DSL.name("source_type"), String.class);
    private static final Field<Integer> MOVEMENT_SOURCE_ID = DSL.field(DSL.name("source_id"), Integer.class);
    private static final Field<String> MOVEMENT_CREATED_BY = DSL.field(DSL.name("created_by"), String.class);
    private static final Field<Integer> PRODUCT_PRODUCT_ID = DSL.field(DSL.name("productid"), Integer.class);
    private static final Field<Integer> PRODUCT_SUPPLIER_ID = DSL.field(DSL.name("supplierid"), Integer.class);
    private static final Table<?> PRODUCT_SUPPLIER = DSL.table(DSL.name("sales", "product_supplier"));
    private static final Field<Integer> PS_PRODUCT_ID = DSL.field(DSL.name("product_id"), Integer.class);
    private static final Field<Integer> PS_SUPPLIER_ID = DSL.field(DSL.name("supplier_id"), Integer.class);
    private static final Field<BigDecimal> PS_DEFAULT_PRICE = DSL.field(DSL.name("default_price"), BigDecimal.class);
    private static final Field<LocalDateTime> PS_LAST_PRICE_AT = DSL.field(DSL.name("last_price_at"), LocalDateTime.class);
    private static final Table<?> SUPPLIER_PRICE_HISTORY = DSL.table(DSL.name("sales", "supplier_price_history"));
    private static final Field<Integer> PRICE_HISTORY_SUPPLIER_ID = DSL.field(DSL.name("supplier_id"), Integer.class);
    private static final Field<Integer> PRICE_HISTORY_PRODUCT_ID = DSL.field(DSL.name("product_id"), Integer.class);
    private static final Field<BigDecimal> PRICE_HISTORY_PRICE = DSL.field(DSL.name("price"), BigDecimal.class);
    private static final Field<LocalDateTime> PRICE_HISTORY_VALID_FROM = DSL.field(DSL.name("valid_from"), LocalDateTime.class);
    private static final Field<LocalDateTime> PRICE_HISTORY_VALID_TO = DSL.field(DSL.name("valid_to"), LocalDateTime.class);
    private static final Field<String> PRICE_HISTORY_SOURCE_DOC_TYPE = DSL.field(DSL.name("source_doc_type"), String.class);
    private static final Field<Integer> PRICE_HISTORY_SOURCE_DOC_ID = DSL.field(DSL.name("source_doc_id"), Integer.class);
    private static final Field<Double> PRODUCT_WASTE = DSL.field(DSL.name("waste"), Double.class);
    private static final Field<BigDecimal> PRODUCT_PRICE = DSL.field(DSL.name("productprice"), BigDecimal.class);

    @Transactional
    public MovementDTO createMovement(MovementRequestDTO dto) {
        if (dto == null
                || dto.getProductId() == null
                || dto.getQuantity() == null
                || !Double.isFinite(dto.getQuantity())
                || dto.getQuantity() <= 0) {
            return null;
        }

        String docType = dto.getDocType() == null ? "movement" : dto.getDocType().trim().toLowerCase();
        LocalDateTime now = dto.getDocDate() != null ? dto.getDocDate() : businessTime.now();
        BigDecimal qtyBase = unitConversionService.toBaseQuantity(dto.getProductId(), dto.getQuantity());
        BigDecimal netQtyBase = qtyBase;
        BigDecimal unitPrice = dto.getUnitPrice() != null ? BigDecimal.valueOf(dto.getUnitPrice()) : null;
        BigDecimal inputQty = dto.getQuantity() != null ? BigDecimal.valueOf(dto.getQuantity()) : BigDecimal.ZERO;
        if (unitPrice == null && "receipt".equals(docType)) {
            unitPrice = dsl.select(PRODUCT_PRICE)
                    .from(PRODUCT)
                    .where(PRODUCT_PRODUCT_ID.eq(dto.getProductId()))
                    .fetchOne(PRODUCT_PRICE);
        }
        BigDecimal total = unitPrice != null ? unitPrice.multiply(inputQty) : null;

        Integer fromWarehouseId = dto.getFromWarehouseId();
        Integer toWarehouseId = dto.getToWarehouseId();
        Integer supplierId = dto.getSupplierId();

        // inventory_documents.supplier_id is NOT NULL in current DB schema.
        // If supplier is not explicitly provided, resolve it from product.
        if (supplierId == null) {
            supplierId = dsl.select(PS_SUPPLIER_ID)
                    .from(PRODUCT_SUPPLIER)
                    .where(PS_PRODUCT_ID.eq(dto.getProductId()))
                    .limit(1)
                    .fetchOne(PS_SUPPLIER_ID);
        }
        if (supplierId == null) {
            supplierId = dsl.select(PRODUCT_SUPPLIER_ID)
                    .from(PRODUCT)
                    .where(PRODUCT_PRODUCT_ID.eq(dto.getProductId()))
                    .fetchOne(PRODUCT_SUPPLIER_ID);
        }
        if (supplierId == null) {
            return null;
        }

        if ("receipt".equals(docType)) {
            Double wastePercentRaw = dsl.select(PRODUCT_WASTE)
                    .from(PRODUCT)
                    .where(PRODUCT_PRODUCT_ID.eq(dto.getProductId()))
                    .fetchOne(PRODUCT_WASTE);
            double wastePercent = wastePercentRaw == null ? 0.0 : wastePercentRaw;
            if (wastePercent < 0) wastePercent = 0;
            if (wastePercent > 100) wastePercent = 100;
            BigDecimal factor = BigDecimal.valueOf(1 - (wastePercent / 100.0));
            netQtyBase = qtyBase.multiply(factor);
        }

        InventoryValuationService.ValuationChange valuationChange;
        if ("movement".equals(docType)) {
            if (fromWarehouseId == null
                    || toWarehouseId == null
                    || fromWarehouseId.equals(toWarehouseId)) {
                return null;
            }
            if (wareHouseService.getAvailableQuantity(fromWarehouseId, dto.getProductId()) + 0.000001d
                    < qtyBase.doubleValue()) {
                return null;
            }

            valuationChange = inventoryValuationService.transfer(
                    fromWarehouseId, toWarehouseId, dto.getProductId(), qtyBase
            );
        } else if ("receipt".equals(docType)) {
            if (toWarehouseId == null || total == null) {
                return null;
            }
            valuationChange = inventoryValuationService.receive(
                    toWarehouseId, dto.getProductId(), netQtyBase, total
            );
        } else if ("writeoff".equals(docType)) {
            if (fromWarehouseId == null) {
                return null;
            }
            if (wareHouseService.getAvailableQuantity(fromWarehouseId, dto.getProductId()) + 0.000001d
                    < qtyBase.doubleValue()) {
                return null;
            }
            valuationChange = inventoryValuationService.issueExact(fromWarehouseId, dto.getProductId(), qtyBase);
        } else {
            return null;
        }

        Integer documentId = dsl.insertInto(INVENTORY_DOCUMENTS)
                .columns(DOC_TYPE, DOC_DATE, DOC_SUPPLIER_ID, DOC_WH_FROM_ID, DOC_WH_TO_ID, DOC_STATUS, DOC_COMMENT, DOC_CREATED_BY, DOC_CREATED_AT)
                .values(docType, now, supplierId, fromWarehouseId, toWarehouseId, "posted", dto.getComment(), dto.getCreatedBy(), now)
                .returning(DOC_ID)
                .fetchOne(DOC_ID);

        if ("receipt".equals(docType) && unitPrice != null) {
            recordSupplierPrice(supplierId, dto.getProductId(), unitPrice, now, documentId);
        }

        dsl.insertInto(INVENTORY_DOCUMENT_LINES)
                .columns(LINE_DOCUMENT_ID, LINE_PRODUCT_ID, LINE_QTY, LINE_UNIT_PRICE, LINE_TOTAL)
                .values(documentId, dto.getProductId(), qtyBase, unitPrice, total)
                .execute();

        dsl.insertInto(STOCK_MOVEMENTS)
                .columns(
                        MOVEMENT_DATE, MOVEMENT_DOCUMENT_ID, MOVEMENT_WAREHOUSE_ID, MOVEMENT_PRODUCT_ID,
                        MOVEMENT_QTY_IN, MOVEMENT_QTY_OUT, MOVEMENT_UNIT_COST, MOVEMENT_AMOUNT, MOVEMENT_CREATED_AT,
                        MOVEMENT_TYPE, MOVEMENT_SOURCE_TYPE, MOVEMENT_SOURCE_ID, MOVEMENT_CREATED_BY
                )
                .values(
                        now,
                        documentId,
                        "movement".equals(docType) || "writeoff".equals(docType) ? fromWarehouseId : toWarehouseId,
                        dto.getProductId(),
                        "receipt".equals(docType) ? netQtyBase : BigDecimal.ZERO,
                        "receipt".equals(docType) ? BigDecimal.ZERO : qtyBase,
                        valuationChange.unitCost(),
                        valuationChange.value(),
                        now,
                        docType,
                        "inventory_document",
                        documentId,
                        dto.getCreatedBy()
                )
                .execute();

        if ("movement".equals(docType)) {
            dsl.insertInto(STOCK_MOVEMENTS)
                    .columns(
                            MOVEMENT_DATE, MOVEMENT_DOCUMENT_ID, MOVEMENT_WAREHOUSE_ID, MOVEMENT_PRODUCT_ID,
                            MOVEMENT_QTY_IN, MOVEMENT_QTY_OUT, MOVEMENT_UNIT_COST, MOVEMENT_AMOUNT, MOVEMENT_CREATED_AT,
                            MOVEMENT_TYPE, MOVEMENT_SOURCE_TYPE, MOVEMENT_SOURCE_ID, MOVEMENT_CREATED_BY
                    )
                    .values(
                            now, documentId, toWarehouseId, dto.getProductId(), qtyBase, BigDecimal.ZERO,
                            valuationChange.unitCost(), valuationChange.value(), now,
                            docType, "inventory_document", documentId, dto.getCreatedBy()
                    )
                    .execute();
        }

        MovementDTO result = new MovementDTO();
        result.setId(documentId);
        result.setDocType(docType);
        result.setDocDate(now);
        result.setSupplierId(supplierId);
        result.setFromWarehouseId(fromWarehouseId);
        result.setToWarehouseId(toWarehouseId);
        result.setProductId(dto.getProductId());
        result.setQuantity(qtyBase);
        result.setUnitPrice(unitPrice);
        result.setLineTotal(total);
        result.setStatus("posted");
        result.setComment(dto.getComment());
        result.setCreatedBy(dto.getCreatedBy());
        return result;
    }

    private void recordSupplierPrice(
            int supplierId, int productId, BigDecimal unitPrice, LocalDateTime date, Integer documentId
    ) {
        // Блокировка действует и для пары, для которой ещё нет предложения поставщика.
        dsl.select(PRODUCT_PRODUCT_ID)
                .from(PRODUCT)
                .where(PRODUCT_PRODUCT_ID.eq(productId))
                .forNoKeyUpdate()
                .fetchOne();

        var offer = PS_PRODUCT_ID.eq(productId).and(PS_SUPPLIER_ID.eq(supplierId));
        LocalDateTime lastPriceAt = dsl.select(PS_LAST_PRICE_AT)
                .from(PRODUCT_SUPPLIER)
                .where(offer)
                .forUpdate()
                .fetchOne(PS_LAST_PRICE_AT);

        var history = PRICE_HISTORY_SUPPLIER_ID.eq(supplierId).and(PRICE_HISTORY_PRODUCT_ID.eq(productId));
        LocalDateTime validTo = dsl.select(DSL.min(PRICE_HISTORY_VALID_FROM))
                .from(SUPPLIER_PRICE_HISTORY)
                .where(history.and(PRICE_HISTORY_VALID_FROM.gt(date)))
                .fetchOne(0, LocalDateTime.class);
        if (lastPriceAt != null && lastPriceAt.isAfter(date)
                && (validTo == null || lastPriceAt.isBefore(validTo))) {
            validTo = lastPriceAt;
        }

        if (validTo == null) {
            dsl.update(PRODUCT_SUPPLIER)
                    .set(PS_DEFAULT_PRICE, unitPrice)
                    .set(PS_LAST_PRICE_AT, date)
                    .where(offer)
                    .execute();
            dsl.update(SUPPLIER_PRICE_HISTORY)
                    .set(PRICE_HISTORY_VALID_TO, date)
                    .where(history.and(PRICE_HISTORY_VALID_TO.isNull()))
                    .execute();
        } else {
            dsl.update(SUPPLIER_PRICE_HISTORY)
                    .set(PRICE_HISTORY_VALID_TO, date)
                    .where(history.and(PRICE_HISTORY_VALID_FROM.le(date)).and(PRICE_HISTORY_VALID_TO.gt(date)))
                    .execute();
        }

        dsl.insertInto(SUPPLIER_PRICE_HISTORY)
                .columns(
                        PRICE_HISTORY_SUPPLIER_ID, PRICE_HISTORY_PRODUCT_ID, PRICE_HISTORY_PRICE,
                        PRICE_HISTORY_VALID_FROM, PRICE_HISTORY_VALID_TO,
                        PRICE_HISTORY_SOURCE_DOC_TYPE, PRICE_HISTORY_SOURCE_DOC_ID
                )
                .values(supplierId, productId, unitPrice, date, validTo, "inventory_document", documentId)
                .execute();
    }

    public List<MovementDTO> getAllMovements() {
        Table<?> d = INVENTORY_DOCUMENTS.as("d");
        Table<?> l = INVENTORY_DOCUMENT_LINES.as("l");

        Field<Integer> dId = DSL.field(DSL.name("d", "id"), Integer.class);
        Field<String> dType = DSL.field(DSL.name("d", "doc_type"), String.class);
        Field<LocalDateTime> dDate = DSL.field(DSL.name("d", "doc_date"), LocalDateTime.class);
        Field<Integer> dSupplierId = DSL.field(DSL.name("d", "supplier_id"), Integer.class);
        Field<Integer> dWhFromId = DSL.field(DSL.name("d", "warehouse_from_id"), Integer.class);
        Field<Integer> dWhToId = DSL.field(DSL.name("d", "warehouse_to_id"), Integer.class);
        Field<String> dStatus = DSL.field(DSL.name("d", "status"), String.class);
        Field<String> dComment = DSL.field(DSL.name("d", "comment"), String.class);
        Field<String> dCreatedBy = DSL.field(DSL.name("d", "created_by"), String.class);

        Field<Integer> lDocumentId = DSL.field(DSL.name("l", "document_id"), Integer.class);
        Field<Integer> lProductId = DSL.field(DSL.name("l", "product_id"), Integer.class);
        Field<BigDecimal> lQty = DSL.field(DSL.name("l", "qty"), BigDecimal.class);
        Field<BigDecimal> lUnitPrice = DSL.field(DSL.name("l", "unit_price"), BigDecimal.class);
        Field<BigDecimal> lTotal = DSL.field(DSL.name("l", "line_total"), BigDecimal.class);

        return dsl.select(
                        dId,
                        dType,
                        dDate,
                        dSupplierId,
                        dWhFromId,
                        dWhToId,
                        dStatus,
                        dComment,
                        dCreatedBy,
                        lProductId,
                        lQty,
                        lUnitPrice,
                        lTotal
                )
                .from(d)
                .join(l).on(dId.eq(lDocumentId))
                .orderBy(dDate.desc(), dId.desc())
                .fetch()
                .map(r -> {
                    MovementDTO dto = new MovementDTO();
                    dto.setId(r.get(dId));
                    dto.setDocType(r.get(dType));
                    dto.setDocDate(r.get(dDate));
                    dto.setSupplierId(r.get(dSupplierId));
                    dto.setFromWarehouseId(r.get(dWhFromId));
                    dto.setToWarehouseId(r.get(dWhToId));
                    dto.setStatus(r.get(dStatus));
                    dto.setComment(r.get(dComment));
                    dto.setCreatedBy(r.get(dCreatedBy));
                    dto.setProductId(r.get(lProductId));
                    dto.setQuantity(r.get(lQty));
                    dto.setUnitPrice(r.get(lUnitPrice));
                    dto.setLineTotal(r.get(lTotal));
                    return dto;
                });
    }

    @Transactional
    public boolean updateMovementDate(int documentId, LocalDateTime newDocDate) {
        if (newDocDate == null) return false;

        int updatedDoc = dsl.update(INVENTORY_DOCUMENTS)
                .set(DOC_DATE, newDocDate)
                .where(DOC_ID.eq(documentId))
                .execute();

        if (updatedDoc == 0) return false;

        dsl.update(STOCK_MOVEMENTS)
                .set(MOVEMENT_DATE, newDocDate)
                .where(MOVEMENT_DOCUMENT_ID.eq(documentId))
                .execute();

        return true;
    }

    public List<MovementReportRowDTO> getReceiptReport(Integer productId, LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom == null || dateTo == null) return List.of();
        if (dateTo.isBefore(dateFrom)) return List.of();

        Table<?> d = INVENTORY_DOCUMENTS.as("d");
        Table<?> l = INVENTORY_DOCUMENT_LINES.as("l");
        Table<?> p = PRODUCT.as("p");

        Field<Integer> dId = DSL.field(DSL.name("d", "id"), Integer.class);
        Field<String> dType = DSL.field(DSL.name("d", "doc_type"), String.class);
        Field<LocalDateTime> dDate = DSL.field(DSL.name("d", "doc_date"), LocalDateTime.class);

        Field<Integer> lDocumentId = DSL.field(DSL.name("l", "document_id"), Integer.class);
        Field<Integer> lProductId = DSL.field(DSL.name("l", "product_id"), Integer.class);
        Field<BigDecimal> lQty = DSL.field(DSL.name("l", "qty"), BigDecimal.class);
        Field<BigDecimal> lUnitPrice = DSL.field(DSL.name("l", "unit_price"), BigDecimal.class);
        Field<BigDecimal> lTotal = DSL.field(DSL.name("l", "line_total"), BigDecimal.class);
        Field<Integer> pProductId = DSL.field(DSL.name("p", "productid"), Integer.class);
        Field<String> pProductName = DSL.field(DSL.name("p", "productname"), String.class);

        LocalDateTime from = dateFrom.atStartOfDay();
        LocalDateTime to = dateTo.atTime(LocalTime.MAX);

        var query = dsl.select(
                        dId,
                        dDate,
                        lProductId,
                        pProductName,
                        lQty,
                        lUnitPrice,
                        lTotal
                )
                .from(d)
                .join(l).on(dId.eq(lDocumentId))
                .leftJoin(p).on(pProductId.eq(lProductId))
                .where(dType.eq("receipt"))
                .and(dDate.ge(from))
                .and(dDate.le(to));

        if (productId != null) {
            query = query.and(lProductId.eq(productId));
        }

        var rows = query
                .orderBy(pProductName.asc().nullsLast(), lProductId.asc(), dDate.asc(), dId.asc())
                .fetch();

        List<MovementReportRowDTO> result = new ArrayList<>();
        Map<Integer, BigDecimal> prevPriceByProduct = new LinkedHashMap<>();
        Map<Integer, BigDecimal> prevQtyByProduct = new LinkedHashMap<>();

        for (Record r : rows) {
            Integer pid = r.get(lProductId);
            BigDecimal price = r.get(lUnitPrice);
            BigDecimal qty = r.get(lQty);
            BigDecimal prevPrice = pid != null ? prevPriceByProduct.get(pid) : null;
            BigDecimal prevQty = pid != null ? prevQtyByProduct.get(pid) : null;

            MovementReportRowDTO dto = new MovementReportRowDTO();
            dto.setDocumentId(r.get(dId));
            dto.setDocDate(r.get(dDate));
            dto.setProductId(pid);
            dto.setProductName(r.get(pProductName));
            dto.setQuantity(qty);
            dto.setUnitPrice(price);
            dto.setLineTotal(r.get(lTotal));
            dto.setPriceDelta(prevPrice != null && price != null ? price.subtract(prevPrice) : null);
            dto.setQuantityDelta(prevQty != null && qty != null ? qty.subtract(prevQty) : null);
            result.add(dto);

            if (pid != null) {
                if (price != null) prevPriceByProduct.put(pid, price);
                if (qty != null) prevQtyByProduct.put(pid, qty);
            }
        }

        return result;
    }

    public List<MovementTurnoverRowDTO> getTurnoverReport(Integer productId, String productName, LocalDate dateFrom, LocalDate dateTo) {
        if (dateFrom == null || dateTo == null) return List.of();
        if (dateTo.isBefore(dateFrom)) return List.of();

        Table<?> d = INVENTORY_DOCUMENTS.as("d");
        Table<?> l = INVENTORY_DOCUMENT_LINES.as("l");
        Table<?> p = PRODUCT.as("p");

        Field<Integer> dId = DSL.field(DSL.name("d", "id"), Integer.class);
        Field<String> dType = DSL.field(DSL.name("d", "doc_type"), String.class);
        Field<LocalDateTime> dDate = DSL.field(DSL.name("d", "doc_date"), LocalDateTime.class);
        Field<Integer> lDocumentId = DSL.field(DSL.name("l", "document_id"), Integer.class);
        Field<Integer> lProductId = DSL.field(DSL.name("l", "product_id"), Integer.class);
        Field<BigDecimal> lQty = DSL.field(DSL.name("l", "qty"), BigDecimal.class);
        Field<BigDecimal> lTotal = DSL.field(DSL.name("l", "line_total"), BigDecimal.class);
        Field<Integer> pProductId = DSL.field(DSL.name("p", "productid"), Integer.class);
        Field<String> pProductName = DSL.field(DSL.name("p", "productname"), String.class);

        LocalDateTime from = dateFrom.atStartOfDay();
        LocalDateTime to = dateTo.atTime(LocalTime.MAX);

        var query = dsl.select(dType, lProductId, lQty, lTotal, pProductName)
                .from(d)
                .join(l).on(dId.eq(lDocumentId))
                .leftJoin(p).on(pProductId.eq(lProductId))
                .where(dDate.ge(from))
                .and(dDate.le(to))
                .and(dType.in("receipt", "movement", "writeoff"));

        if (productId != null) {
            query = query.and(lProductId.eq(productId));
        } else if (productName != null && !productName.isBlank()) {
            query = query.and(DSL.lower(pProductName).eq(productName.trim().toLowerCase(Locale.ROOT)));
        }

        var rows = query.orderBy(pProductName.asc().nullsLast(), lProductId.asc(), dType.asc()).fetch();

        Map<String, MovementTurnoverRowDTO> byProduct = new LinkedHashMap<>();

        for (Record r : rows) {
            Integer pid = r.get(lProductId);
            if (pid == null) continue;

            String pName = r.get(pProductName);
            String normalizedName = pName != null && !pName.isBlank()
                    ? pName.trim().toLowerCase(Locale.ROOT)
                    : ("#pid:" + pid);

            MovementTurnoverRowDTO dto = byProduct.computeIfAbsent(normalizedName, key -> {
                MovementTurnoverRowDTO x = new MovementTurnoverRowDTO();
                x.setProductId(pid);
                x.setProductName((pName != null && !pName.isBlank()) ? pName.trim() : ("Товар #" + pid));
                x.setQtyIn(BigDecimal.ZERO);
                x.setQtyOutMovement(BigDecimal.ZERO);
                x.setQtyWriteoff(BigDecimal.ZERO);
                x.setQtyOutTotal(BigDecimal.ZERO);
                x.setAmountIn(BigDecimal.ZERO);
                x.setAmountOutMovement(BigDecimal.ZERO);
                x.setAmountWriteoff(BigDecimal.ZERO);
                x.setAmountOutTotal(BigDecimal.ZERO);
                return x;
            });

            String type = r.get(dType);
            BigDecimal qty = r.get(lQty) != null ? r.get(lQty) : BigDecimal.ZERO;
            BigDecimal amount = r.get(lTotal) != null ? r.get(lTotal) : BigDecimal.ZERO;

            if ("receipt".equals(type)) {
                dto.setQtyIn(dto.getQtyIn().add(qty));
                dto.setAmountIn(dto.getAmountIn().add(amount));
            } else if ("movement".equals(type)) {
                dto.setQtyOutMovement(dto.getQtyOutMovement().add(qty));
                dto.setAmountOutMovement(dto.getAmountOutMovement().add(amount));
            } else if ("writeoff".equals(type)) {
                dto.setQtyWriteoff(dto.getQtyWriteoff().add(qty));
                dto.setAmountWriteoff(dto.getAmountWriteoff().add(amount));
            }
        }

        for (MovementTurnoverRowDTO dto : byProduct.values()) {
            dto.setQtyOutTotal(dto.getQtyOutMovement().add(dto.getQtyWriteoff()));
            dto.setAmountOutTotal(dto.getAmountOutMovement().add(dto.getAmountWriteoff()));
        }

        return new ArrayList<>(byProduct.values());
    }
}
