package bank;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class Ledger {
    private final JdbcClient db;

    Ledger(JdbcClient db) {
        this.db = db;
    }

    public record Customer(@NotBlank @Size(max = 80) String holder) {}
    public record Account(long id, String holder, BigDecimal balance) {}
    public enum Kind { CREDIT, DEBIT, TRANSFER }
    public record Order(@NotNull UUID requestId, @NotNull Kind kind,
                        @Positive long accountId, @Positive Long recipient,
                        @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal amount) {}
    public record Entry(UUID requestId, String kind, long accountId, Long recipient,
                        BigDecimal amount, OffsetDateTime postedAt) {}

    @GetMapping("/accounts")
    List<Account> accounts() {
        return db.sql("select * from accounts order by id desc").query(Account.class).list();
    }

    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    void open(@RequestBody @Valid Customer customer) {
        db.sql("insert into accounts(holder) values (?)").param(customer.holder().strip()).update();
    }

    @GetMapping("/history")
    List<Entry> history() {
        return db.sql("select * from postings order by posted_at desc limit 100").query(Entry.class).list();
    }

    @PostMapping("/postings")
    @Transactional
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void post(@RequestBody @Valid Order order) {
        boolean transfer = order.kind() == Kind.TRANSFER;
        long source = order.accountId();
        if (transfer != (order.recipient() != null) || (transfer && order.recipient() == source)) {
            throw new IllegalArgumentException("Check the destination account.");
        }

        // Lock in account number order even for transfers in opposite directions.
        long target = transfer ? order.recipient() : source;
        var locked = db.sql("select id from accounts where id in (?, ?) order by id for update")
                .params(source, target).query(Long.class).list();
        if (locked.size() != (transfer ? 2 : 1)) {
            throw new IllegalArgumentException("Account not found.");
        }

        // The unique request ID and balance changes commit or roll back together.
        db.sql("insert into postings(request_id, kind, account_id, recipient, amount) values (?,?,?,?,?)")
                .params(order.requestId(), order.kind().name(), source, order.recipient(), order.amount())
                .update();
        if (order.kind() != Kind.CREDIT) {
            int changed = db.sql("update accounts set balance=balance-? where id=? and balance>=?")
                    .params(order.amount(), source, order.amount()).update();
            if (changed == 0) {
                throw new IllegalArgumentException("Insufficient funds.");
            }
        }
        if (order.kind() != Kind.DEBIT) {
            db.sql("update accounts set balance=balance+? where id=?").params(order.amount(), target).update();
        }
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    String invalid(IllegalArgumentException error) {
        return error.getMessage();
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(HttpStatus.CONFLICT)
    String conflict() {
        return "Duplicate request or balance limit reached. Check history.";
    }
}
