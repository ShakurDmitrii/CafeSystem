package com.shakur.cafehelp.Service;

import com.shakur.cafehelp.DTO.UserAccountCreateRequestDTO;
import com.shakur.cafehelp.DTO.UserAccountDTO;
import com.shakur.cafehelp.DTO.UserAccountPasswordUpdateDTO;
import com.shakur.cafehelp.DTO.UserAccountStatusUpdateDTO;
import jooqdata.tables.Person;
import jooqdata.tables.UserAccount;
import jooqdata.tables.records.UserAccountRecord;
import org.jooq.DSLContext;
import org.jooq.Record;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Service
public class
UserAccountService {
    private static final Set<String> ALLOWED_ROLES = Set.of("OWNER", "WORKER");

    private final DSLContext dsl;
    private final BCryptPasswordEncoder passwordEncoder;
    private final byte[] bootstrapSecret;

    public UserAccountService(
            DSLContext dsl,
            BCryptPasswordEncoder passwordEncoder,
            @Value("${app.bootstrap.secret:}") String bootstrapSecret
    ) {
        this.dsl = dsl;
        this.passwordEncoder = passwordEncoder;
        this.bootstrapSecret = bootstrapSecret.getBytes(StandardCharsets.UTF_8);
    }

    public String findActiveRole(int accountId, String username) {
        UserAccount ua = UserAccount.USER_ACCOUNT;
        return dsl.select(ua.ROLE)
                .from(ua)
                .where(ua.ID.eq(accountId), ua.USERNAME.eq(username), ua.IS_ACTIVE.isTrue())
                .fetchOne(ua.ROLE);
    }

    public List<UserAccountDTO> getAll() {
        UserAccount ua = UserAccount.USER_ACCOUNT;
        Person p = Person.PERSON;

        return dsl.select(ua.ID, ua.PERSONID, p.NAME, ua.USERNAME, ua.ROLE, ua.IS_ACTIVE, ua.CREATED_AT)
                .from(ua)
                .join(p).on(ua.PERSONID.eq(p.PERSONID))
                .orderBy(ua.ID.asc())
                .fetch(this::mapDto);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public UserAccountDTO bootstrapOwner(UserAccountCreateRequestDTO request, String providedSecret) {
        if (bootstrapSecret.length > 0 && (providedSecret == null || !MessageDigest.isEqual(
                bootstrapSecret, providedSecret.getBytes(StandardCharsets.UTF_8)
        ))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Неверный секрет первичной настройки");
        }

        UserAccount ua = UserAccount.USER_ACCOUNT;
        // Блокировка действует и при пустой таблице и удерживается до завершения транзакции.
        dsl.execute("lock table {0} in share row exclusive mode", ua);
        if (dsl.fetchExists(dsl.selectOne().from(ua))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Bootstrap уже недоступен: аккаунты уже существуют");
        }

        if (request != null) {
            request.role = "OWNER";
            request.isActive = true;
        }
        return create(request);
    }

    public UserAccountDTO create(UserAccountCreateRequestDTO request) {
        if (request == null || request.personId == null || isBlank(request.username) || isBlank(request.password) || isBlank(request.role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "personId, username, password, role обязательны");
        }

        String role = request.role.trim().toUpperCase();
        if (!ALLOWED_ROLES.contains(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Роль должна быть OWNER или WORKER");
        }

        Person p = Person.PERSON;
        UserAccount ua = UserAccount.USER_ACCOUNT;

        boolean personExists = dsl.fetchExists(
                dsl.selectOne().from(p).where(p.PERSONID.eq(request.personId))
        );
        if (!personExists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Сотрудник не найден");
        }

        String hash = passwordEncoder.encode(request.password);
        Boolean active = request.isActive != null ? request.isActive : Boolean.TRUE;

        try {
            UserAccountRecord rec = dsl.insertInto(ua)
                    .set(ua.PERSONID, request.personId)
                    .set(ua.USERNAME, request.username.trim())
                    .set(ua.PASSWORD_HASH, hash)
                    .set(ua.ROLE, role)
                    .set(ua.IS_ACTIVE, active)
                    .set(ua.CREATED_AT, LocalDateTime.now())
                    .returning()
                    .fetchOne();

            if (rec == null) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "Не удалось создать аккаунт");
            }
            return getById(rec.getId());
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Логин или сотрудник уже привязан к аккаунту");
        }
    }

    public UserAccountDTO updatePassword(Integer accountId, UserAccountPasswordUpdateDTO request) {
        if (accountId == null || accountId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный accountId");
        }
        if (request == null || isBlank(request.password)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Новый пароль обязателен");
        }

        UserAccount ua = UserAccount.USER_ACCOUNT;
        int updated = dsl.update(ua)
                .set(ua.PASSWORD_HASH, passwordEncoder.encode(request.password))
                .where(ua.ID.eq(accountId))
                .execute();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Аккаунт не найден");
        }
        return getById(accountId);
    }

    public UserAccountDTO updateStatus(Integer accountId, UserAccountStatusUpdateDTO request) {
        if (accountId == null || accountId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Некорректный accountId");
        }
        if (request == null || request.isActive == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "isActive обязателен");
        }

        UserAccount ua = UserAccount.USER_ACCOUNT;
        int updated = dsl.update(ua)
                .set(ua.IS_ACTIVE, request.isActive)
                .where(ua.ID.eq(accountId))
                .execute();

        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Аккаунт не найден");
        }
        return getById(accountId);
    }

    private UserAccountDTO getById(Integer accountId) {
        UserAccount ua = UserAccount.USER_ACCOUNT;
        Person p = Person.PERSON;
        Record record = dsl.select(ua.ID, ua.PERSONID, p.NAME, ua.USERNAME, ua.ROLE, ua.IS_ACTIVE, ua.CREATED_AT)
                .from(ua)
                .join(p).on(ua.PERSONID.eq(p.PERSONID))
                .where(ua.ID.eq(accountId))
                .fetchOne();

        if (record == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Аккаунт не найден");
        }
        return mapDto(record);
    }

    private UserAccountDTO mapDto(Record r) {
        UserAccount ua = UserAccount.USER_ACCOUNT;
        Person p = Person.PERSON;
        UserAccountDTO dto = new UserAccountDTO();
        dto.id = r.get(ua.ID);
        dto.personId = r.get(ua.PERSONID);
        dto.personName = r.get(p.NAME);
        dto.username = r.get(ua.USERNAME);
        dto.role = r.get(ua.ROLE);
        dto.isActive = Boolean.TRUE.equals(r.get(ua.IS_ACTIVE));
        dto.createdAt = r.get(ua.CREATED_AT);
        return dto;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
