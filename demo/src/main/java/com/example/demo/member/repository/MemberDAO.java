package com.example.demo.member.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import com.example.demo.member.models.Member;

@Repository
public class MemberDAO implements MemberRepository {

    private static final String SELECT_BASE_SQL =
            "SELECT id, account, password, username, email, phone FROM dbo.member";

    private static final String INSERT_SQL =
            "INSERT INTO dbo.member (id, account, password, username, email, phone) "
            + "OUTPUT INSERTED.id "
            + "SELECT "
            + "    CASE "
            + "        WHEN NOT EXISTS (SELECT 1 FROM dbo.member WITH (UPDLOCK, HOLDLOCK) WHERE id = 1) THEN 1 "
            + "        ELSE ( "
            + "            SELECT MIN(m1.id) + 1 "
            + "            FROM dbo.member m1 WITH (UPDLOCK, HOLDLOCK) "
            + "            WHERE NOT EXISTS (SELECT 1 FROM dbo.member m2 WITH (UPDLOCK, HOLDLOCK) WHERE m2.id = m1.id + 1) "
            + "        ) "
            + "    END, "
            + "    ?, ?, ?, ?, ?";

    private static final String SELECT_BY_ID_SQL =
            SELECT_BASE_SQL + " WHERE id = ?";

    private static final String SELECT_BY_ACCOUNT_SQL =
            SELECT_BASE_SQL + " WHERE account = ?";

    private static final String SELECT_BY_EMAIL_SQL =
            SELECT_BASE_SQL + " WHERE email = ?";

    private static final String SELECT_BY_PHONE_SQL =
            SELECT_BASE_SQL + " WHERE phone = ? OR REPLACE(REPLACE(phone, '-', ''), ' ', '') = ?";

    private static final String SELECT_ALL_SQL =
            SELECT_BASE_SQL + " ORDER BY id";

    private static final String COUNT_SQL =
            "SELECT COUNT(*) FROM dbo.member";

    private static final String UPDATE_SQL =
            "UPDATE dbo.member SET account = ?, password = ?, username = ?, email = ?, phone = ? WHERE id = ?";

    private static final String DELETE_BY_ID_SQL =
            "DELETE FROM dbo.member WHERE id = ?";

    private static final RowMapper<Member> MEMBER_ROW_MAPPER = (rs, rowNum) -> {
        Member member = new Member();
        member.setId(rs.getInt("id"));
        member.setAccount(rs.getString("account"));
        member.setPassword(rs.getString("password"));
        member.setUsername(rs.getString("username"));
        member.setEmail(rs.getString("email"));
        member.setPhone(rs.getString("phone"));
        return member;
    };

    private final JdbcTemplate jdbcTemplate;

    public MemberDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public String insert(Member entity) {
        Integer generatedId = jdbcTemplate.queryForObject(
                INSERT_SQL,
                Integer.class,
                entity.getAccount(),
                entity.getPassword(),
                entity.getUsername(),
                entity.getEmail(),
                entity.getPhone()
        );
        if (generatedId != null) {
            entity.setId(generatedId);
            return "新增成功";
        }
        return "新增失敗";
    }

    @Override
    public Optional<Member> findById(Integer id) {
        return findOne(SELECT_BY_ID_SQL, id);
    }

    @Override
    public List<Member> findAll() {
        return jdbcTemplate.query(SELECT_ALL_SQL, MEMBER_ROW_MAPPER);
    }

    @Override
    public long count() {
        Long total = jdbcTemplate.queryForObject(COUNT_SQL, Long.class);
        return total != null ? total : 0L;
    }

    @Override
    public String update(Member entity) {
        int rows = jdbcTemplate.update(
                UPDATE_SQL,
                entity.getAccount(),
                entity.getPassword(),
                entity.getUsername(),
                entity.getEmail(),
                entity.getPhone(),
                entity.getId()
        );
        return rows > 0 ? "更新成功" : "更新失敗";
    }

    @Override
    public String deleteById(Integer id) {
        int rows = jdbcTemplate.update(DELETE_BY_ID_SQL, id);
        return rows > 0 ? "刪除成功" : "刪除失敗";
    }

    @Override
    public Optional<Member> findByAccount(String account) {
        return findOne(SELECT_BY_ACCOUNT_SQL, account);
    }

    @Override
    public Optional<Member> findByEmail(String email) {
        return findOne(SELECT_BY_EMAIL_SQL, email);
    }

    @Override
    public Optional<Member> findByPhone(String phone) {
        if (phone == null) {
            return Optional.empty();
        }
        String digitsOnly = phone.replaceAll("[\\-\\s]", "");
        return findOne(SELECT_BY_PHONE_SQL, phone, digitsOnly);
    }

    private Optional<Member> findOne(String sql, Object... args) {
        List<Member> results = jdbcTemplate.query(sql, MEMBER_ROW_MAPPER, args);
        return results.stream().findFirst();
    }
}
