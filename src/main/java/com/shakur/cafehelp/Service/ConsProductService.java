package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.ConsProductDTO;
import jooqdata.tables.Consproduct;
import jooqdata.tables.records.ConsproductRecord;
import org.jooq.DSLContext;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
public class ConsProductService {

    private final DSLContext dsl;
    private final ConsignmentNoteService consignmentNoteService;

    public ConsProductService(DSLContext dsl, ConsignmentNoteService consignmentNoteService) {
        this.dsl = dsl;
        this.consignmentNoteService = consignmentNoteService;
    }

    public List<ConsProductDTO> getConsProduct() {
        return dsl.selectFrom(Consproduct.CONSPRODUCT)
                .fetch()
                .stream()
                .map(record ->{
                    ConsProductDTO consProductDTO = new ConsProductDTO();
                    consProductDTO.consProductId = record.getConsproductid();
                    consProductDTO.consignmentId = record.getConsignmentid();
                    consProductDTO.productId = record.getProductid();
                    consProductDTO.GROSS = record.getGross();
                    consProductDTO.quantity = record.getQuantity();
                    return consProductDTO;
                }).toList();
    }
    public ConsProductDTO getConsProductById(int id) {
        // Получаем все записи с данным productId
        List<ConsproductRecord> records = dsl.selectFrom(Consproduct.CONSPRODUCT)
                .where(Consproduct.CONSPRODUCT.PRODUCTID.eq(id))
                .fetch();

        if (records.isEmpty()) {
            return null;
        }

        // Суммируем quantity из всех записей
        double totalQuantity = records.stream()
                .map(ConsproductRecord::getQuantity)
                .filter(Objects::nonNull)
                .mapToDouble(Double::doubleValue)
                .sum();

        // Берем первую запись для остальных полей
        ConsproductRecord firstRecord = records.get(0);

        ConsProductDTO consProductDTO = new ConsProductDTO();
        consProductDTO.consProductId = firstRecord.getConsproductid();
        consProductDTO.consignmentId = firstRecord.getConsignmentid();
        consProductDTO.productId = firstRecord.getProductid();
        consProductDTO.GROSS = firstRecord.getGross();
        consProductDTO.quantity = totalQuantity;

        return consProductDTO;
    }

    @Transactional
    public ConsProductDTO createConsProduct(ConsProductDTO consProductDTO) {
        if (consProductDTO.consignmentId <= 0) {
            throw new IllegalArgumentException("consignmentId is required");
        }
        if (consProductDTO.productId <= 0) {
            throw new IllegalArgumentException("Выберите продукт");
        }
        if (consProductDTO.quantity == null || consProductDTO.quantity <= 0) {
            throw new IllegalArgumentException("Количество должно быть больше 0");
        }
        if (consProductDTO.GROSS == null || consProductDTO.GROSS < 0) {
            throw new IllegalArgumentException("Закупочная цена должна быть 0 или больше");
        }
        lockEditableNote(consProductDTO.consignmentId);

        ConsproductRecord record = dsl.newRecord(Consproduct.CONSPRODUCT);

        // Обязательно устанавливаем только нужные поля
        record.setConsignmentid(consProductDTO.consignmentId);
        record.setProductid(consProductDTO.productId);
        record.setGross(consProductDTO.GROSS);
        record.setQuantity(consProductDTO.quantity);

        // Сохраняем запись
        int result = record.store(); // вернёт количество вставленных строк
        if (result != 1) {
            throw new RuntimeException("Не удалось вставить ConsProduct");
        }

        ConsProductDTO responseDTO = new ConsProductDTO();
        responseDTO.consProductId = record.getConsproductid();
        responseDTO.consignmentId = record.getConsignmentid();
        responseDTO.productId = record.getProductid();
        responseDTO.GROSS = record.getGross();
        responseDTO.quantity = record.getQuantity();

        return responseDTO;
    }



    @Transactional
    public ConsProductDTO deleteConsProduct(int consProductId) {
        ConsproductRecord existingRecord = dsl.selectFrom(Consproduct.CONSPRODUCT)
                .where(Consproduct.CONSPRODUCT.CONSPRODUCTID.eq(consProductId))
                .fetchOne();

        if (existingRecord == null) {
            throw new RuntimeException("No such Product with id " + consProductId);
        }
        lockEditableNote(existingRecord.getConsignmentid());

        ConsProductDTO deleteConsProduct = new ConsProductDTO();
        deleteConsProduct.consProductId = existingRecord.getConsproductid();
        deleteConsProduct.consignmentId = existingRecord.getConsignmentid();
        deleteConsProduct.productId = existingRecord.getProductid();
        deleteConsProduct.GROSS = existingRecord.getGross();
        deleteConsProduct.quantity = existingRecord.getQuantity();

        int deleted = dsl.deleteFrom(Consproduct.CONSPRODUCT)
                .where(Consproduct.CONSPRODUCT.CONSPRODUCTID.eq(consProductId))
                .execute();
        if (deleted == 0) {
            throw new RuntimeException("No such Product with id " + consProductId);
        }

        return deleteConsProduct;
    }


    private void lockEditableNote(int consignmentId) {
        if (consignmentNoteService.lockNote(consignmentId) == null) {
            throw new IllegalArgumentException("ConsignmentNote not found " + consignmentId);
        }
        if (consignmentNoteService.isPosted(consignmentId)) {
            throw new IllegalStateException("Проведенную накладную нельзя редактировать");
        }
    }

    public List<ConsProductDTO> getConsProductByConsId(int consId) {
        return dsl.selectFrom(Consproduct.CONSPRODUCT)
                .where(Consproduct.CONSPRODUCT.CONSIGNMENTID.eq(consId))
                .fetch()
                .stream()
                .map(record ->{
                    ConsProductDTO dto = new ConsProductDTO();
                    dto.consProductId = record.getConsproductid();
                    dto.consignmentId = record.getConsignmentid();
                    dto.productId = record.getProductid();
                    dto.GROSS = record.getGross();
                    dto.quantity = record.getQuantity();
                    return dto;
                }).toList();
    }

}
