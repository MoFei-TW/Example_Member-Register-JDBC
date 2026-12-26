package com.example.demo.member.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import com.example.demo.member.dto.LoginRequest;
import com.example.demo.member.dto.MemberProfileDTO;
import com.example.demo.member.dto.RegisterRequest;
import com.example.demo.member.models.Member;
import com.example.demo.member.repository.MemberRepository;

@Service
public class MemberService {

    private static final int MAX_ACCOUNT_LENGTH = 50;
    private static final int MAX_RAW_PASSWORD_BYTES = 72;
    private static final int MAX_USERNAME_LENGTH = 50;
    private static final int MAX_EMAIL_LENGTH = 100;
    private static final int MAX_PHONE_LENGTH = 20;

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private static final Pattern RAW_PHONE_PATTERN = Pattern.compile("^[0-9](?:[\\-\\s]?[0-9])*$");

    private static final Pattern PHONE_DIGITS_PATTERN = Pattern.compile("^09[0-9]{8}$");

    private static final Pattern CANONICAL_PHONE_PATTERN = Pattern.compile("^09[0-9]{2}-[0-9]{3}-[0-9]{3}$");

    private final MemberRepository memberRepository;

    private final PasswordEncoder passwordEncoder;

    public MemberService(MemberRepository memberRepository, PasswordEncoder passwordEncoder) {
        this.memberRepository = memberRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public String register(RegisterRequest request) {
        if (request == null) {
            return "註冊失敗：會員資料不可為空";
        }
        Member member = request.toMember();
        normalizeMemberFields(member);

        request.setAccount(member.getAccount());
        request.setUsername(member.getUsername());
        request.setEmail(member.getEmail());
        request.setPhone(member.getPhone());

        String validationError = validateMemberFields(member);
        if (validationError != null) {
            return "註冊失敗：" + validationError;
        }

        String duplicateError = checkRegisterUniqueness(member);
        if (duplicateError != null) {
            return "註冊失敗：" + duplicateError;
        }

        member.setPassword(passwordEncoder.encode(member.getPassword()));

        try {
            String insertResult = memberRepository.insert(member);
            if ("新增成功".equals(insertResult)) {
                return "註冊成功：" + member.getUsername();
            }
            return "註冊失敗：資料寫入失敗";
        } catch (DuplicateKeyException e) {
            String conflictReason = checkRegisterUniqueness(member);
            return "註冊失敗：" + (conflictReason != null ? conflictReason : "帳號、電子郵件或電話已存在");
        }
    }

    public Optional<MemberProfileDTO> login(LoginRequest request) {
        if (request == null) {
            return Optional.empty();
        }
        return login(request.getAccount(), request.getPassword());
    }

    public Optional<MemberProfileDTO> login(String account, String password) {
        if (isBlank(account) || password == null || password.isEmpty()) {
            return Optional.empty();
        }
        if (exceedsBcryptByteLimit(password)) {
            return Optional.empty();
        }

        String normalizedAccount = account.trim();

        return memberRepository.findByAccount(normalizedAccount)
                .filter(member -> verifyAndUpgradePasswordIfNeeded(member, password))
                .map(MemberProfileDTO::from);
    }

    public Optional<MemberProfileDTO> findById(Integer id) {
        if (id == null || id <= 0) {
            return Optional.empty();
        }
        return memberRepository.findById(id).map(MemberProfileDTO::from);
    }

    public Optional<MemberProfileDTO> findByPhone(String phone) {
        if (validatePhone(phone) != null) {
            return Optional.empty();
        }
        return memberRepository.findByPhone(normalizePhone(phone)).map(MemberProfileDTO::from);
    }

    public String validatePhone(String phone) {
        if (isBlank(phone)) {
            return "電話不可為空";
        }
        String normalized = normalizePhone(phone);
        if (normalized.length() > MAX_PHONE_LENGTH) {
            return "電話長度不可超過 " + MAX_PHONE_LENGTH + " 字元";
        }
        if (!CANONICAL_PHONE_PATTERN.matcher(normalized).matches()) {
            return "電話格式不正確（請輸入 09 開頭的 10 碼手機號碼，例如 0931-549-433 或 0931549433）";
        }
        return null;
    }

    public List<MemberProfileDTO> findAll() {
        return memberRepository.findAll().stream()
                .map(MemberProfileDTO::from)
                .toList();
    }

    public long count() {
        return memberRepository.count();
    }

    public String update(Member member) {
        if (member == null || member.getId() == null || member.getId() <= 0) {
            return "更新失敗：會員主鍵不合法";
        }

        Member toUpdate = copyEntity(member);
        normalizeMemberFields(toUpdate);

        String validationError = validateMemberFields(toUpdate);
        if (validationError != null) {
            return "更新失敗：" + validationError;
        }

        if (memberRepository.findById(toUpdate.getId()).isEmpty()) {
            return "更新失敗：查無此會員";
        }

        String duplicateError = checkUpdateUniqueness(toUpdate);
        if (duplicateError != null) {
            return "更新失敗：" + duplicateError;
        }

        toUpdate.setPassword(passwordEncoder.encode(toUpdate.getPassword()));

        try {
            return memberRepository.update(toUpdate);
        } catch (DuplicateKeyException e) {
            String conflictReason = checkUpdateUniqueness(toUpdate);
            return "更新失敗：" + (conflictReason != null ? conflictReason : "帳號、電子郵件或電話已被其他會員使用");
        }
    }

    public String deleteById(Integer id) {
        if (id == null || id <= 0) {
            return "刪除失敗：會員主鍵不合法";
        }
        if (memberRepository.findById(id).isEmpty()) {
            return "刪除失敗：查無此會員";
        }
        return memberRepository.deleteById(id);
    }

    private String validateMemberFields(Member member) {
        if (member == null) {
            return "會員資料不可為空";
        }
        if (isBlank(member.getAccount())) {
            return "帳號不可為空";
        }
        if (member.getAccount().length() > MAX_ACCOUNT_LENGTH) {
            return "帳號長度不可超過 " + MAX_ACCOUNT_LENGTH + " 字元";
        }
        if (isBlank(member.getPassword())) {
            return "密碼不可為空";
        }
        if (exceedsBcryptByteLimit(member.getPassword())) {
            return "密碼長度不可超過 " + MAX_RAW_PASSWORD_BYTES + " 位元組";
        }
        if (isBlank(member.getUsername())) {
            return "姓名不可為空";
        }
        if (member.getUsername().length() > MAX_USERNAME_LENGTH) {
            return "姓名長度不可超過 " + MAX_USERNAME_LENGTH + " 字元";
        }
        if (isBlank(member.getEmail())) {
            return "電子郵件不可為空";
        }
        if (member.getEmail().length() > MAX_EMAIL_LENGTH) {
            return "電子郵件長度不可超過 " + MAX_EMAIL_LENGTH + " 字元";
        }
        if (!EMAIL_PATTERN.matcher(member.getEmail()).matches()) {
            return "電子郵件格式不正確";
        }
        return validatePhone(member.getPhone());
    }

    private void normalizeMemberFields(Member member) {
        if (member == null) {
            return;
        }
        if (member.getAccount() != null) {
            member.setAccount(member.getAccount().trim());
        }
        if (member.getUsername() != null) {
            member.setUsername(member.getUsername().trim());
        }
        if (member.getEmail() != null) {
            member.setEmail(member.getEmail().trim());
        }
        if (member.getPhone() != null) {
            member.setPhone(normalizePhone(member.getPhone()));
        }
    }

    private String normalizePhone(String rawPhone) {
        String trimmed = rawPhone.trim();
        if (!RAW_PHONE_PATTERN.matcher(trimmed).matches()) {
            return trimmed;
        }
        String digitsOnly = trimmed.replaceAll("[\\-\\s]", "");
        if (!PHONE_DIGITS_PATTERN.matcher(digitsOnly).matches()) {
            return trimmed;
        }
        return digitsOnly.substring(0, 4) + "-" + digitsOnly.substring(4, 7) + "-" + digitsOnly.substring(7);
    }

    private String checkRegisterUniqueness(Member member) {
        if (memberRepository.findByAccount(member.getAccount()).isPresent()) {
            return "帳號已存在";
        }
        if (memberRepository.findByEmail(member.getEmail()).isPresent()) {
            return "電子郵件已被註冊";
        }
        if (memberRepository.findByPhone(member.getPhone()).isPresent()) {
            return "電話已被註冊";
        }
        return null;
    }

    private String checkUpdateUniqueness(Member member) {
        if (isUsedByOtherMember(memberRepository.findByAccount(member.getAccount()), member.getId())) {
            return "帳號已被其他會員使用";
        }
        if (isUsedByOtherMember(memberRepository.findByEmail(member.getEmail()), member.getId())) {
            return "電子郵件已被其他會員使用";
        }
        if (isUsedByOtherMember(memberRepository.findByPhone(member.getPhone()), member.getId())) {
            return "電話已被其他會員使用";
        }
        return null;
    }

    private boolean isUsedByOtherMember(Optional<Member> existingMember, Integer currentMemberId) {
        return existingMember
                .filter(existing -> !Objects.equals(existing.getId(), currentMemberId))
                .isPresent();
    }

    private Member copyEntity(Member source) {
        Member copy = new Member();
        copy.setId(source.getId());
        copy.setAccount(source.getAccount());
        copy.setPassword(source.getPassword());
        copy.setUsername(source.getUsername());
        copy.setEmail(source.getEmail());
        copy.setPhone(source.getPhone());
        return copy;
    }

    private boolean verifyAndUpgradePasswordIfNeeded(Member member, String rawPassword) {
        String storedPassword = member.getPassword();
        if (storedPassword == null) {
            return false;
        }
        if (isBcryptHash(storedPassword)) {
            return passwordEncoder.matches(rawPassword, storedPassword);
        }
        if (rawPassword.equals(storedPassword)) {
            member.setPassword(passwordEncoder.encode(rawPassword));
            memberRepository.update(member);
            return true;
        }
        return false;
    }

    private boolean isBcryptHash(String value) {
        return value.startsWith("$2a$") || value.startsWith("$2b$") || value.startsWith("$2y$");
    }

    private boolean exceedsBcryptByteLimit(String rawPassword) {
        return rawPassword.getBytes(StandardCharsets.UTF_8).length > MAX_RAW_PASSWORD_BYTES;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
