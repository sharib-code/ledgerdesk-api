package bank;

import java.math.BigDecimal;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import static bank.Ledger.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {"spring.datasource.url=jdbc:h2:mem:test;MODE=PostgreSQL", "DESK_PASSWORD=test"})
class LedgerTest {
    @Autowired Ledger ledger;

    @Test
    void retriesAndRejectedDebitsLeaveBothBalancesAndHistoryIntact() {
        ledger.open(new Ledger.Customer("First"));
        ledger.open(new Ledger.Customer("Second"));
        ledger.post(new Ledger.Order(UUID.randomUUID(), CREDIT, 1, null, new BigDecimal("100.00")));
        var transfer = new Ledger.Order(UUID.randomUUID(), TRANSFER, 1, 2L, new BigDecimal("40.50"));
        ledger.post(transfer);
        assertThrows(DataIntegrityViolationException.class, () -> ledger.post(transfer));
        assertThrows(IllegalArgumentException.class, () -> ledger.post(
                new Ledger.Order(UUID.randomUUID(), DEBIT, 1, null, new BigDecimal("60"))));
        assertEquals(new BigDecimal("59.50"), ledger.accounts().getLast().balance());
        assertEquals(new BigDecimal("40.50"), ledger.accounts().getFirst().balance());
        assertEquals(2, ledger.history().size());
    }
}
