# Spring JDBC 資料存取技術報告

本報告依據專案實際程式碼，整理並分析本系統（Spring Boot 4.2.0 + Spring JDBC + Microsoft SQL Server）之資料存取架構、連線組態、資料庫初始化策略、SQL 實作細節、資料安全防線與測試解耦設計。

---

## 1. 技術堆疊與相依套件

| 項目 | 技術／套件 | 版本／設定 | 定義位置 |
| :--- | :--- | :--- | :--- |
| 資料庫引擎 | Microsoft SQL Server | `localhost:1433`（資料庫 `example`） | `demo/src/main/resources/application.properties` |
| JDBC 驅動程式 | `com.microsoft.sqlserver:mssql-jdbc` | `12.6.1.jre11` | `demo/pom.xml` |
| 資料存取框架 | `org.springframework.boot:spring-boot-starter-jdbc` | `4.2.0`（使用 `JdbcTemplate`） | `demo/pom.xml` |
| 密碼雜湊元件 | `org.springframework.security:spring-security-crypto` | `BCryptPasswordEncoder` | `demo/pom.xml`、`SecurityConfig.java` |
| Java 執行環境 | JDK | Java 21 | `demo/pom.xml` |

---

## 2. 資料存取分層架構與依賴反轉（DIP）

系統採用標準三層式架構，並在資料存取邊界導入**泛型 DAO 契約**與**依賴反轉原則（Dependency Inversion Principle, DIP）**，讓商業邏輯層僅依賴抽象介面，不直接耦合 `JdbcTemplate` 或特定 SQL 實作。

```mermaid
flowchart TD
    A["Controller 層\nIndexController / MemberController"] -->|"RegisterRequest / LoginRequest\n回傳 MemberProfileDTO"| B["Service 層\nMemberService"]
    B -->|"依賴抽象介面（DIP）"| C["Repository 抽象層\nMemberRepository extends DAO&lt;Member, Integer&gt;"]
    C -.->|"實作"| D["DAO 實作層\nMemberDAO (@Repository)"]
    D -->|"參數化 SQL + RowMapper"| E["Spring JDBC\nJdbcTemplate (@Scope prototype)"]
    E -->|"取得連線"| F["DataSource (@Scope singleton)\nJdbcConfig"]
    F -->|"mssql-jdbc"| G[("Microsoft SQL Server\ndbo.member")]
```

### 各層元件職責與資料載體分工

| 層級 | 類別／介面 | 職責說明 |
| :--- | :--- | :--- |
| 通用契約 | `DAO<T, ID>` | 定義跨模組標準 CRUD 與筆數統計契約（`insert`、`findById`、`findAll`、`count`、`update`、`deleteById`）。 |
| 領域介面 | `MemberRepository` | 繼承 `DAO<Member, Integer>`，擴充會員專屬查詢（`findByAccount`、`findByEmail`、`findByPhone`）。 |
| 持久化實作 | `MemberDAO` | 標註 `@Repository`，以 `JdbcTemplate` 執行 T-SQL 與 `ResultSet` 映射，並透過 Spring 將底層 `SQLException` 轉譯為 `DataAccessException`。 |
| 商業邏輯層 | `MemberService` | 建構子注入 `MemberRepository` 與 `PasswordEncoder`，負責欄位正規化、格式驗證、唯一性預檢、密碼雜湊與 DTO 轉換。 |
| 資料庫實體 | `Member` | 對應 `dbo.member` 全部 6 個欄位（含雜湊後之 `password`），僅在 Service 與 Repository/DAO 之間傳遞。 |
| 請求／回應 DTO | `RegisterRequest`、`LoginRequest`、`MemberProfileDTO` | 輸入表單以專用 DTO 隔離主鍵（防 Mass Assignment）；對外查詢與 Session 狀態統一使用不可變 `MemberProfileDTO`（Java `record`，實作 `Serializable`），天生不含 `password` 欄位。 |

---

## 3. 基礎設施與連線組態管理

### 3.1 外部化組態（`application.properties`）

所有資料庫連線與初始化參數皆外部化集中管理：

```properties
spring.datasource.url=jdbc:sqlserver://localhost:1433;databaseName=example;encrypt=true;trustServerCertificate=true;
spring.datasource.username=sa
spring.datasource.password=0000000
spring.datasource.driver-class-name=com.microsoft.sqlserver.jdbc.SQLServerDriver
spring.sql.init.mode=always
```

- 透過 `encrypt=true;trustServerCertificate=true;` 啟用本機開發環境的連線加密並信任自我簽署憑證。
- 設定 `spring.sql.init.mode=always`，使外部資料庫（非內嵌 H2）在每次應用程式啟動時自動執行 `schema.sql`。

### 3.2 Java Config Bean 管理（`JdbcConfig.java`）

`JdbcConfig` 以 `@Value` 注入上述組態，並以 `@Bean` 顯式註冊兩個資料存取核心元件：

| Bean 方法 | 回傳型別 | Scope 設計 | 實作細節 |
| :--- | :--- | :--- | :--- |
| `dataSource()` | `DataSource` | `@Scope("singleton")` | 使用 `DataSourceBuilder.create()`（Builder Pattern）設定 `url`、`username`、`password` 與 `driverClassName`，全應用共用唯一連線來源實例。 |
| `jdbcTemplate(DataSource)` | `JdbcTemplate` | `@Scope("prototype")` | 透過方法參數注入單例 `DataSource` 並建立 `JdbcTemplate`；每次向容器請求時建立新實例（目前僅由單例 `MemberDAO` 建構子注入一次）。 |

---

## 4. 資料庫結構初始化與冪等升級（`schema.sql`）

專案使用單一 `schema.sql` 搭配 `spring.sql.init.mode=always` 達成啟動時自動建表與向下相容的結構升級，所有 DDL／DML 皆採**冪等（Idempotent）**寫法，可安全重複執行而不覆蓋既有資料。

### 4.1 `dbo.member` 資料表結構

| 欄位名稱 | SQL 型別 | 約束條件 | 備註 |
| :--- | :--- | :--- | :--- |
| `id` | `INT` | `NOT NULL PRIMARY KEY` | 不使用 `IDENTITY(1,1)`，改由應用程式寫入時回收最小未使用正整數 |
| `account` | `NVARCHAR(50)` | `NOT NULL UNIQUE` | 唯一帳號約束 |
| `password` | `NVARCHAR(255)` | `NOT NULL` | 預留足夠長度存放 BCrypt 雜湊值 |
| `username` | `NVARCHAR(50)` | `NOT NULL` | 使用 `NVARCHAR` 支援中文姓名 |
| `email` | `NVARCHAR(100)` | `NOT NULL` + `UQ_member_email` | 唯一非叢集索引 |
| `phone` | `NVARCHAR(20)` | `NOT NULL` + `CK_member_phone_format` + `UQ_member_phone` | 標準格式 `09XX-XXX-XXX` 與篩選唯一索引 |

### 4.2 啟動升級流程

1. **安全建表**：透過 `IF OBJECT_ID(N'dbo.member', N'U') IS NULL` 檢查，僅於資料表不存在時執行 `CREATE TABLE`。
2. **舊表補欄位**：透過 `IF COL_LENGTH(N'dbo.member', N'phone') IS NULL` 自動補上 `phone` 欄位並附加 `DEFAULT N''` 預設值約束。
3. **既有電話資料正規化**：將既有 10 碼純數字手機（`09[0-9]{8}`）更新為 `09XX-XXX-XXX`，並以 `AND NOT EXISTS` 避免轉換後與既有標準格式資料發生衝突。
4. **格式檢查約束（`CK_member_phone_format`）**：確認現有非空資料皆符合格式後，自動建立 `CHECK` 約束（允許空字串或 `09XX-XXX-XXX`）。
5. **唯一索引建立**：
   - `UQ_member_email`：確認無重複電郵後建立 `UNIQUE NONCLUSTERED INDEX`。
   - `UQ_member_phone`：確認非空電話無重複後建立篩選唯一索引（`WHERE phone <> N''`），避免舊資料預設空字串彼此衝突。

---

## 5. 核心資料存取實作細節（`MemberDAO.java`）

### 5.1 操作與 `JdbcTemplate` 方法對照表

| 方法簽章 | `JdbcTemplate` 呼叫 | SQL 類型／重點 | 回傳型別 |
| :--- | :--- | :--- | :--- |
| `insert(Member)` | `queryForObject(INSERT_SQL, Integer.class, ...)` | 最小未用主鍵計算 + `UPDLOCK, HOLDLOCK` + `OUTPUT INSERTED.id` | `String`（並回填 `entity.setId`） |
| `findById(Integer)` | `findOne(SELECT_BY_ID_SQL, id)` | `WHERE id = ?` | `Optional<Member>` |
| `findAll()` | `query(SELECT_ALL_SQL, MEMBER_ROW_MAPPER)` | `ORDER BY id` | `List<Member>` |
| `count()` | `queryForObject(COUNT_SQL, Long.class)` | `SELECT COUNT(*) FROM dbo.member` | `long`（`null` 時回傳 `0L`） |
| `update(Member)` | `update(UPDATE_SQL, ...)` | 更新 5 欄位 `WHERE id = ?` | `String`（依影響列數 `rows > 0` 判斷） |
| `deleteById(Integer)` | `update(DELETE_BY_ID_SQL, id)` | `DELETE FROM dbo.member WHERE id = ?` | `String`（依影響列數 `rows > 0` 判斷） |
| `findByAccount(String)` | `findOne(SELECT_BY_ACCOUNT_SQL, account)` | `WHERE account = ?` | `Optional<Member>` |
| `findByEmail(String)` | `findOne(SELECT_BY_EMAIL_SQL, email)` | `WHERE email = ?` | `Optional<Member>` |
| `findByPhone(String)` | `findOne(SELECT_BY_PHONE_SQL, phone, digitsOnly)` | 同時比對原格式與去連字號／空白純數字 | `Optional<Member>` |

### 5.2 關鍵設計模式與技巧

1. **明確欄位投影與無狀態 `RowMapper` 重用**
   - 抽離 `SELECT_BASE_SQL = "SELECT id, account, password, username, email, phone FROM dbo.member"`，避免使用 `SELECT *` 導致欄位順序或結構異動風險。
   - `MEMBER_ROW_MAPPER` 宣告為 `private static final RowMapper<Member>` Lambda 實例，因無內部可變狀態，具備多執行緒安全並可節省重複建立物件的開銷。
2. **避免 `EmptyResultDataAccessException` 的 `findOne` 封裝**
   - 單筆查詢不直接使用 `jdbcTemplate.queryForObject`，而是透過 `findOne(String sql, Object... args)` 呼叫 `jdbcTemplate.query(...)` 取得清單後再執行 `results.stream().findFirst()`，在查無資料時自然回傳 `Optional.empty()`。
3. **併發安全之最小未使用 ID 回收機制（`INSERT_SQL`）**
   - 新增時優先檢查 `id = 1` 是否存在；若已存在，則尋找最小缺口 `MIN(m1.id) + 1`（不存在 `m1.id + 1` 之最小現有主鍵）。
   - 在子查詢中套用 SQL Server 鎖定提示 `WITH (UPDLOCK, HOLDLOCK)`，防止多執行緒同時寫入時計算出相同空號。
   - 使用 `OUTPUT INSERTED.id` 在單次 SQL 往返內直接回傳實際寫入的主鍵值，搭配 `queryForObject(..., Integer.class, ...)` 接收並回寫至 `entity.setId(generatedId)`。
4. **電話號碼雙格式相容查詢**
   - `findByPhone` 會先計算 `digitsOnly = phone.replaceAll("[\\-\\s]", "")`，再以 SQL 條件 `WHERE phone = ? OR REPLACE(REPLACE(phone, '-', ''), ' ', '') = ?` 查詢，同時相容帶連字號與純數字輸入。
5. **資料庫端聚合計算**
   - `count()` 直接執行 `SELECT COUNT(*) FROM dbo.member`，避免載入完整資料列進 JVM 記憶體，支援首頁及 `/member/count` 每 3 秒輪詢需求。

---

## 6. 資料完整性、安全性與例外防護

| 防護面向 | 實作機制 | 對應位置 |
| :--- | :--- | :--- |
| SQL Injection 防護 | 所有動態查詢與異動全面採用 `?` 參數佔位符（`PreparedStatement`），零字串拼接使用者輸入。 | `MemberDAO.java` |
| 唯一性雙重防線 | 註冊與更新前先於 Service 層查詢 `account`／`email`／`phone` 是否衝突（更新時透過 `isUsedByOtherMember` 排除自身）；同時由 SQL Server `UNIQUE` 約束與索引兜底，捕獲 `DuplicateKeyException` 回傳明確錯誤訊息。 | `MemberService.java`、`schema.sql` |
| 欄位正規化與防禦性複製 | 寫入前去除非密碼欄位前後空白並將 10 碼手機正規化為 `09XX-XXX-XXX`；`update()` 透過 `copyEntity` 建立防禦性副本，避免正規化與雜湊過程汙染呼叫端原物件。 | `MemberService.java` |
| 密碼安全儲存與惰性升級 | 註冊與更新一律先檢查 BCrypt 72 UTF-8 位元組上限，再透過 `PasswordEncoder.encode()` 單向加鹽雜湊寫入。登入時依帳號查詢雜湊後以 `matches()` 驗證；若資料庫存有舊明文密碼且比對相符，會即時以 BCrypt 重新雜湊並呼叫 `memberRepository.update()` 完成透明升級。 | `MemberService.java`、`SecurityConfig.java` |
| 敏感欄位型別隔離 | `MemberService` 所有查詢與登入方法均透過 `MemberProfileDTO::from` 映射回傳，確保雜湊密碼不會流出 Service 層進入 Controller、Session 或 Thymeleaf 模板。 | `MemberService.java`、`MemberProfileDTO.java` |
| 資料庫異常統一攔截 | `GlobalExceptionHandler` 攔截所有 Spring `DataAccessException`，僅將完整堆疊寫入 SLF4J 伺服器錯誤日誌，對外依內容協商回傳 HTTP `503 Service Unavailable`（HTML 錯誤頁或附帶 `Cache-Control: no-store` 的 JSON）。 | `GlobalExceptionHandler.java` |

---

## 7. 測試層對資料存取的解耦設計

受惠於 `MemberRepository` 抽象介面與建構子注入，測試層不需啟動 SQL Server 即可完成完整驗證（目前共 21 項自動化測試全部通過）：

- **Service 單元測試（`MemberServiceTest` — 9 項測試）**：
  - 實作輕量級記憶體替身 `InMemoryMemberRepository implements MemberRepository`（以 `HashMap<Integer, Member>` 模擬資料表、主鍵空號回收、雙格式電話比對，以及可開關的 `throwDuplicateOnNextInsert` 旗標模擬高併發 `DuplicateKeyException`）。
  - 搭配真實 `BCryptPasswordEncoder` 高速驗證正規化、邊界長度、唯一性查重、併發衝突防線、BCrypt 比對與舊明文自動升級。
- **Web 層整合測試（`MemberControllerTest` 10 項、`IndexControllerTest` 2 項）**：
  - 以 `@MockitoBean MemberService` 隔離資料庫依賴，驗證搜尋結果嚴格為 `MemberProfileDTO` 且不含密碼欄位，以及當底層拋出 `DataAccessResourceFailureException` 時 `/member/count` 正確回傳 `503` JSON 與 `Cache-Control: no-store`。

---

## 8. 現行架構優勢與後續演進建議

### 現行優勢
1. **低耦合與高可測性**：`DAO<T, ID>` → `MemberRepository` → `MemberDAO` 的分層使資料存取實作可無痛替換（例如未來改用 JPA 或 MyBatis-Plus），且 Service 單元測試完全脫離資料庫環境。
2. **強健的防禦性實作**：參數化查詢、應用層＋資料庫層唯一性雙重防線、冪等 `schema.sql`、BCrypt 惰性升級與型別層級密碼隔離形成完整安全閉環。

### 後續演進建議
1. **顯式交易邊界（`@Transactional`）**：目前 `MemberDAO.insert()` 使用單條 SQL 的 `UPDLOCK, HOLDLOCK` 保障原子性，但 `MemberService.update()` 與登入惰性升級跨越多個存取呼叫；建議於寫入／升級流程加上 `@Transactional` 確保交易一致性。
2. **主鍵產生策略權衡**：`INSERT_SQL` 的空號回收機制在資料量小或教學情境下直觀可控，但在高併發寫入時對全表施加 `UPDLOCK, HOLDLOCK` 易成為鎖定瓶頸；若邁向生產環境且無嚴格連號需求，建議改用 `IDENTITY`、`SEQUENCE` 或分散式 ID（如 UUIDv7／Snowflake）。
3. **敏感組態環境變數化與日誌規範**：`application.properties` 中的資料庫帳密建議改由環境變數注入（如 `${DB_PASSWORD}`）；`JdbcConfig` 內的 `System.out.println` 建議改為 SLF4J `Logger`。
4. **查詢效能最佳化**：`SELECT_BY_PHONE_SQL` 中的 `OR REPLACE(REPLACE(phone, '-', ''), ' ', '') = ?` 會導致 SQL Server 無法走索引（Index Seek 退化為 Scan）；因 `schema.sql` 與 `MemberService` 已全面統一正規化為 `09XX-XXX-XXX`，確認無歷史非標準資料後可簡化為 `WHERE phone = ?` 以充分利用 `UQ_member_phone` 索引。
5. **資料庫版本化遷移**：隨資料表與業務演進，建議由單一 `schema.sql` 演進為 Flyway 或 Liquibase 進行可追蹤、可回溯的結構版本控制。
