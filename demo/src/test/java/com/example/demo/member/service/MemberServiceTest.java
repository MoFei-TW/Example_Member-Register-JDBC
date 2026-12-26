package com.example.demo.member.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import com.example.demo.member.dto.LoginRequest;
import com.example.demo.member.dto.MemberProfileDTO;
import com.example.demo.member.dto.RegisterRequest;
import com.example.demo.member.models.Member;
import com.example.demo.member.repository.MemberRepository;

class MemberServiceTest {

    private InMemoryMemberRepository repository;
    private PasswordEncoder passwordEncoder;
    private MemberService memberService;

    @BeforeEach
    void setUp() {
        repository = new InMemoryMemberRepository();
        passwordEncoder = new BCryptPasswordEncoder();
        memberService = new MemberService(repository, passwordEncoder);
    }

    @Test
    @DisplayName("註冊成功：正規化非密碼欄位、電話轉標準格式，並以 BCrypt 雜湊儲存密碼")
    void register_success_normalizesFieldsAndHashesPassword() {
        RegisterRequest request = createValidRegisterRequest();
        request.setAccount("  alice01  ");
        request.setPassword("SecretPass123!");
        request.setUsername("  王小明  ");
        request.setEmail("  alice@example.com  ");
        request.setPhone(" 0931549433 ");

        String result = memberService.register(request);

        assertEquals("註冊成功：王小明", result);
        assertEquals(1L, memberService.count());

        Member stored = repository.findByAccount("alice01").orElseThrow();
        assertEquals(1, stored.getId());
        assertEquals("alice01", stored.getAccount());
        assertEquals("王小明", stored.getUsername());
        assertEquals("alice@example.com", stored.getEmail());
        assertEquals("0931-549-433", stored.getPhone());

        assertNotEquals("SecretPass123!", stored.getPassword());
        assertTrue(stored.getPassword().startsWith("$2"));
        assertTrue(passwordEncoder.matches("SecretPass123!", stored.getPassword()));
    }

    @Test
    @DisplayName("註冊查重：帳號、電郵或電話（含無連字號寫法）重複皆應拒絕")
    void register_duplicateAccountEmailOrPhone_rejected() {
        assertEquals("註冊成功：王小明", memberService.register(createValidRegisterRequest()));

        RegisterRequest dupAccount = createValidRegisterRequest();
        dupAccount.setEmail("other@example.com");
        dupAccount.setPhone("0911-222-333");
        assertEquals("註冊失敗：帳號已存在", memberService.register(dupAccount));

        RegisterRequest dupEmail = createValidRegisterRequest();
        dupEmail.setAccount("bob02");
        dupEmail.setPhone("0911-222-333");
        assertEquals("註冊失敗：電子郵件已被註冊", memberService.register(dupEmail));

        RegisterRequest dupPhone = createValidRegisterRequest();
        dupPhone.setAccount("charlie03");
        dupPhone.setEmail("charlie@example.com");
        dupPhone.setPhone("0931549433");
        assertEquals("註冊失敗：電話已被註冊", memberService.register(dupPhone));
    }

    @Test
    @DisplayName("註冊邊界檢查：各欄位超過上限、格式錯誤與密碼超過 72 位元組皆應拒絕")
    void register_boundaryValidation_rejected() {
        RegisterRequest longAccount = createValidRegisterRequest();
        longAccount.setAccount("a".repeat(51));
        assertTrue(memberService.register(longAccount).contains("帳號長度不可超過 50"));

        RegisterRequest longPassword = createValidRegisterRequest();
        longPassword.setPassword("p".repeat(73));
        assertTrue(memberService.register(longPassword).contains("密碼長度不可超過 72 位元組"));

        RegisterRequest longUsername = createValidRegisterRequest();
        longUsername.setUsername("名".repeat(51));
        assertTrue(memberService.register(longUsername).contains("姓名長度不可超過 50"));

        RegisterRequest longEmail = createValidRegisterRequest();
        longEmail.setEmail("a".repeat(90) + "@example.com");
        assertTrue(memberService.register(longEmail).contains("電子郵件長度不可超過 100"));

        RegisterRequest badEmail = createValidRegisterRequest();
        badEmail.setEmail("invalid-email");
        assertEquals("註冊失敗：電子郵件格式不正確", memberService.register(badEmail));

        RegisterRequest badPhone = createValidRegisterRequest();
        badPhone.setPhone("0931--549-433");
        assertTrue(memberService.register(badPhone).contains("電話格式不正確"));
    }

    @Test
    @DisplayName("註冊雙重防線：模擬併發觸發 DuplicateKeyException 時回傳友善錯誤訊息")
    void register_concurrentDuplicateKeyException_handledGracefully() {
        repository.throwDuplicateOnNextInsert = true;
        String result = memberService.register(createValidRegisterRequest());
        assertEquals("註冊失敗：帳號、電子郵件或電話已存在", result);
    }

    @Test
    @DisplayName("登入驗證：BCrypt 比對成功回傳 MemberProfileDTO，錯誤密碼或大小寫不符皆失敗")
    void login_bcryptVerification_andCaseSensitivity() {
        RegisterRequest request = createValidRegisterRequest();
        request.setPassword("AbCd1234!");
        memberService.register(request);

        LoginRequest validLogin = new LoginRequest();
        validLogin.setAccount("  alice01  ");
        validLogin.setPassword("AbCd1234!");

        Optional<MemberProfileDTO> profileOpt = memberService.login(validLogin);
        assertTrue(profileOpt.isPresent());
        MemberProfileDTO profile = profileOpt.get();
        assertEquals(1, profile.id());
        assertEquals("alice01", profile.account());
        assertEquals("王小明", profile.username());
        assertEquals("alice@example.com", profile.email());
        assertEquals("0931-549-433", profile.phone());

        assertTrue(memberService.login("alice01", "abcd1234!").isEmpty());
        assertTrue(memberService.login("alice01", "wrong").isEmpty());
        assertTrue(memberService.login("   ", "AbCd1234!").isEmpty());
        assertTrue(memberService.login("alice01", "").isEmpty());
    }

    @Test
    @DisplayName("登入舊資料相容：既有的明文密碼帳號登入成功後，自動透明升級為 BCrypt 雜湊儲存")
    void login_legacyPlaintextPassword_autoUpgradesToBcrypt() {
        Member legacy = new Member();
        legacy.setAccount("legacy01");
        legacy.setPassword("OldPlain123");
        legacy.setUsername("舊會員");
        legacy.setEmail("legacy@example.com");
        legacy.setPhone("0912-345-678");
        repository.insert(legacy);

        assertTrue(memberService.login("legacy01", "wrong").isEmpty());
        assertEquals("OldPlain123", repository.findByAccount("legacy01").orElseThrow().getPassword());

        Optional<MemberProfileDTO> loggedIn = memberService.login("legacy01", "OldPlain123");
        assertTrue(loggedIn.isPresent());
        assertEquals("舊會員", loggedIn.get().username());

        String upgradedHash = repository.findByAccount("legacy01").orElseThrow().getPassword();
        assertNotEquals("OldPlain123", upgradedHash);
        assertTrue(upgradedHash.startsWith("$2"));
        assertTrue(passwordEncoder.matches("OldPlain123", upgradedHash));
    }

    @Test
    @DisplayName("電話搜尋與格式驗證：無論是否含連字號皆可查得 MemberProfileDTO")
    void findByPhone_withAndWithoutHyphen_returnsProfileDTO() {
        memberService.register(createValidRegisterRequest());

        assertNull(memberService.validatePhone("0931-549-433"));
        assertNull(memberService.validatePhone("0931549433"));
        assertNotNull(memberService.validatePhone("0812345678"));
        assertNotNull(memberService.validatePhone(""));

        Optional<MemberProfileDTO> foundWithHyphen = memberService.findByPhone("0931-549-433");
        Optional<MemberProfileDTO> foundWithoutHyphen = memberService.findByPhone("0931549433");

        assertTrue(foundWithHyphen.isPresent());
        assertTrue(foundWithoutHyphen.isPresent());
        assertEquals(foundWithHyphen.get(), foundWithoutHyphen.get());
        assertTrue(memberService.findByPhone("0999-999-999").isEmpty());
    }

    @Test
    @DisplayName("更新會員：允許保留自身欄位、阻擋與他人衝突，並以 BCrypt 重新雜湊更新後密碼")
    void update_rehashesPasswordAndChecksOtherMemberUniqueness() {
        memberService.register(createValidRegisterRequest());

        RegisterRequest second = new RegisterRequest();
        second.setAccount("bob02");
        second.setPassword("BobPass123");
        second.setUsername("李小華");
        second.setEmail("bob@example.com");
        second.setPhone("0922-333-444");
        memberService.register(second);

        Member conflict = new Member();
        conflict.setId(1);
        conflict.setAccount("alice01");
        conflict.setPassword("NewPass999!");
        conflict.setUsername("王大明");
        conflict.setEmail("alice@example.com");
        conflict.setPhone("0922333444");
        assertEquals("更新失敗：電話已被其他會員使用", memberService.update(conflict));

        Member validUpdate = new Member();
        validUpdate.setId(1);
        validUpdate.setAccount("alice01");
        validUpdate.setPassword("NewPass999!");
        validUpdate.setUsername("王大明");
        validUpdate.setEmail("alice@example.com");
        validUpdate.setPhone("0931549433");
        assertEquals("更新成功", memberService.update(validUpdate));

        assertTrue(memberService.login("alice01", "NewPass999!").isPresent());
        assertTrue(memberService.login("alice01", "Password123!").isEmpty());
        assertEquals("王大明", memberService.findById(1).orElseThrow().username());
    }

    @Test
    @DisplayName("刪除與查詢全部：支援依主鍵刪除並正確反映總人數")
    void deleteById_andFindAll_workCorrectly() {
        memberService.register(createValidRegisterRequest());
        assertEquals(1, memberService.findAll().size());

        assertEquals("刪除失敗：會員主鍵不合法", memberService.deleteById(0));
        assertEquals("刪除失敗：查無此會員", memberService.deleteById(99));
        assertEquals("刪除成功", memberService.deleteById(1));
        assertEquals(0L, memberService.count());
        assertFalse(memberService.findById(1).isPresent());
    }

    private RegisterRequest createValidRegisterRequest() {
        RegisterRequest req = new RegisterRequest();
        req.setAccount("alice01");
        req.setPassword("Password123!");
        req.setUsername("王小明");
        req.setEmail("alice@example.com");
        req.setPhone("0931-549-433");
        return req;
    }

    private static class InMemoryMemberRepository implements MemberRepository {
        private final Map<Integer, Member> store = new HashMap<>();
        boolean throwDuplicateOnNextInsert = false;

        @Override
        public String insert(Member entity) {
            if (throwDuplicateOnNextInsert) {
                throwDuplicateOnNextInsert = false;
                throw new DuplicateKeyException("Simulated concurrent duplicate key");
            }
            int nextId = 1;
            while (store.containsKey(nextId)) {
                nextId++;
            }
            entity.setId(nextId);
            store.put(nextId, cloneMember(entity));
            return "新增成功";
        }

        @Override
        public Optional<Member> findById(Integer id) {
            return Optional.ofNullable(store.get(id)).map(this::cloneMember);
        }

        @Override
        public List<Member> findAll() {
            List<Member> list = new ArrayList<>();
            store.values().stream()
                    .sorted(Comparator.comparing(Member::getId))
                    .map(this::cloneMember)
                    .forEach(list::add);
            return list;
        }

        @Override
        public long count() {
            return store.size();
        }

        @Override
        public String update(Member entity) {
            if (!store.containsKey(entity.getId())) {
                return "更新失敗";
            }
            store.put(entity.getId(), cloneMember(entity));
            return "更新成功";
        }

        @Override
        public String deleteById(Integer id) {
            return store.remove(id) != null ? "刪除成功" : "刪除失敗";
        }

        @Override
        public Optional<Member> findByAccount(String account) {
            return store.values().stream()
                    .filter(m -> account.equals(m.getAccount()))
                    .findFirst()
                    .map(this::cloneMember);
        }

        @Override
        public Optional<Member> findByEmail(String email) {
            return store.values().stream()
                    .filter(m -> email.equals(m.getEmail()))
                    .findFirst()
                    .map(this::cloneMember);
        }

        @Override
        public Optional<Member> findByPhone(String phone) {
            String digits = phone == null ? "" : phone.replaceAll("[\\-\\s]", "");
            return store.values().stream()
                    .filter(m -> m.getPhone() != null
                            && (m.getPhone().equals(phone)
                                    || m.getPhone().replaceAll("[\\-\\s]", "").equals(digits)))
                    .findFirst()
                    .map(this::cloneMember);
        }

        private Member cloneMember(Member source) {
            Member copy = new Member();
            copy.setId(source.getId());
            copy.setAccount(source.getAccount());
            copy.setPassword(source.getPassword());
            copy.setUsername(source.getUsername());
            copy.setEmail(source.getEmail());
            copy.setPhone(source.getPhone());
            return copy;
        }
    }
}
