package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.ConsProductDTO;
import jooqdata.tables.Consignmentnote;
import jooqdata.tables.Consproduct;
import org.jooq.DSLContext;
import org.jooq.SQLDialect;
import org.jooq.impl.DSL;
import org.jooq.tools.jdbc.MockConnection;
import org.jooq.tools.jdbc.MockResult;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ConsignmentNotePostingLockTest {

    private static final DSLContext DATA = DSL.using(SQLDialect.POSTGRES);

    @Test
    void lineAdditionChecksWhetherTheNoteIsPostedUnderItsLock() {
        ConsignmentNoteService notes = mock(ConsignmentNoteService.class);
        DSLContext dsl = mock(DSLContext.class);
        when(notes.lockNote(5)).thenReturn(DATA.newRecord(Consignmentnote.CONSIGNMENTNOTE));
        when(notes.isPosted(5)).thenReturn(true);
        var line = new ConsProductDTO();
        line.consignmentId = 5;
        line.productId = 2;
        line.quantity = 1.5;
        line.GROSS = 100.0;

        assertThatThrownBy(() -> new ConsProductService(dsl, notes).createConsProduct(line))
                .isInstanceOf(IllegalStateException.class);
        var calls = inOrder(notes);
        calls.verify(notes).lockNote(5);
        calls.verify(notes).isPosted(5);
        verifyNoInteractions(dsl);
    }

    @Test
    void lineDeletionChecksWhetherTheNoteIsPostedUnderItsLock() {
        var table = Consproduct.CONSPRODUCT;
        var line = DATA.newRecord(table);
        line.setConsproductid(1);
        line.setConsignmentid(5);
        var rows = DATA.newResult(table.fields());
        rows.add(line);
        var dsl = DSL.using(new MockConnection(context -> {
            assertThat(context.sql()).startsWith("select");
            return new MockResult[]{new MockResult(1, rows)};
        }), SQLDialect.POSTGRES);
        ConsignmentNoteService notes = mock(ConsignmentNoteService.class);
        when(notes.lockNote(5)).thenReturn(DATA.newRecord(Consignmentnote.CONSIGNMENTNOTE));
        when(notes.isPosted(5)).thenReturn(true);

        assertThatThrownBy(() -> new ConsProductService(dsl, notes).deleteConsProduct(1))
                .isInstanceOf(IllegalStateException.class);
        var calls = inOrder(notes);
        calls.verify(notes).lockNote(5);
        calls.verify(notes).isPosted(5);
    }

    @Test
    void quantitiesKeepTheirFractionalParts() {
        var table = Consproduct.CONSPRODUCT;
        var rows = DATA.newResult(table.fields());
        for (double quantity : List.of(1.25, 2.5)) {
            var line = DATA.newRecord(table);
            line.setConsproductid(1);
            line.setConsignmentid(5);
            line.setProductid(2);
            line.setQuantity(quantity);
            rows.add(line);
        }
        var dsl = DSL.using(new MockConnection(context -> new MockResult[]{new MockResult(2, rows)}),
                SQLDialect.POSTGRES);

        assertThat(new ConsProductService(dsl, mock(ConsignmentNoteService.class)).getConsProductById(2).quantity)
                .isEqualTo(3.75);
    }

    @Test
    void noteIsLockedBeforeCheckingWhetherItIsAlreadyPosted() {
        List<String> statements = new ArrayList<>();
        MockConnection connection = new MockConnection(context -> {
            String sql = context.sql().toLowerCase();
            statements.add(sql);
            if (sql.contains("from \"sales\".\"consignmentnote\"")) {
                var result = DATA.newResult(Consignmentnote.CONSIGNMENTNOTE.fields());
                var note = DATA.newRecord(Consignmentnote.CONSIGNMENTNOTE);
                note.setConsignmentid(5);
                note.setSupplierid(1);
                note.setDate(LocalDate.of(2026, 9, 30));
                result.add(note);
                return new MockResult[]{new MockResult(1, result)};
            }
            // select exists(...) по inventory_documents: накладная уже проведена
            var exists = DATA.newResult(DSL.field("exists", Boolean.class));
            exists.add(DATA.newRecord(DSL.field("exists", Boolean.class)).values(true));
            return new MockResult[]{new MockResult(1, exists)};
        });
        MovementService movements = mock(MovementService.class);
        ConsignmentNoteService service = new ConsignmentNoteService(
                DSL.using(connection, SQLDialect.POSTGRES), movements
        );

        assertThatThrownBy(() -> service.postConsignmentNote(5, 1))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("уже проведена");

        assertThat(statements.get(0)).contains("from \"sales\".\"consignmentnote\"").endsWith("for update");
        verifyNoInteractions(movements);
    }
}
